package online.captnuu.dcc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

class WidgetTaskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = (application as DccApplication).workspace
        val owner = intent.getStringExtra("owner")
        val date = intent.getStringExtra("date")
        if (intent.action != TodayTasksWidget.ADD || owner == null || date == null) {
            finish()
            return
        }
        setContent {
            DccTheme {
                val state by model.state.collectAsStateWithLifecycle()
                var title by rememberSaveable { mutableStateOf("") }
                var taskId by rememberSaveable { mutableStateOf<String?>(null) }
                var receipt by rememberSaveable { mutableStateOf<String?>(null) }
                var error by rememberSaveable { mutableStateOf("") }
                var waitingTooLong by rememberSaveable { mutableStateOf(false) }
                val valid = model.widgetOwner() == owner && date == LocalDate.now().toString()
                val ready = valid && state.signedIn && state.online && "task" in state.snapshots
                val keyboard = LocalSoftwareKeyboardController.current

                fun submit() {
                    if (receipt != null || !ready) return
                    try {
                        val clean = title.trim()
                        if (clean.isEmpty()) return
                        val id = UUID.randomUUID().toString()
                        taskId = id
                        receipt = model.saveManualTask(null, normalizeTask(JSONObject()
                            .put("id", id).put("title", clean).put("date", date)
                            .put("notes", "").put("completed", false)))
                        keyboard?.hide()
                        error = ""
                    } catch (failure: Exception) {
                        error = failure.message ?: "Couldn’t save this task."
                    }
                }

                val failed = state.failedWrite?.let(::JSONObject)?.optString("id") == receipt && receipt != null
                LaunchedEffect(receipt) {
                    if (receipt != null) {
                        delay(22_000)
                        waitingTooLong = true
                    }
                }
                LaunchedEffect(state.snapshots, receipt, valid) {
                    if (receipt != null && valid) {
                        val saved = state.snapshots["task"]?.let(::JSONObject)
                            ?.optJSONObject("data")?.optJSONArray("tasks").objects()
                            .any { it.optString("id") == taskId }
                        if (saved) finish()
                    }
                }

                            val status = when {
                                failed -> "Couldn’t save. Open DCC to review the change."
                                receipt != null && !valid -> "Workspace changed. Open DCC to check the save."
                                waitingTooLong -> "Save not confirmed yet. Check DCC for the result."
                                receipt != null -> "Saving…"
                                error.isNotEmpty() -> error
                                state.restoring -> "Checking saved sign-in…"
                                !valid -> "Open DCC to refresh the widget."
                                !ready -> "Connect to DCC to add a task."
                                else -> ""
                            }
                EditorOverlay(true, title.isNotBlank() && receipt == null, { finish() }) { close ->
                    WidgetAdd(title,ready,receipt==null,status,close,{title=it.take(240)},::submit)
                }
            }
        }
    }
}

@Composable internal fun WidgetAdd(title:String,ready:Boolean,editing:Boolean,status:String,close:()->Unit,
 change:(String)->Unit,submit:()->Unit,requestFocus:Boolean=true){
 val c=LocalDccColors.current
 SheetBody("Add to today",close){
  if(editing){
   val focus=remember{FocusRequester()}
   androidx.compose.foundation.text.BasicTextField(title,change,Modifier.fillMaxWidth()
    .background(c.sf2,androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).focusRequester(focus),
    enabled=ready,singleLine=true,textStyle=fig(16).copy(color=c.ink),
    cursorBrush=androidx.compose.ui.graphics.SolidColor(c.ac),
    keyboardOptions=sentenceKeyboard.copy(imeAction=ImeAction.Done),keyboardActions=KeyboardActions(onDone={submit()}),
    decorationBox={editor->Box(Modifier.heightIn(min=52.dp).padding(horizontal=14.dp),androidx.compose.ui.Alignment.CenterStart){
     if(title.isEmpty())Text("Task title",color=c.mu,style=fig(16))
     editor()
    }})
   LaunchedEffect(ready){if(ready&&requestFocus)focus.requestFocus()}
  }
  if(status.isNotEmpty())Label(status)
  if(editing)ActionButton("Add task",Modifier.fillMaxWidth(),enabled=ready&&title.isNotBlank(),click=submit)
  else ActionButton("Close",Modifier.fillMaxWidth(),false,click=close)
 }
}
