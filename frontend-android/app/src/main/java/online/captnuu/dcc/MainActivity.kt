package online.captnuu.dcc

import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    private var launch by mutableStateOf<Launch?>(null)

    private fun accept(intent:Intent) {
        if(intent.action==OPEN_MORNING) MorningAlarm.dismiss(this)
        launch=intent.action?.takeIf { it in listOf(OPEN_MORNING,OPEN_JIRA,TodayTasksWidget.OPEN_TASKS) }?.let(::Launch)
    }

    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        accept(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState==null)accept(intent)
        val model = (application as DccApplication).workspace
        setContent {
            CompositionLocalProvider(LocalLaunch provides launch) {
                DccTheme { DccApp(model) }
            }
        }
    }
}

internal class Launch(val action:String)
internal val LocalLaunch=compositionLocalOf<Launch?> { null }
internal val LocalEditors=compositionLocalOf<MutableSet<Any>?> { null }
