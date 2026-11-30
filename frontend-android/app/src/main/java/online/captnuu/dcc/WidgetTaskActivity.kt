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
        val add = intent.action == TodayTasksWidget.ADD
        val owner = intent.getStringExtra("owner")
        val date = intent.getStringExtra("date")
        val actionKey = intent.getStringExtra("key")
        val revision = intent.getIntExtra("revision", -1)
        if (owner == null || date == null || (!add && (intent.action != TodayTasksWidget.COMPLETE || actionKey == null))) {
            finish()
            return
        }
        setContent {
            DccTheme {
                val state by model.state.collectAsStateWithLifecycle()
                var title by rememberSaveable { mutableStateOf("") }
                var target by rememberSaveable { mutableStateOf(actionKey) }
                var receipt by rememberSaveable { mutableStateOf<String?>(null) }
                var error by rememberSaveable { mutableStateOf("") }
                var waitingTooLong by rememberSaveable { mutableStateOf(false) }
                val valid = model.widgetOwner() == owner && date == LocalDate.now().toString()
                val ready = valid && state.signedIn && state.online && "task" in state.snapshots
                val focus = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current

                fun submit() {
                    if (receipt != null || !ready) return
                    try {
                        if (add) {
                            val clean = title.trim()
                            if (clean.isEmpty()) return
                            val id = UUID.randomUUID().toString()
                            target = "task:$id"
                            receipt = model.saveManualTask(null, normalizeTask(JSONObject()
                                .put("id", id).put("title", clean).put("date", date)
                                .put("notes", "").put("completed", false)))
                        } else {
                            val row = widgetTasks(state, date).firstOrNull { it.key == actionKey && it.revision == revision }
                                ?: error("This task changed. Check the updated widget.")
                            receipt = model.completeWidgetTask(row, owner, date)
                        }
                        keyboard?.hide()
                        error = ""
                    } catch (failure: Exception) {
                        error = failure.message ?: "Couldn’t save this task."
                    }
                }

                LaunchedEffect(ready, valid) {
                    if (state.restoring) return@LaunchedEffect
                    if (!add && receipt == null && error.isEmpty()) {
                        if (ready) submit()
                        else error = if (!valid) "The widget is out of date. Open DCC and try again." else "Connect to save this task."
                    }
                    if (add && ready && receipt == null) {
                        focus.requestFocus()
                        keyboard?.show()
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
                        val key = target.orEmpty()
                        val id = key.substringAfter(':')
                        val saved = if (key.startsWith("planner:")) {
                            state.snapshots["planner"]?.let(::JSONObject)?.optJSONArray("actions").objects()
                                .any { it.optJSONObject("data")?.let { data -> data.optString("id") == id && data.optBoolean("completed") } == true }
                        } else {
                            state.snapshots["task"]?.let(::JSONObject)?.optJSONObject("data")?.optJSONArray("tasks").objects()
                                .any { it.optString("id") == id && (add || it.optBoolean("completed")) }
                        }
                        if (saved) finish()
                    }
                }

                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text(if (add) "Add a task for today" else "Complete task") },
                    text = {
                        Column {
                            if (add && receipt == null) OutlinedTextField(
                                value = title,
                                onValueChange = { title = it.take(240) },
                                modifier = Modifier.focusRequester(focus),
                                label = { Text("Task title") },
                                singleLine = true,
                                enabled = ready,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                            )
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
                        if (add && receipt == null) TextButton(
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
