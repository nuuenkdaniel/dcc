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
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import java.time.LocalDate
import androidx.test.platform.app.InstrumentationRegistry

class TicketProjectTest {
 @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
 private val today=LocalDate.parse("2026-12-26")
 private val data=JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open("tickets.json").bufferedReader().use{it.readText()})
 private val entry=JSONObject("""{"data":{"id":"p","title":"Store app","category":"work","importance":2,"remainingMinutes":30}}""")
 private fun planner(extra:Boolean):JSONObject {
  val rows=JSONArray()
  for(t in data.rows("tickets").reversed().filter{it.str("site")=="issretail"}){
   rows.put(JSONObject().put("data",JSONObject().put("id",t.ticketId).put("projectId","p")
    .put("source","jira").put("jiraSite",t.str("site")).put("jiraKey",t.str("key"))
    .put("title",t.str("title")).put("jiraStatus",t.str("status")).put("completed",t.group=="done")))
  }
  rows.put(JSONObject("""{"data":{"id":"manual","projectId":"p","title":"Write the release notes","source":"manual-project","date":"2026-12-26","minutes":30}}"""))
  if(extra){
   rows.put(JSONObject("""{"data":{"id":"missing","projectId":"p","source":"jira","title":"Missing ticket with a very long title that should wrap onto several lines","jiraSite":"issretail","jiraKey":"ISS-111","jiraStatus":"Queued"}}"""))
   data.rows("tickets").first{it.str("key")=="ISS-226"}.remove("due")
  }
  return JSONObject().put("actions",rows)
 }

 @Test fun mixedRows(){
  var enabled by mutableStateOf(false)
  val tasks=planner(true)
  var choices by mutableStateOf(false)
  var route=""
  compose.setContent {
   DccTheme(true){
    ProjectDetail(entry,tasks,enabled,{},{},{},{_,_->error("Unexpected change")},today,0.dp,jira=data,openTicket={id,status->route=id;choices=status})
    if(choices)StatusSheet(data.rows("tickets").first{it.ticketId==route},{},true,false,{},{error("Unexpected write")})
   }
  }
  fun row(s:String)=compose.onNodeWithText(s,substring=true)
  row("ISS-111 · Queued").performScrollTo().assertIsDisplayed()
  row("ISS-226 · To do").assertExists()
  row("No due date").assertDoesNotExist()
  row("ISS-209 · Finished Dec 24").performScrollTo().assertIsDisplayed()
  row("Write the release notes").assertExists()
  fun top(s:String)=row(s).fetchSemanticsNode().positionInRoot.y
  assertTrue(top("ISS-214 ·")<top("ISS-221 ·") && top("ISS-221 ·")<top("ISS-226 ·"))
  val circle=compose.onNodeWithContentDescription("Change status of ISS-214")
  circle.performScrollTo().assertIsNotEnabled()
  compose.runOnIdle { enabled=true }
  row("ISS-214 · In progress · Due Dec 28").performClick()
  compose.runOnIdle { assertEquals("issretail:ISS-214",route);assertFalse(choices) }
  circle.performClick()
  compose.onNodeWithText("Change status").assertExists()
 }

 @Test fun captures(){
  var project by mutableStateOf(false)
  var dark by mutableStateOf(true)
  var scale by mutableFloatStateOf(1f)
  val tasks=planner(false)
  compose.activityRule.scenario.onActivity{it.enableEdgeToEdge()}
  compose.setContent{
   CompositionLocalProvider(LocalDensity provides Density(3f,scale)){
    DccTheme(dark){key(project,dark,scale){
     Box(Modifier.requiredSize(390.dp,if(project)844.dp else 1500.dp).background(LocalDccColors.current.bg).testTag("capture")){
      if(project)ProjectDetail(entry,tasks,true,{},{},{},{_,_->error("Unexpected change")},today,0.dp,jira=data)
      else Column{
       Box(Modifier.weight(1f).padding(horizontal=20.dp)){
        TicketList(data,true,"",{},{},{},{},{},{},false,{},{},java.time.Instant.parse("2026-12-26T12:00:00Z"),today,0.dp)
       }
       TabBar(Destination.Projects,{},inset=0.dp){
        Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
         HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
        }
       }
      }
     }
    }}
   }
  }
  for(p in listOf(false,true))for(night in listOf(true,false)){
   compose.runOnIdle{project=p;dark=night}
   val name=(if(p)"JiraProject" else "Phone")+(if(night)"" else "Light")
   File(compose.activity.filesDir,"$name.png").outputStream().use{
    compose.onNodeWithTag("capture").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)
   }
  }
  compose.runOnIdle{scale=2f}
  compose.onNodeWithText("ISS-209",substring=true).performScrollTo().assertIsDisplayed()
  compose.runOnIdle{project=false}
  compose.onNodeWithTag("ticket-list").performScrollToNode(hasText("Hide"))
  compose.onNodeWithText("Hide").assertIsDisplayed()
  compose.onNodeWithText("in the last 14 days").assertIsDisplayed()
 }
}
