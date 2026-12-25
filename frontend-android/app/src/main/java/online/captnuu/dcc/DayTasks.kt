package online.captnuu.dcc

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import org.json.JSONObject

internal data class DayTask(
    val id: String, val title: String, val completed: Boolean = false,
    val minutes: Int? = null, val important: Boolean = false, val saving: Boolean = false,
    val group: String? = null, val planned: Boolean = false
) {
    val key get() = (if (planned) "step:" else "task:") + id
}

internal data class DayGroup(val id: String, val title: String, val detail: String, val steps: List<DayTask>) {
    val done get() = steps.count { it.completed }
    val remaining get() = steps.filterNot { it.completed }.sumOf { it.minutes ?: 0 }
}

internal data class VisibleGroup(val group: DayGroup, val expanded: Boolean, val rows: List<DayTask>)

internal data class DayTasks(val tasks: List<DayTask>, val groups: List<DayGroup>) {
    val total = tasks.size + groups.sumOf { it.steps.size }
    val done = tasks.count { it.completed } + groups.sumOf { it.done }

    fun filter(query: String, onlyOpen: Boolean, expanded: Set<String>, grace: Set<String> = emptySet()): Pair<List<DayTask>, List<VisibleGroup>> {
        val term = query.trim()
        fun matches(task: DayTask) = task.title.contains(term, ignoreCase = true) &&
            (!onlyOpen || !task.completed || task.key in grace)
        return tasks.filter(::matches) to groups.mapNotNull { group ->
            val rows = group.steps.filter(::matches)
            if (rows.isEmpty()) null else VisibleGroup(group, term.isNotEmpty() || group.id in expanded, rows)
        }
    }
}

internal fun dayTasks(
    day: LocalDate, manual: List<JSONObject>, pendingIds: Set<String>, planner: JSONObject
): DayTasks {
    val tasks = manual.filter { manualTaskVisible(it, day.toString(), "", false) }
        .sortedByDescending { it.optBoolean("important") }.map {
            DayTask(it.getString("id"), it.optString("title"), it.optBoolean("completed"),
                important = it.optBoolean("important"), saving = it.optString("id") in pendingIds)
        }.toMutableList()
    val steps = planner.optJSONArray("actions").objects().mapNotNull { entry ->
        val data = entry.optJSONObject("data") ?: return@mapNotNull null
        if (data.optString("date") != day.toString() || data.optBoolean("dismissed")) return@mapNotNull null
        val preparation = data.optString("preparationId")
        val group = when {
            preparation.isNotBlank() -> "preparations:$preparation"
            data.optBoolean("assignmentStep") -> "projects:" + data.optString("projectId")
            else -> null
        }
        val step = DayTask(data.getString("id"), data.optString("title"), data.optBoolean("completed"),
            data.optInt("minutes"), saving = entry.optBoolean("pending"), group = group, planned = true)
        if (group == null) { tasks.add(step); null } else step
    }
    return DayTasks(tasks, steps.groupBy { requireNotNull(it.group) }.map { (key, rows) ->
        val type = key.substringBefore(':')
        val source = planner.optJSONArray(type).objects().mapNotNull { it.optJSONObject("data") }
            .find { it.optString("id") == key.substringAfter(':') }
        val due = source?.let { it.optString("dueDate").ifBlank { it.optString("examDate") } }
        val detail = runCatching { DAYS.between(day, LocalDate.parse(due)) }.getOrNull()?.let {
            val label = if (type == "preparations") "Exam" else "Due"
            when (it) {
                0L -> "$label today"
                1L -> "$label tomorrow"
                else -> if (it > 0) "$label in $it days" else "$label ${-it} days ago"
            }
        }.orEmpty()
        DayGroup(key, source?.optString("title") ?: "Planned work", detail, rows)
    })
}
