package online.captnuu.dcc

import android.app.Application
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val REPOSITORY = "nuuenkdaniel/dcc"
private const val RELEASE_PAGE = "https://github.com/$REPOSITORY/releases/tag/"
private const val HOUR = 3_600_000L
private const val RETRY = 15 * 60_000L

fun releaseVersion(tag:String):List<Int>?=Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(tag)?.groupValues?.drop(1)?.map{it.toIntOrNull()?:return null}
fun newerRelease(tag:String,current:String):Boolean {val a=releaseVersion(tag)?:return false;val b=releaseVersion(current)?:return false;for(i in 0..2){if(a[i]!=b[i])return a[i]>b[i]};return false}

internal fun androidUpdate(release: JSONObject, installed: String): String? {
    val tag = release.optString("tag_name")
    if (release.optBoolean("draft") || release.optBoolean("prerelease") ||
        !newerRelease(tag, installed) || release.optString("html_url") != RELEASE_PAGE + tag) return null
    return tag.takeIf {
        release.optJSONArray("assets").objects().any { asset ->
            asset.optString("state") == "uploaded" && asset.optLong("size") > 0 &&
                asset.optString("name").endsWith(".apk", ignoreCase = true)
        }
    }
}

internal fun updateDue(now: Long, last: Long, failed: Boolean): Boolean =
    last <= 0 || now < last || now - last >= (if (failed) RETRY else HOUR)

internal fun showUpdate(tag: String, installed: String, dismissed: String): Boolean =
    newerRelease(tag, installed) && tag != dismissed

// One owner for the foreground notice and Settings, independent of the keyboard and tab.
internal class UpdateModel(app: Application) : AndroidViewModel(app) {
    private val prefs by lazy { app.getSharedPreferences("dcc-updates", 0) }
    private val installed by lazy { app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty() }
    private val client by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }
    private var loaded = false
    private var last = 0L
    private var dismissed by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var tag by mutableStateOf("")
        private set
    val visible get() = tag.isNotEmpty() && showUpdate(tag, installed, dismissed)

    fun dismiss() {
        dismissed = tag
        prefs.edit().putString("dismissed", tag).apply()
    }

    fun checkForUpdates(manual: Boolean = false) {
        if (busy) return
        if (loaded && !manual && !updateDue(System.currentTimeMillis(), last, failed)) return
        busy = true
        viewModelScope.launch {
            try {
                if (!loaded) {
                    val cached = withContext(Dispatchers.IO) {
                        Triple(prefs.getString("available", "").orEmpty().takeIf { newerRelease(it, installed) }.orEmpty(),
                            prefs.getString("dismissed", "").orEmpty(),
                            if (prefs.getString("installed", "") == installed) prefs.getLong("checked", 0L) else 0L)
                    }
                    tag = cached.first
                    dismissed = cached.second
                    last = cached.third
                    loaded = true
                    if (!manual && !updateDue(System.currentTimeMillis(), last, false)) return@launch
                }
                val available = withContext(Dispatchers.IO) {
                    val request = Request.Builder().url("https://api.github.com/repos/$REPOSITORY/releases/latest")
                        .header("Accept", "application/vnd.github+json").build()
                    client.newCall(request).execute().use { response ->
                        if (response.code == 404) return@use ""
                        require(response.isSuccessful)
                        androidUpdate(JSONObject(response.body!!.string()), installed).orEmpty()
                    }
                }
                last = System.currentTimeMillis()
                failed = false
                tag = available
                prefs.edit().putString("available", available).putString("installed", installed)
                    .putLong("checked", last).apply()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Keep the last verified update reachable during a temporary outage.
                failed = true
                last = System.currentTimeMillis()
            } finally {
                busy = false
            }
        }
    }
}

internal val LocalUpdates = staticCompositionLocalOf<UpdateModel?> { null }

@Composable fun UpdateControl(compact: Boolean = false) {
    val updates = LocalUpdates.current ?: return
    val uri = LocalUriHandler.current
    val tag = updates.tag
    val open = { uri.openUri(RELEASE_PAGE + tag) }
    if (compact) {
        UpdateNotice(tag, updates.visible, updates::dismiss, open)
        return
    }
    ActionButton(if (updates.busy) "Checking…" else "Check for updates", Modifier.fillMaxWidth(),
        false, !updates.busy, icon = R.drawable.dcc_refresh) { updates.checkForUpdates(manual = true) }
    if (tag.isNotEmpty()) UpdateAvailable("Update available: $tag", open)
    if (updates.failed) Label("Could not check updates. Try again when connected.")
    else if (!updates.busy && tag.isEmpty()) Label("No newer Android release available.")
}

@Composable internal fun UpdateNotice(tag: String, visible: Boolean, dismiss: () -> Unit, open: () -> Unit) {
    AnimatedVisibility(visible, enter = expandVertically(Motion.move()) + fadeIn(Motion.move()),
        exit = shrinkVertically(Motion.leave()) + fadeOut(Motion.leave())) {
        val c = LocalDccColors.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp)
                .dccPress(RoundedCornerShape(14.dp), visible, label = "View release on GitHub", onClick = open)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 10.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Glyph(R.drawable.dcc_down, 20, c.ac)
                Text("DCC $tag available", style = fig(15, 600), color = c.ac)
            }
            RoundAction(R.drawable.dcc_x, "Dismiss this update", visible, dismiss)
        }
    }
}

@Composable internal fun UpdateAvailable(message:String,get:()->Unit){
 SettingsRow(R.drawable.dcc_down,message,"Get it",click=get)
}
