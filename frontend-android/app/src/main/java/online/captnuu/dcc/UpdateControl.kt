package online.captnuu.dcc

import android.app.Application
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val HOUR = 3_600_000L
private const val RETRY = 15 * 60_000L

fun releaseVersion(tag:String):List<Int>?=Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(tag)?.groupValues?.drop(1)?.map{it.toIntOrNull()?:return null}
fun newerRelease(tag:String,current:String):Boolean {val a=releaseVersion(tag)?:return false;val b=releaseVersion(current)?:return false;for(i in 0..2){if(a[i]!=b[i])return a[i]>b[i]};return false}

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

    private val directory = File(app.cacheDir, "updates")
    var progress by mutableIntStateOf(-1)
        private set
    var ready by mutableStateOf<File?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    val installing get() = progress >= 0 || ready != null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            directory.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 24 * HOUR }
                ?.forEach { it.delete() }
        }
    }

    fun download() {
        if (installing || tag.isEmpty()) return
        val requested = tag
        problem = null
        progress = 0
        viewModelScope.launch {
            try {
                val asset = withContext(Dispatchers.IO) { latestUpdate(client, installed) }
                if (asset == null || asset.tag != requested) {
                    tag = asset?.tag.orEmpty()
                    prefs.edit().putString("available", tag).apply()
                    return@launch
                }
                val file = withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()
                    val apk = downloadUpdate(client, asset, directory) { percent ->
                        job.ensureActive()
                        progress = percent
                    }
                    try {
                        verifyUpgrade(getApplication(), apk, requested)
                    } catch (error: Exception) {
                        apk.delete()
                        throw error
                    }
                    apk
                }
                if (tag == requested) ready = file
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                problem = "Couldn’t download or verify DCC. Tap to retry."
            } finally {
                progress = -1
            }
        }
    }

    fun finishInstall(message: String? = null) {
        ready = null
        problem = message
    }

    fun dismiss() {
        dismissed = tag
        prefs.edit().putString("dismissed", tag).apply()
    }

    fun checkForUpdates(manual: Boolean = false) {
        if (busy || installing) return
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
                    latestUpdate(client, installed)?.tag.orEmpty()
                }
                if (installing) return@launch
                if (available != tag) problem = null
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

// The activity owns the handoff so switching tabs or closing Settings cannot
// launch a second installer. Never open Android UI while DCC is in the background.
@Composable internal fun UpdateInstaller(updates: UpdateModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var requestedPermission by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            updates.finishInstall("Install permission needed. Tap to retry.")
        }
        requestedPermission = false
    }
    val apk = updates.ready
    LaunchedEffect(lifecycle, apk, requestedPermission) {
        if (apk == null || requestedPermission) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (updates.ready != apk) return@repeatOnLifecycle
            try {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    requestedPermission = true
                    permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", context.packageName, null)))
                } else {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", apk)
                    @Suppress("DEPRECATION")
                    val intent = Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(intent)
                    updates.finishInstall()
                }
            } catch (_: Exception) {
                requestedPermission = false
                updates.finishInstall("Couldn’t open the installer. Tap to retry.")
            }
        }
    }
}

@Composable fun UpdateControl(compact: Boolean = false) {
    val updates = LocalUpdates.current ?: return
    val tag = updates.tag
    val status = when {
        updates.progress == 100 -> "Verifying DCC $tag…"
        updates.progress >= 0 -> "Downloading DCC $tag · ${updates.progress}%"
        updates.ready != null -> "Ready to install DCC $tag"
        else -> updates.problem
    }
    if (compact) {
        UpdateNotice(tag, updates.visible, updates::dismiss, updates::download, status, updates.installing)
        return
    }
    ActionButton(if (updates.busy) "Checking…" else "Check for updates", Modifier.fillMaxWidth(),
        false, !updates.busy && !updates.installing, icon = R.drawable.dcc_refresh) { updates.checkForUpdates(manual = true) }
    if (tag.isNotEmpty()) SettingsRow(R.drawable.dcc_down, status ?: "Update available: $tag",
        if (updates.installing) "" else "Download and install", !updates.installing, updates::download)
    if (updates.failed) Label("Could not check updates. Try again when connected.")
    else if (!updates.busy && tag.isEmpty()) Label("No newer Android release available.")
}

@Composable internal fun UpdateNotice(tag: String, visible: Boolean, dismiss: () -> Unit, open: () -> Unit,
    status: String? = null, installing: Boolean = false) {
    AnimatedVisibility(visible, enter = expandVertically(Motion.move()) + fadeIn(Motion.move()),
        exit = shrinkVertically(Motion.leave()) + fadeOut(Motion.leave())) {
        val c = LocalDccColors.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp)
                .dccPress(RoundedCornerShape(14.dp), visible && !installing, label = "Download and install DCC", onClick = open)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 10.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Glyph(R.drawable.dcc_down, 20, c.ac)
                Text(status ?: "DCC $tag available", style = fig(15, 600), color = c.ac)
            }
            if (!installing) RoundAction(R.drawable.dcc_x, "Dismiss this update", visible, dismiss)
        }
    }
}

@Composable internal fun UpdateAvailable(message:String,get:()->Unit){
 SettingsRow(R.drawable.dcc_down,message,"Get it",click=get)
}
