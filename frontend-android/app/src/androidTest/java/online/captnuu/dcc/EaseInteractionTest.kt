package online.captnuu.dcc

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class EaseInteractionTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun coldOfflineWeekAndMidnight(){
        var today by mutableStateOf(LocalDate.of(2026,12,3))
        var restoring by mutableStateOf(true)
        compose.setContent { DccTheme(true){
            TodayScreen(WorkspaceState(restoring=restoring,restorePending=true,snapshots=mapOf("calendar" to "{}")),
                {_,_->},null,{},{},false,today=today)
        }}
        compose.onNodeWithText("You’re offline").assertDoesNotExist()
        compose.runOnIdle { restoring=false }
        compose.onNodeWithText("You’re offline").assertIsDisplayed()
        compose.onNodeWithText("Not saved on this phone.").assertIsDisplayed()
        compose.onNodeWithText("Month").assertDoesNotExist()
        compose.runOnIdle { today=today.plusDays(1) }
        compose.onNodeWithText("Friday").assertIsDisplayed()
        compose.onNodeWithText("3").performClick()
        compose.runOnIdle { today=today.plusDays(1) }
        compose.onNodeWithText("Thursday").assertIsDisplayed()
        compose.onNodeWithText("Today").performClick()
        compose.onNodeWithText("Saturday").assertIsDisplayed()
    }

    @Test fun commentKeyAndTextSurviveSwitchUntilConfirmed(){
        val drafts=listOf(CommentDraft(),CommentDraft())
        var index by mutableIntStateOf(0)
        val ids=mutableListOf<String>()
        compose.setContent { DccTheme(true){ key(index){
            TicketComment(true,drafts[index]){_,id->ids.add(id);ids.size==2}
        }}}
        compose.onNodeWithContentDescription("Add a comment").performTextInput("Synthetic draft")
        compose.onNodeWithContentDescription("Post comment to Jira").performClick()
        compose.runOnIdle { index=1 }
        compose.onNodeWithText("Synthetic draft").assertDoesNotExist()
        compose.runOnIdle { index=0 }
        compose.onNodeWithText("Synthetic draft").assertExists()
        compose.onNodeWithContentDescription("Post comment to Jira").performClick()
        compose.runOnIdle { assertEquals(2,ids.size);assertEquals(ids.first(),ids.last());assertTrue(drafts[0].text.isEmpty()) }
    }

    @Test fun timerSettingsKeepEditsAcrossPhase(){
        var timer by mutableStateOf(TimerState(running=true,remaining=1))
        var dirty=false
        compose.setContent{DccTheme(true){TimerSetup(timer,{}, {dirty=it}){_,_,_->}}}
        compose.runOnIdle{assertFalse(dirty);timer=nextPhase(timer)}
        compose.runOnIdle{assertFalse(dirty)}
        compose.onNodeWithContentDescription("Mini timer name").performTextInput("Study")
        compose.runOnIdle{timer=nextPhase(timer)}
        compose.onNodeWithText("Study").assertExists()
        compose.runOnIdle{assertTrue(dirty)}
    }

    @Test fun notificationRoutesAndBack(){
        var launch by mutableStateOf<Launch?>(null)
        val state=WorkspaceState(signedIn=true,online=true,notice="",snapshots=listOf("mail","planner","calendar").associateWith{"{}"})
        compose.setContent {
            CompositionLocalProvider(LocalLaunch provides launch,androidx.compose.ui.platform.LocalInspectionMode provides true){
                DccTheme(true){ Workspace(state,{_,_->},{},{},{_,_->},{_,_->}) }
            }
        }
        fun tap(action:String){compose.runOnIdle{launch=Launch(action)};compose.waitForIdle()}
        fun tab(name:String)=compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag("main-navigation")))
        tab("Inbox").performClick()
        tap(OPEN_JIRA)
        tab("Projects").assertIsSelected()
        compose.runOnIdle{compose.activity.onBackPressedDispatcher.onBackPressed()}
        tab("Today").assertIsSelected()
        tab("Inbox").performClick()
        tap(OPEN_MORNING)
        tab("Today").assertIsSelected()
        compose.onNodeWithTag("tab-header").assertIsDisplayed()
        tab("Focus").performClick()
        compose.runOnIdle{launch=null}
        tab("Focus").assertIsSelected()
        tap(TodayTasksWidget.OPEN_TASKS)
        tab("Today").assertIsSelected()
        compose.onNodeWithText("Tasks").assertIsDisplayed()
    }
}
