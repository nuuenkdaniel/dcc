package online.captnuu.dcc

import org.json.JSONArray
import org.json.JSONObject

internal val JSONObject.mailId get() = getJSONObject("data").getString("id")
private fun JSONObject.received() = mailTime(getJSONObject("data").optString("receivedAt"))?.toInstant()
private fun JSONObject.messages() = optJSONArray("messages").objects()

internal fun mergeMail(old:JSONObject, page:JSONObject, append:Boolean=false):JSONObject {
    val fresh = page.messages()
    val loaded = old.messages()
    val ids = fresh.map { it.mailId }.toSet()
    val cutoff = fresh.mapNotNull { it.received() }.minOrNull()
    val keep = when {
        append -> loaded
        page.isNull("nextCursor") -> emptyList()
        else -> {
            if (loaded.any { it.mailId in ids }) page.put("nextCursor",old.opt("nextCursor") ?: JSONObject.NULL)
            loaded.filter { cutoff == null || it.received()?.isBefore(cutoff) == true }
        }
    }
    return page.put("messages",JSONArray((fresh+keep).distinctBy { it.mailId }.sortedByDescending { it.received() }))
}

internal fun JSONObject.markMail(id:String,important:Boolean):JSONObject {
    for (row in messages()+optJSONArray("briefing").objects()) {
        if(row.mailId==id) row.put("override",important)
    }
    return this
}
