package online.captnuu.dcc
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
class NavigationTest {
 @get:Rule val compose=createComposeRule()
 private fun launch(compact:Boolean=false){compose.setContent{Box(if(compact) Modifier.heightIn(max=400.dp) else Modifier){CompositionLocalProvider(LocalInspectionMode provides true){DccTheme{Workspace(WorkspaceState(signedIn=true,online=true,notice="",snapshots=mapOf("planner" to "{\"projects\":[],\"actions\":[]}","calendar" to "{\"events\":[],\"calendars\":[]}","mail" to "{\"messages\":[]}")),{_,_->},{},{},{_,_->},{_,_->})}}}}}
 @Test fun calendarAndTasksShareTheDay(){launch();compose.onNodeWithText("Schedule").assertIsDisplayed();compose.onNodeWithText("Tasks").performScrollTo().assertIsDisplayed();compose.onNodeWithText("Schedule").assertExists();compose.onNodeWithText("Add a task").performScrollTo().assertIsDisplayed()}
 @Test fun inboxFiltersToggle(){launch();compose.onNodeWithText("Inbox").performClick();compose.onNodeWithTag("mail-account-personal").assertDoesNotExist();compose.onNodeWithContentDescription("Filters").performScrollTo().performClick();compose.onNodeWithTag("mail-account-personal").performScrollTo().performClick();compose.onNodeWithTag("mail-account-personal").assertIsSelected();compose.onNodeWithText("Important only").performScrollTo().performClick();compose.onNodeWithText("Important only").assertIsOn();compose.onNodeWithText("Today’s brief",substring=true).performScrollTo().assertIsDisplayed()}
 @Test fun settingsContentCanScrollToStorageDisclosure(){launch();compose.onNodeWithContentDescription("Settings").performClick();compose.onNodeWithText("The session, confirmed workspace cache",substring=true).performScrollTo().assertIsDisplayed()}
 @Test fun titleAndSettingsScrollAwayWithContent(){
  launch(compact=true)
  compose.onNodeWithTag("tab-header").assertIsDisplayed()
  compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
  compose.onNodeWithTag("today-list").performScrollToIndex(4)
  compose.onNodeWithTag("tab-header").assertIsNotDisplayed()
  compose.onNodeWithContentDescription("Settings").assertIsNotDisplayed()
  compose.onNodeWithTag("main-navigation").assertIsDisplayed()
 }
}
