package online.captnuu.dcc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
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

                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("Add a task for today") },
                    text = {
                        Column {
                            if (receipt == null) {
                                // The dialog attaches its field in a separate composition.
                                val focus = remember { FocusRequester() }
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it.take(240) },
                                    modifier = Modifier.focusRequester(focus),
                                    label = { Text("Task title") },
                                    singleLine = true,
                                    enabled = ready,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { submit() }),
                                )
                                LaunchedEffect(ready, state.restoring) {
                                    if (ready && !state.restoring) focus.requestFocus()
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
                            if (status.isNotEmpty()) Text(status)
                        }
                    },
                    confirmButton = {
                        if (receipt == null) TextButton(
                            onClick = ::submit,
                            enabled = ready && title.isNotBlank(),
                        ) { Text("Add task") }
                    },
                    dismissButton = { TextButton(onClick = { finish() }) { Text(if (receipt == null) "Cancel" else "Close") } },
                )
            }
        }
    }
}
