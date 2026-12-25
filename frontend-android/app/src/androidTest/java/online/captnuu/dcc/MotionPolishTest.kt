package online.captnuu.dcc

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MotionPolishTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun saveConfirmationExpiresAndNeverReplacesAnError() {
        var notice by mutableStateOf("Saving…")
        var tab by mutableStateOf(Destination.Today)
        compose.setContent { DccTheme(true) { SaveFeedback(notice, tab) } }
        compose.onNodeWithText("Saving…").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        fun transition(value: String) {
            compose.runOnUiThread { notice = value }
            compose.mainClock.advanceTimeBy(Motion.Standard * 2L)
        }
        transition("Failed")
        compose.onNodeWithText("Saved").assertDoesNotExist()
        transition("Saved")
        compose.onNodeWithText("Saved").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(Motion.SavedFeedback + Motion.Standard)
        compose.onNodeWithText("Saved").assertDoesNotExist()
        transition("Saving…")
        transition("Saved")
        compose.runOnUiThread { tab = Destination.Inbox }
        compose.mainClock.advanceTimeBy(Motion.Standard * 2L)
        compose.onNodeWithText("Saved").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
    }

    @Test fun updateNoticeCanOpenOrDismissWithoutOpeningAnotherApp() {
        var visible by mutableStateOf(true)
        var opened = 0
        compose.setContent {
            DccTheme(true) { UpdateNotice("v0.3.8", visible, { visible = false }, { opened++ }) }
        }
        compose.onNodeWithText("DCC v0.3.8 available").performClick()
        compose.onNodeWithContentDescription("Dismiss this update").performClick()
        compose.onNodeWithText("DCC v0.3.8 available").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun interruptedRemovalKeepsOneRowAndAcceptsNewOrder() {
        var rows by mutableStateOf(listOf("First", "Second"))
        compose.setContent { MovingRows(rows, { it }) { name, _ -> Text(name) } }
        compose.mainClock.autoAdvance = false
        fun change(items: List<String>, time: Long) {
            compose.runOnUiThread { rows = items }
            compose.mainClock.advanceTimeBy(time)
        }
        change(listOf("Second"), 80)
        change(listOf("Second", "First"), Motion.Standard * 3L)
        compose.onAllNodesWithText("First").assertCountEquals(1)
        val first = compose.onNodeWithText("First").getUnclippedBoundsInRoot()
        val second = compose.onNodeWithText("Second").getUnclippedBoundsInRoot()
        check(first.top >= second.bottom)
        change(listOf("First"), Motion.Standard * 3L)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Second").assertDoesNotExist()
    }

    @Test fun outsideTapClosesFocusSetupWithoutSavingOrResetting() {
        var visible by mutableStateOf(true)
        var dirty by mutableStateOf(false)
        var saves = 0
        compose.setContent {
            DccTheme(true) {
                if (visible) EditorOverlay(true, dirty, { visible = false }) { close ->
                    TimerSetup(TimerState(), close, { dirty = it }) { _, _, _ -> saves++ }
                }
            }
        }
        fun tapOutside() {
            compose.onNodeWithTag("sheet-scrim").performTouchInput {
                click(androidx.compose.ui.geometry.Offset(centerX, height * .15f))
            }
        }
        compose.onNodeWithText("Set up your session").performTouchInput { click() }
        compose.onNodeWithText("Set up your session").assertIsDisplayed()
        tapOutside()
        compose.onNodeWithText("Set up your session").assertDoesNotExist()
        compose.runOnIdle { visible = true }
        compose.onAllNodesWithText("+")[0].performClick()
        tapOutside()
        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.onNodeWithText("Keep editing").performClick()
        compose.onNodeWithText("26 min").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, saves) }
    }

    @Test fun firstDecisionWinsDuringExit() {
        var result = ""
        var visible by mutableStateOf(true)
        compose.setContent {
            DccTheme(true) {
                if (visible) DecisionSheet("Remove step?", "This removes the step.", "Keep", "Remove",
                    dismiss = { result += "cancel"; visible = false }, destructive = true) {
                    result += "remove"
                    visible = false
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.mainClock.advanceTimeBy(Motion.Exit * 3L)
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals("cancel", result) }
    }
}
