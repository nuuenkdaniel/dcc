package online.captnuu.dcc

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal const val REPOSITORY = "nuuenkdaniel/dcc"
private const val MAX_APK_BYTES = 128L * 1024 * 1024

internal data class UpdateAsset(val tag: String, val url: String, val bytes: Long, val sha256: String)

internal fun updateAsset(release: JSONObject, installed: String): UpdateAsset? {
    val tag = release.optString("tag_name")
    if (release.optBoolean("draft") || release.optBoolean("prerelease") ||
        !newerRelease(tag, installed) ||
        release.optString("html_url") != "https://github.com/$REPOSITORY/releases/tag/$tag") return null
    val name = "dcc-" + tag.removePrefix("v") + ".apk"
    val url = "https://github.com/$REPOSITORY/releases/download/$tag/$name"
    val asset = release.optJSONArray("assets").objects().singleOrNull { it.optString("name") == name }
        ?: return null
    val size = asset.optLong("size")
    val digest = asset.optString("digest")
    if (asset.optString("browser_download_url") != url || asset.optString("state") != "uploaded" ||
        size !in 1..MAX_APK_BYTES || !digest.matches(Regex("sha256:[0-9a-f]{64}"))) return null
    return UpdateAsset(tag, url, size, digest.substringAfter(':'))
}

internal fun latestUpdate(client: OkHttpClient, installed: String): UpdateAsset? {
    val request = Request.Builder().url("https://api.github.com/repos/$REPOSITORY/releases/latest")
        .header("Accept", "application/vnd.github+json").build()
    return client.newCall(request).execute().use { response ->
        if (response.code == 404) return@use null
        require(response.isSuccessful)
        updateAsset(JSONObject(requireNotNull(response.body).string()), installed)
    }
}

// Always recheck the bytes, even when retrying a previously cancelled installation.
internal fun verifyStream(input: InputStream, asset: UpdateAsset, write: (ByteArray, Int) -> Unit) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= asset.bytes)
        digest.update(buffer, 0, count)
        write(buffer, count)
    }
    require(total == asset.bytes && digest.digest().joinToString("") { "%02x".format(it) } == asset.sha256)
}

internal fun downloadUpdate(client: OkHttpClient, asset: UpdateAsset, directory: File, progress: (Int) -> Unit): File {
    directory.mkdirs()
    val apk = File(directory, asset.sha256 + ".apk")
    if (apk.isFile && runCatching { apk.inputStream().use { verifyStream(it, asset) { _, _ -> } } }.isSuccess) return apk
    apk.delete()
    val part = File.createTempFile("dcc-", ".part", directory)
    try {
        val request = Request.Builder().url(asset.url).build()
        val download = client.newBuilder().followSslRedirects(false).callTimeout(3, TimeUnit.MINUTES).build()
        download.newCall(request).execute().use { response ->
            require(response.isSuccessful && response.request.url.isHttps)
            val body = requireNotNull(response.body)
            require(body.contentLength() == -1L || body.contentLength() == asset.bytes)
            part.outputStream().use { out ->
                var received = 0L
                verifyStream(body.byteStream(), asset) { bytes, count ->
                    out.write(bytes, 0, count)
                    received += count
                    progress((received * 100 / asset.bytes).toInt())
                }
            }
        }
        check(part.renameTo(apk))
        return apk
    } finally {
        part.delete()
    }
}

@Suppress("DEPRECATION")
private fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28)
    signingInfo?.apkContentsSigners.orEmpty().toSet() else signatures.orEmpty().toSet()

@Suppress("DEPRECATION")
private fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

internal data class ApkIdentity(
    val packageName: String, val version: String?, val code: Long, val signers: Set<String>
)

internal fun isExpectedUpgrade(current: ApkIdentity, next: ApkIdentity, tag: String): Boolean =
    next.packageName == current.packageName && next.version == tag.removePrefix("v") &&
        newerRelease(tag, current.version.orEmpty()) && next.code > current.code &&
        next.signers.isNotEmpty() && next.signers == current.signers

private fun PackageInfo.identity() = ApkIdentity(packageName, versionName, code(),
    signers().mapTo(mutableSetOf()) { it.toCharsString() })

@Suppress("DEPRECATION")
internal fun verifyUpgrade(context: Context, apk: File, tag: String) {
    val pm = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val current = pm.getPackageInfo(context.packageName, flags)
    val next = requireNotNull(pm.getPackageArchiveInfo(apk.absolutePath, flags))
    require(isExpectedUpgrade(current.identity(), next.identity(), tag))
}
