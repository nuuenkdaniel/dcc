package online.captnuu.dcc

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class TodayTasksWidgetTest {
    @Test fun widgetShowsOnlyTodaysOpenConfirmedTasksAndActions() {
        val today = "2026-11-30"
        fun task(id: String, date: String = today) = JSONObject()
            .put("id", id).put("title", id).put("date", date).put("completed", false)
        fun action(id: String, version: Int) = JSONObject().put("version", version)
            .put("data", task(id).put("dismissed", id == "dismissed"))
        val manual = JSONArray(listOf(
            task("ordinary"), task("priority").put("important", true),
            task("finished").put("completed", true), task("deleted").put("deleted", true),
            task("future", "2026-12-01"),
        ))
        val state = WorkspaceState(snapshots = mapOf(
            "task" to JSONObject().put("version", 9).put("data", JSONObject().put("tasks", manual)).toString(),
            "planner" to JSONObject().put("actions", JSONArray(listOf(action("action", 3), action("dismissed", 4)))).toString(),
        ))
        assertEquals(listOf("task:priority" to 9, "task:ordinary" to 9, "planner:action" to 3),
            widgetTasks(state, today).map { it.key to it.revision })
    }
}
