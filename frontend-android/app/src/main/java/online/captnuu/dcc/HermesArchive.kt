package online.captnuu.dcc

import org.json.JSONArray

// Encrypted by SessionStore. Only completed exchanges, never tool data or recovery tokens.
internal class HermesArchive(private val store: SessionStorage) {
    fun read(): List<HermesChatEntry> {
        val raw = store.read() ?: return emptyList()
        val pairs = JSONArray(raw)
        require(pairs.length() <= 100)
        return (0 until pairs.length()).flatMap { readChat(pairs.getJSONArray(it)) }
    }

    fun merge(history: List<HermesChatEntry>, timeline: List<HermesChatEntry>): List<HermesChatEntry> {
        val turns = history.chunked(2).associateByTo(linkedMapOf()) { it.first().turnKey }
        for ((turn, entries) in timeline.groupBy { it.turnKey }) {
            val user = entries.find { it.id == "chat-user:$turn" } ?: continue
            val reply = entries.find { it.id == "reply:$turn" } ?: continue
            if (user.text.isBlank() || reply.text.isBlank()) continue
            turns[turn] = listOf(user, reply)
        }
        val recent = turns.values.toList().takeLast(100)
        val merged = recent.flatten()
        if (merged != history) store.write(JSONArray(recent.map(::chatJson)).toString())
        return merged
    }

}

internal fun transcript(state: HermesState): List<HermesChatEntry> {
    val live = visibleChat(state)
    if (!state.conversationFirst) return live
    return (state.archive + live).distinctBy { it.id }.filterNot {
        it.kind == "receipt" || it.id.startsWith("sync:") || it.id.startsWith("tools:")
    }
}
