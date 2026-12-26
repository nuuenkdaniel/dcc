package online.captnuu.dcc

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

class TicketEditorTest{
 @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
 @Test fun requiredFieldAndRetryKeepsId(){
  val ids=mutableListOf<String>()
  val meta=JSONObject("""{"type":"1","types":[{"id":"1","name":"Task"}],"fields":[{"id":"customfield_1","name":"Component","required":true,"options":[{"name":"Checkout","id":"2"}]}]}""")
  compose.setContent{DccTheme(true){
   NewTicket(listOf(JiraProject("demo","1","TEST")),"demo:1",{},true,{},{},{path,body->
    assertEquals("/create",path)
    assertEquals("2",body.getJSONObject("fields").getString("customfield_1"))
    ids.add(body.getString("requestId"));error("unknown")
   },{_,_->fail("No confirmation")},meta,0.dp,0.dp)
  }}
  compose.onNodeWithContentDescription("Title").performTextInput("Synthetic")
  compose.onNodeWithText("Create ticket").assertIsNotEnabled()
  compose.onNodeWithText("Checkout").performScrollTo().performClick()
  repeat(2){compose.onNodeWithText("Create ticket").performClick();compose.waitForIdle()}
  assertEquals(2,ids.size);assertEquals(ids.first(),ids.last())
  compose.onNodeWithText("Synthetic").assertExists()
 }
 @Test fun commentRequiresConfirmation(){
  var calls=0
  compose.setContent{DccTheme(true){TicketComment(true){_,_->++calls==2}}}
  compose.onNodeWithContentDescription("Add a comment").performTextInput("Synthetic")
  compose.onNodeWithContentDescription("Post comment to Jira").performClick()
  compose.onNodeWithText("Synthetic").assertExists()
  compose.onNodeWithContentDescription("Post comment to Jira").performClick()
  compose.onNodeWithText("Synthetic").assertDoesNotExist()
 }
 @Test fun readOnlyAndReason(){
  val row=JSONObject("""{"status":"Queued","key":"AA-1","moves":[{"status":"Closed","id":"2","statusId":"2","fields":[{"id":"resolution","options":[{"id":"8","name":"Fixed"}]}]}]}""")
  var chosen=""
  compose.setContent{DccTheme(true){
   var readOnly by remember{mutableStateOf(true)}
   var field by remember{mutableStateOf<JSONObject?>(null)}
   if(field==null)StatusSheet(row,{},true,readOnly,{readOnly=false},{field=it.rows("fields").first()})
   else ReasonSheet(row,field!!,{},{chosen=it})
  }}
  compose.onNodeWithText("Closed").assertIsNotEnabled()
  compose.onNodeWithText("Allow changes").performClick()
  compose.onNodeWithText("Closed").performClick()
  compose.onNodeWithText("Fixed").performClick()
  assertEquals("8",chosen)
 }
}
