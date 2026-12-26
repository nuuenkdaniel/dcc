package online.captnuu.dcc

import android.content.Context
import java.time.Instant

internal val morningSources = listOf("task", "planner", "calendar", "mail")
internal fun Context.morningPrefs() = getSharedPreferences("morning-summary", Context.MODE_PRIVATE)
internal fun Context.morningRefreshTimes(): Map<String, Instant> {
    val prefs = morningPrefs()
    return morningSources.mapNotNull { name ->
        prefs.getLong("refresh-$name", 0).takeIf { it > 0 }?.let { name to Instant.ofEpochMilli(it) }
    }.toMap()
}
