package online.captnuu.dcc

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CalendarGestureTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun swipesAndArrowsShareSelectionWithoutTriggeringDayTaps(){
        var day by mutableStateOf(LocalDate.parse("2027-01-31"))
        var month by mutableStateOf(false)
        compose.setContent { DccTheme(true) {
            TodayPage(day,month,emptyMap(),{emptyList()},rememberLazyListState(),{},{day=it},{month=it},null,{},{}){}
        } }
        val grid=compose.onNodeWithTag("calendar-swipe")
        fun checkDay(expected:String)=compose.runOnIdle {assertEquals(expected,day.toString())}
        grid.performTouchInput{swipeLeft()}
        checkDay("2027-02-07")
        grid.performTouchInput{swipeRight()}
        checkDay("2027-01-31")
        compose.onNodeWithText("Month").performClick()
        grid.performTouchInput{swipeLeft()}
        checkDay("2027-02-28")
        compose.onNodeWithContentDescription("Next month").performClick()
        checkDay("2027-03-31")
        grid.performTouchInput{swipeRight()}
        checkDay("2027-02-28")
        compose.onNodeWithContentDescription("February 15").performClick()
        grid.performTouchInput{swipeLeft()}
        checkDay("2027-03-15")
        grid.performTouchInput{swipeUp()}
        checkDay("2027-03-15")
    }
}
