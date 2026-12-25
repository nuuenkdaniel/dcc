package online.captnuu.dcc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DayTasksTest {
    private val day = LocalDate.of(2026, 12, 3)
    private val planner = JSONObject("""{"actions":[
      {"data":{"id":"a","date":"2026-12-03","preparationId":"p","title":"Past paper","minutes":20}},
      {"data":{"id":"b","date":"2026-12-03","preparationId":"p","title":"Exercises","completed":true}},
      {"data":{"id":"c","date":"2026-12-03","preparationId":"q","title":"Notes","notes":"Past paper"}},
      {"data":{"id":"d","date":"2026-12-04","preparationId":"p","title":"Past paper tomorrow"}}
    ],"preparations":[{"data":{"id":"q","title":"Past paper"}}]}""")
    private val all = dayTasks(day, emptyList(), emptySet(), planner)
    @Test fun localSearchMatchesOnlyStepTitlesOnThisDay() {
        val visible = all.filter("PAper", false, emptySet()).second.single()
        assertTrue(visible.expanded)
        assertEquals("a", visible.rows.single().id)
        assertEquals(2, visible.group.steps.size)
        assertEquals(1, visible.group.done)
        assertEquals(20, visible.group.remaining)
        assertEquals(3, all.total)
        assertEquals(1, all.done)
    }
    @Test fun closeRestoresOpenGroupsAndOpenOnlyRespectsUndoWindow() {
        val expanded = setOf("preparations:q")
        assertTrue(all.filter("Exercises", true, expanded).second.isEmpty())
        assertEquals("b", all.filter("Exercises", true, expanded, setOf("step:b")).second.single().rows.single().id)
        val restored = all.filter("", false, expanded).second
        assertEquals(listOf(false, true), restored.map { it.expanded })
        assertEquals(3, restored.sumOf { it.rows.size })
    }
}
