package online.captnuu.dcc

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class MorningSummaryTest {
    private val zone = ZoneId.of("America/New_York")
    private val now = Instant.parse("2026-12-26T14:20:00Z")
    private val fresh = morningSources.associateWith { now }
    private fun event(name:String, start:String, end:String, all:Boolean=false) =
        """{"title":"$name","start":"$start","end":"$end","allDay":$all}"""
    private val day = event("Reading week","2026-12-25","2026-12-27",true)
    private val active = event("Overnight","2026-12-25T23:00","2026-12-26T11:30")
    private val later = event("Study group","2026-12-26T10:00","2026-12-26T11:00")
    private fun task(name:String, attr:String="") =
        """{"id":"$name","title":"$name","date":"2026-12-26"$attr}"""
    private fun action(name:String, attr:String="") = """{"version":1,"data":${task(name,attr)}}"""
    private fun email(sender:String, flag:Boolean=true, at:String=now.toString()) =
        """{"override":$flag,"data":{"sender":"$sender","receivedAt":"$at"}}"""
    private fun summary(events:String="",tasks:String="",actions:String="",mail:String="",
        times:Map<String,Instant> = fresh, signed:Boolean=true) = morningSummary(
        WorkspaceState(signedIn=signed,snapshots=mapOf(
            "calendar" to """{"events":[$events]}""",
            "task" to """{"data":{"tasks":[$tasks]}}""",
            "planner" to """{"actions":[$actions]}""",
            "mail" to """{"briefing":[$mail]}"""
        )),now,zone,times)

    @Test fun firstFutureWinsAndEndedEventsDisappear(){
        val ended = event("Done","2026-12-26T08:00","2026-12-26T09:20")
        val s=summary("$later,$ended,$active,$day",task("One"))!!
        assertEquals("3 events, 1 task due",s.title)
        assertEquals("First: Study group at 10:00 AM",s.line)
        assertEquals("All day  Reading week\n11:00 PM  Overnight\n10:00 AM  Study group\n\nOne",s.expanded)
        assertNull(summary(ended))
        assertEquals("Now: Overnight until 11:30 AM",summary("$day,$active")!!.line)
        assertEquals("All day: Reading week",summary(day)!!.line)
        assertEquals("1 event",summary(day)!!.title)
    }
    @Test fun tasksFollowWidgetAndExcludeJira(){
        val manual=listOf(task("plain"),task("first", ""","important":true"""),
            task("done",""","completed":true"""),task("gone",""","deleted":true""")).joinToString()
        val actions=listOf(action("study",""","preparationId":"exam""""),action("project"),
            action("dismissed",""","dismissed":true"""),action("jira",""","source":"jira"""")).joinToString()
        val s=summary(tasks=manual,actions=actions)!!
        assertEquals("4 tasks due",s.title)
        assertEquals("first",s.line)
        assertEquals("first\nplain\nstudy\nand 1 more",s.expanded)
        assertEquals("1 event, 1 task due",summary(later,task("one"))!!.title)
    }
    @Test fun limitsAndBlanks(){
        val s=summary(List(6){day}.joinToString(),(1..5).joinToString{task("t$it")})!!
        assertEquals(4,s.expanded.lines().count{it.startsWith("All day")})
        assertEquals(2,s.expanded.lines().count{it=="and 2 more"})
        assertEquals("Untitled task",summary(tasks=task(" "))!!.line)
        assertEquals("All day: Untitled event",summary(day.replace("Reading week",""))!!.line)
    }
    @Test fun briefingUsesEasternDateAndDistinctNames(){
        val a=email("Registrar’s Office")
        assertEquals("1 important email",summary(mail=a)!!.title)
        assertEquals("Registrar’s Office",summary(mail=a)!!.line)
        assertEquals("2 important emails: Registrar’s Office",summary(mail="$a,$a")!!.expanded)
        val mail=listOf(a,email("Sam"),email("Third"),email("Hidden",false),
            email("Yesterday",at="2026-12-26T04:59:00Z")).joinToString()
        assertEquals("3 important emails: Registrar’s Office, Sam",summary(mail=mail)!!.expanded)
        assertEquals("1 task due",summary(tasks=task("t"),mail=a)!!.title)
    }
    @Test fun staleAndSilent(){
        val old=Instant.parse("2026-12-26T02:40:00Z")
        for(name in morningSources-"mail"){
            val s=summary(day,times=fresh+(name to old))!!
            assertTrue(s.expanded.endsWith("Last updated yesterday at 9:40 PM"))
        }
        assertTrue(summary(day,times=fresh+("task" to old)+("planner" to old.minusSeconds(86400)))!!
            .expanded.endsWith("Last updated Dec 24 at 9:40 PM"))
        assertNull(summary(mail=email("Sam"),times=fresh+("mail" to old)))
        assertNull(summary(times=emptyMap()))
        assertNull(summary(day,signed=false))
        assertNull(morningSummary(WorkspaceState(signedIn=true),now,zone,fresh))
    }
}
