package online.captnuu.dcc

import java.time.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class EaseEventTest {
    private val form=EventForm("Study group","","",false,"2026-03-07T22:00","2026-03-08T00:30","school")
    @Test fun midnightAndSpringClock(){
        val zone=ZoneId.of("America/New_York")
        assertEquals("2026-03-08T01:30",form.moveStart("2026-03-07T23:00",zone).end)
        assertEquals("2026-03-08T04:30",form.moveStart("2026-03-08T01:00",zone).end)
        assertEquals("12:00 AM",LocalTime.MIDNIGHT.clockLabel())
    }
    @Test fun roundTripAndFailedDraft(){
        for(end in listOf("2026-12-04","2026-12-06")){
            val draft=form.copy(allDay=true,start="2026-12-03",end=end)
            assertEquals(end,calendarInstant(afterLast(lastDay(draft.end)),true))
            assertEquals(LocalDate.parse(end).plusDays(4).toString(),draft.moveStart("2026-12-07").end)
        }
    }
    @Test fun calendarBoundaries(){
        val day=LocalDate.parse("2026-12-03")
        val data=JSONObject().put("coverageStart","2026-12-03T00:00:00Z").put("coverageEnd","2026-12-04T00:00:00Z")
        assertTrue(data.coversDay(day,ZoneOffset.UTC))
        assertFalse(data.coversDay(day.plusDays(1),ZoneOffset.UTC))
        val a=JSONObject().put("calendarId","school").put("id","1").put("uid","A")
        val b=JSONObject(a.toString()).put("id","2")
        assertTrue(repeatingEvent(a,listOf(a,b)))
        assertFalse(repeatingEvent(a,listOf(a,b.put("calendarId","work"))))
        assertTrue(repeatingEvent(a.put("recurrenceId","x"),listOf(a)))
    }
}
