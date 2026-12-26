package online.captnuu.dcc

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

internal data class MorningSummary(val title: String, val line: String, val expanded: String)

internal fun mailHighlights(mail: JSONObject, today: LocalDate) =
    (mail.optJSONArray("briefing") ?: mail.optJSONArray("messages")).objects().filter {
        it.starred() && receivedEasternToday(it.optJSONObject("data")?.optString("receivedAt").orEmpty(), today)
    }

private data class MorningEvent(val name: String, val start: Instant?, val end: Instant?)

internal fun morningSummary(
    state: WorkspaceState, now: Instant, zone: ZoneId, refreshed: Map<String, Instant>
): MorningSummary? {
    if (!state.signedIn || state.snapshots.isEmpty()) return null
    val today = now.atZone(zone).toLocalDate()
    val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(zone)
    val events = workspaceSnapshot(state, "calendar").optJSONArray("events").objects().mapNotNull {
        val start = it.optString("start")
        val end = it.optString("end")
        val allDay = it.optBoolean("allDay")
        if (!eventOnDay(start, end, allDay, today, zone)) return@mapNotNull null
        val name = it.optString("title").ifBlank { "Untitled event" }
        if (allDay) MorningEvent(name, null, null)
        else MorningEvent(name, eventInstant(start, zone), eventInstant(end, zone)).takeIf { e -> e.end!! > now }
    }.sortedBy { it.start }
    val tasks = widgetTasks(state, today.toString()).filterNot { it.data.optString("source") == "jira" }
        .map { it.title.ifBlank { "Untitled task" } }
    val mail = if (refreshed["mail"]?.atZone(zone)?.toLocalDate() == today) {
        mailHighlights(workspaceSnapshot(state, "mail"), now.atZone(mailZone).toLocalDate())
    } else emptyList()
    if (events.isEmpty() && tasks.isEmpty() && mail.isEmpty()) return null

    val senders = mail.map {
        it.getJSONObject("data").optString("sender").substringBefore('<').trim().trim('"')
    }.filter(String::isNotBlank).distinct().take(2)
    fun count(n: Int, noun: String) = "$n $noun" + if (n == 1) "" else "s"
    val emailCount = count(mail.size, "important email")
    val title = listOfNotNull(
        events.takeIf { it.isNotEmpty() }?.let { count(it.size, "event") },
        tasks.takeIf { it.isNotEmpty() }?.let { count(it.size, "task") + " due" }
    ).joinToString(", ").ifEmpty { emailCount }
    val next = events.firstOrNull { it.start != null && it.start > now }
    val current = events.firstOrNull { it.start != null }
    val line = when {
        next != null -> "First: ${next.name} at ${clock.format(next.start)}"
        current != null -> "Now: ${current.name} until ${clock.format(current.end)}"
        events.isNotEmpty() -> "All day: ${events.first().name}"
        tasks.isNotEmpty() -> tasks.first()
        else -> senders.firstOrNull() ?: emailCount
    }
    fun group(rows: List<String>, limit: Int) = (rows.take(limit) +
        if (rows.size > limit) listOf("and ${rows.size - limit} more") else emptyList()).joinToString("\n")
    val body = mutableListOf<String>()
    if (events.isNotEmpty()) body += group(events.map {
        (it.start?.let(clock::format) ?: "All day") + "  " + it.name
    }, 4)
    if (tasks.isNotEmpty()) body += group(tasks, 3)
    if (mail.isNotEmpty()) body += if (senders.isEmpty()) emailCount else "$emailCount: ${senders.joinToString()}"
    val oldest = listOf("task", "planner", "calendar").mapNotNull(refreshed::get).minOrNull()
    if (oldest != null && oldest.atZone(zone).toLocalDate() < today) {
        val day = oldest.atZone(zone).toLocalDate()
        val label = if (day == today.minusDays(1)) "yesterday" else day.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
        body += "Last updated $label at ${clock.format(oldest)}"
    }
    return MorningSummary(title, line, body.joinToString("\n\n"))
}
