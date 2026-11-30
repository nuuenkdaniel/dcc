package online.captnuu.dcc

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate

class DccApplication : Application() {
    val workspace by lazy {
        WorkspaceModel(this).also { model ->
            CoroutineScope(Dispatchers.Main.immediate).launch {
                model.state.collect { TodayTasksWidget.renderAll(this@DccApplication, model) }
            }
        }
    }
}

internal data class WidgetTask(val project: Boolean, val revision: Int, val data: JSONObject) {
    val key = (if (project) "planner:" else "task:") + data.getString("id")
    val title = data.getString("title")
}

internal fun widgetTasks(state: WorkspaceState, date: String): List<WidgetTask> {
    val snapshot = workspaceSnapshot(state, "task")
    val tasks = snapshot.optJSONObject("data")?.optJSONArray("tasks").objects()
        .filter { manualTaskVisible(it, date, "", true) }
        .sortedByDescending { it.optBoolean("important") }
        .map { WidgetTask(false, snapshot.optInt("version"), it) }
    val actions = state.snapshots["planner"]?.let(::JSONObject)?.optJSONArray("actions").objects()
        .mapNotNull { entry ->
            val action = entry.optJSONObject("data") ?: return@mapNotNull null
            if (action.optString("date") != date || action.optBoolean("completed") || action.optBoolean("dismissed")) null
            else WidgetTask(true, entry.getInt("version"), action)
        }
    return tasks + actions
}

class TodayTasksWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val model = (context.applicationContext as DccApplication).workspace
        ids.forEach { render(context, manager, it, model) }
        if (!model.state.value.restoring) model.refresh()
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id, (context.applicationContext as DccApplication).workspace)
    }

    companion object {
        internal const val OPEN_TASKS = "online.captnuu.dcc.WIDGET_OPEN_TASKS"
        internal const val ADD = "online.captnuu.dcc.WIDGET_ADD"
        internal const val COMPLETE = "online.captnuu.dcc.WIDGET_COMPLETE"

        internal fun renderAll(context: Context, model: WorkspaceModel) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayTasksWidget::class.java))
            ids.forEach { render(context, manager, it, model) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int, model: WorkspaceModel) {
            val views = RemoteViews(context.packageName, R.layout.today_tasks_widget)
            val state = model.state.value
            val owner = model.widgetOwner()
            val date = LocalDate.now().toString()
            val rows = if (owner != null) widgetTasks(state, date) else emptyList()
            val canWrite = owner != null && state.signedIn && state.online
            val open = PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).setAction(OPEN_TASKS),
                PendingIntent.FLAG_IMMUTABLE)
            fun action(type: String, row: WidgetTask? = null): PendingIntent {
                val intent = Intent(context, WidgetTaskActivity::class.java).setAction(type)
                    .setData(Uri.Builder().scheme("dcc-widget").authority("task")
                        .appendPath(owner ?: "signed-out").appendPath(date)
                        .appendPath(row?.key ?: "add").appendPath(row?.revision?.toString() ?: "").build())
                    .putExtra("owner", owner).putExtra("date", date)
                    .putExtra("key", row?.key).putExtra("revision", row?.revision ?: 0)
                return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            }
            views.setOnClickPendingIntent(R.id.widget_title, open)
            views.setOnClickPendingIntent(R.id.widget_status, open)
            views.setOnClickPendingIntent(R.id.widget_add, if (canWrite) action(ADD) else open)
            views.removeAllViews(R.id.widget_rows)
            // ponytail: fixed-height rows keep click intents immutable; open DCC for overflow.
            val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 168)
            val capacity = ((height - 96) / 48).coerceIn(0, 10)
            val pending = state.pending.mapNotNull { JSONObject(it).optString("key").takeIf(String::isNotEmpty) }.toSet()
            rows.take(capacity).forEach { row ->
                val view = RemoteViews(context.packageName, R.layout.today_task_widget_row)
                val saving = row.key in pending
                view.setTextViewText(R.id.widget_task_title, row.title)
                view.setTextViewText(R.id.widget_check, if (saving) "…" else "☐")
                view.setContentDescription(R.id.widget_check, if (saving) "Saving ${row.title}" else "Complete ${row.title}")
                view.setOnClickPendingIntent(R.id.widget_check, if (canWrite && !saving) action(COMPLETE, row) else open)
                view.setOnClickPendingIntent(R.id.widget_task_title, open)
                views.addView(R.id.widget_rows, view)
            }
            val status = when {
                state.restoring -> "Loading tasks…"
                owner == null -> "Open DCC to sign in"
                !state.online -> "Offline · last synced"
                "task" !in state.snapshots || "planner" !in state.snapshots -> "Open DCC to refresh tasks"
                rows.isEmpty() -> "No unfinished tasks today"
                rows.size > capacity -> "${rows.size - capacity} more · Open DCC"
                else -> ""
            }
            views.setTextViewText(R.id.widget_status, status)
            views.setViewVisibility(R.id.widget_status, if (status.isEmpty()) View.GONE else View.VISIBLE)
            manager.updateAppWidget(id, views)
        }
    }
}
