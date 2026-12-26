package online.captnuu.dcc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = (application as DccApplication).workspace
        val showTasks = intent.action == TodayTasksWidget.OPEN_TASKS
        setContent { DccTheme { DccApp(model, showTasks, intent.action==OPEN_JIRA) } }
    }
}
