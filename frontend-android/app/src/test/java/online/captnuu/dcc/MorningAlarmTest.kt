package online.captnuu.dcc

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class MorningAlarmTest {
    private val zone = ZoneId.of("America/New_York")
    private val now = ZonedDateTime.of(2026,12,26,7,30,0,0,zone)

    @Test fun gapAndOverlap() {
        val spring = ZonedDateTime.of(2026,3,7,12,0,0,0,zone)
        val gap = nextMorning(spring,150)
        assertEquals("2026-03-08T03:30-04:00[America/New_York]",gap.toString())
        assertEquals(LocalTime.of(2,30),nextMorning(gap,150).toLocalTime())
        val fall = ZonedDateTime.of(2026,10,31,12,0,0,0,zone)
        val first = nextMorning(fall,90)
        assertEquals(ZoneOffset.ofHours(-4),first.offset)
        assertEquals(LocalDate.of(2026,11,2),nextMorning(first.plusMinutes(1),90).toLocalDate())
    }
    @Test fun followsLocalZone() {
        val la = now.withZoneSameInstant(ZoneId.of("America/Los_Angeles"))
        assertEquals(now.toInstant().plusSeconds(10800),nextMorning(la,450).toInstant())
        assertEquals(now.plusDays(1),nextMorning(now,450))
    }
    @Test fun bootWindowIncludesThreeHoursOnly() {
        assertFalse(morningDue(now.minusSeconds(1),450,null,true))
        assertTrue(morningDue(now,450,null,true))
        assertTrue(morningDue(now.plusHours(3),450,null,true))
        assertFalse(morningDue(now.plusHours(3).plusSeconds(1),450,null,true))
    }
    @Test fun oncePerDayAndNewTime() {
        val shown = now.toLocalDate().toString()
        assertFalse(morningDue(now,450,shown,false))
        assertTrue(morningDue(now.plusDays(1),450,shown,false))
        assertFalse(morningDue(now,510,null,false))
        assertEquals(now.plusHours(1),nextMorning(now,510))
        assertTrue(morningDue(now.plusHours(1),510,null,false))
    }
}
