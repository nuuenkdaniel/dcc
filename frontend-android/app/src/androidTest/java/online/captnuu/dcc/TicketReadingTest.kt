package online.captnuu.dcc

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import java.time.LocalDate

class TicketReadingTest{
 @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
 @Test fun offlineReadingAndFilters(){
  val data=JSONObject("""{"accounts":[{"site":"demo","synced":"2026-12-26T11:58:00Z","projects":[{"id":"1"},{"id":"2"}]}],"tickets":[
   {"site":"demo","key":"AA-1","title":"Synthetic one","category":"new","status":"Queued","project":{"id":"1","key":"AA"}},
   {"site":"demo","key":"BB-2","title":"Synthetic two","category":"done","finished":"2026-12-24","status":"Closed","project":{"id":"2","key":"BB"}}]}""")
  val tickets=data.rows("tickets")
  assertEquals("Finished Dec 24",tickets.last().dueLabel(LocalDate.parse("2026-12-26")))
  compose.setContent{DccTheme(true){
   var filter by remember{mutableStateOf("")}
   TicketList(data,false,filter,{filter=it},{},{},{},{error("offline")},{error("offline")},false,{error("offline")},{})
  }}
  compose.onNodeWithText("Offline",substring=true).assertExists()
  compose.onNodeWithContentDescription("New ticket").assertIsNotEnabled()
  compose.onNodeWithText("AA").performClick()
  compose.onNodeWithText("Synthetic one").assertExists()
  compose.onNodeWithText("Synthetic two").assertDoesNotExist()
  compose.onNodeWithText("Queued").assertIsNotEnabled()
 }
}
