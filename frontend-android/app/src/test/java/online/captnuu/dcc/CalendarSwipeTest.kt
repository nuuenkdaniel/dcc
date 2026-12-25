package online.captnuu.dcc

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarSwipeTest {
    @Test fun oneWeekAcrossYearAndBack(){
        val friday=LocalDate.parse("2026-12-25")
        val next=friday.moveCalendar(false,1,25)
        assertEquals("2027-01-01",next.toString())
        assertEquals(friday,next.moveCalendar(false,-1,1))
    }
    @Test fun remembersTheThirtyFirstThroughFebruary(){
        for(year in listOf(2027,2028)){
            val january=LocalDate.of(year,1,31)
            val february=january.moveCalendar(true,1,31)
            assertEquals(if(year==2028)29 else 28,february.dayOfMonth)
            assertEquals(january,february.moveCalendar(true,-1,31))
            assertEquals(LocalDate.of(year,3,31),february.moveCalendar(true,1,31))
        }
    }
    @Test fun shortDragsStayPutAndLongSwipesOnlyMoveOnce(){
        assertEquals(0L,calendarSwipeStep(-39f,40f))
        assertEquals(0L,calendarSwipeStep(39f,40f))
        assertEquals(1L,calendarSwipeStep(-400f,40f))
        assertEquals(-1L,calendarSwipeStep(400f,40f))
    }
}
