package online.captnuu.dcc
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Rule
import org.junit.Test

class DesignCaptureTest {
    @Test fun undoWhileSavingUsesConfirmedVersion() {
        var row by mutableStateOf(DayTask("one","Return books"))
        val writes=mutableListOf<Boolean>()
        compose.mainClock.autoAdvance=false
        compose.setContent { DccTheme(true) {
            TaskList(DayTasks(listOf(row),emptyList()),"",{},{},true,{
                writes.add(!it.completed)
                row=it.copy(completed=!it.completed,saving=true)
            },{})
        } }
        compose.onNodeWithText("Open only").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithContentDescription("Complete Return books").performClick()
        compose.mainClock.advanceTimeBy(Motion.Fast.toLong())
        compose.onNodeWithContentDescription("Reopen Return books").performClick()
        compose.mainClock.advanceTimeBy(Motion.Fast.toLong())
        compose.runOnIdle {
            check(writes==listOf(true))
            row=row.copy(saving=false)
        }
        compose.mainClock.advanceTimeBy(Motion.UndoWindow)
        compose.runOnIdle {
            check(writes==listOf(true,false))
            row=row.copy(saving=false)
        }
        compose.mainClock.advanceTimeBy(Motion.Standard.toLong()+50)
        compose.onNodeWithContentDescription("Complete Return books").assertIsDisplayed()
        compose.onNodeWithText("Saving…").assertDoesNotExist()
    }
    private val date = java.time.LocalDate.of(2026,12,3)
    private val events = listOf(
        Appointment("lecture","Linear algebra lecture","10:00","11:15","School","Room 204"),
        Appointment("sync","Team sync","1:00","1:30","Work","Video call"),
        Appointment("climbing","Climbing with friends","6:30","7:30","Personal")
    )
    private val dots = mapOf(1 to "work",2 to "school personal",3 to "school work personal",4 to "work",6 to "club",
        7 to "school",9 to "school",10 to "school personal",11 to "school",13 to "club",15 to "work",19 to "personal")
        .mapKeys { date.withDayOfMonth(it.key) }.mapValues { it.value.split(" ") }
    private val tasks = DayTasks(listOf(
        DayTask("a","Email the registrar about my transcript",important=true),
        DayTask("b","Pick up the package"),DayTask("c","Draft notes for team sync",true)
    ),listOf(
        DayGroup("algebra","Linear algebra final","Exam in 7 days",listOf(
            DayTask("1","Eigenvalues practice",true,30,group="algebra"),
            DayTask("2","Diagonalization notes",false,25,group="algebra"),
            DayTask("3","Past paper, questions 1–4",false,20,group="algebra")
        )),
        DayGroup("os","Operating systems project","Due in 8 days",listOf(
            DayTask("4","Design",false,45,group="os"),DayTask("5","Implementation",false,45,group="os")
        ))
    ))

    @Test fun todayFrames() {
        val frames=mapOf("Main" to 1286,"MainSearch" to 952,"Month" to 960,"Offline" to 844)
        var frame by mutableStateOf("Main")
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)) {
                DccTheme(dark) {
                    val c=LocalDccColors.current
                    key(frame,dark) {
                        Column(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture")) {
                            Box(Modifier.weight(1f).padding(horizontal=20.dp)) {
                                TodayPage(date,frame=="Month",dots,{if(frame=="Offline")emptyList() else events},androidx.compose.foundation.lazy.rememberLazyListState(),
                                    {},{},{},if(frame=="Offline")null else ({}),{},{},0.dp,offline=frame=="Offline",banners={
                                      if(frame=="Offline") {
                                        SaveBanner(true,"You’re offline","Showing what was saved at 9:20 AM",true){}
                                        SaveBanner(true,"One task didn’t save","Book dentist appointment"){}
                                      }
                                    }) {
                                    if(frame=="Offline")TaskList(DayTasks(listOf(tasks.tasks[1],DayTask("water","Water the plants",saving=true)),emptyList()),"",{},{},false,{},{},offline=true) else
                                    TaskList(tasks,"",{},{},true,{},{},listOf("algebra"),if(frame=="MainSearch")"notes" else "",false)
                                }
                            }
                            TabBar(Destination.Today,{},inset=0.dp) {
                                Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)) {
                                    HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
        for (name in frames.keys) for (night in listOf(true,false)) {
            compose.runOnIdle { frame=name; dark=night }
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }

    @Test fun findStepAndClose() {
        compose.setContent { DccTheme(true) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TaskList(tasks,"",{},{},false,{},{},listOf("os"))
            }
        } }
        compose.onNodeWithTag("task-tools").performScrollTo().performClick()
        compose.onNodeWithTag("task-find").assertIsFocused().performTextInput("NOTES")
        compose.onNodeWithText("Operating systems project").assertDoesNotExist()
        compose.onNodeWithText("Diagonalization notes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 of 8 done").assertExists()
        compose.onNodeWithText("1 of 3").assertExists()
        compose.onNodeWithContentDescription("Close search").performScrollTo().performClick()
        compose.onNodeWithText("Diagonalization notes").assertDoesNotExist()
        compose.onNodeWithText("Implementation").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("task-add").assertExists()
    }
    @Test fun tabBars() {
        var tab by mutableStateOf(Destination.Today)
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                DccTheme(dark) {
                    Box(Modifier.width(390.dp).background(LocalDccColors.current.bg).testTag("capture")) {
                        TabBar(tab, {}, inset = 0.dp) {
                            Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)) {
                                HermesPill(androidx.compose.ui.text.input.TextFieldValue(), {}, {}, {}, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
        for (item in Destination.entries) for (night in listOf(true, false)) {
            compose.runOnIdle { tab = item; dark = night }
            compose.waitForIdle()
            capture(headers[item.ordinal].name + (if (night) "" else "Light") + "Bar")
        }
    }

    @Test fun tabInterrupt() {
        var tab by mutableStateOf(Destination.Today)
        compose.mainClock.autoAdvance = false
        compose.setContent { DccTheme(true) { TabBody(tab) { androidx.compose.material3.Text(it.name) } } }
        compose.runOnIdle { tab = Destination.Focus }
        compose.mainClock.advanceTimeBy(Motion.TabOut.toLong() / 2)
        compose.runOnIdle { tab = Destination.Today }
        compose.mainClock.advanceTimeBy(Motion.Standard * 3L)
        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onNodeWithText("Focus").assertDoesNotExist()
    }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Header(val name: String, val title: String, val subtitle: String)
    private val headers = listOf(
        Header("Main", "Thursday", "December 3"),
        Header("Inbox", "Inbox", "6 of 214 messages on this phone"),
        Header("Focus", "Focus", "75 minutes for the linear algebra final"),
        Header("Projects", "Projects", "4 active")
    )

    @Test fun tabHeaders() {
        var sample by mutableStateOf(headers.first())
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                DccTheme(dark) {
                    Box(Modifier.width(390.dp).background(LocalDccColors.current.bg).testTag("capture").padding(horizontal = 20.dp)) {
                        TabHeader(sample.title, sample.subtitle, {}, if (sample.name == "Projects") ({}) else null, statusInset = 0.dp)
                    }
                }
            }
        }
        for (header in headers) for (night in listOf(true, false)) {
            compose.runOnIdle { sample = header; dark = night }
            compose.waitForIdle()
            val name = header.name + if (night) "" else "Light"
            capture(name + "Header")
        }
    }

    private fun capture(name: String) {
        val bitmap = compose.onNodeWithTag("capture").captureToImage().asAndroidBitmap()
        val dir = checkNotNull(compose.activity.getExternalFilesDir("design"))
        File(dir, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
