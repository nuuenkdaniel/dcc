package online.captnuu.dcc

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HermesChatStatusTest {
 private fun target(state:String,verification:String,kind:String="task")=JSONObject()
  .put("kind",kind).put("state",state).put("verification",verification).put("action","updated")
 private fun receipt(vararg targets:JSONObject)=JSONObject().put("targets",JSONArray(targets.toList()))

 @Test fun checkingIsReservedForAnActiveLookup(){
  val calendar=target("saved","snapshot_pending","calendar-mutation")
  val check=HermesReceiptCheck.UNCONFIRMED
  assertEquals("Saved",calendar.chatTargetStatus())
  assertTrue(chatCheckMessage(check,receipt(calendar)).contains("were saved"))
  assertEquals("Not confirmed",target("uncertain","snapshot_pending","calendar-mutation").chatTargetStatus())
  assertEquals("Not confirmed",target("saved","snapshot_pending").chatTargetStatus())
  assertEquals(HermesReceiptCheck.CHECKING.message,chatCheckMessage(HermesReceiptCheck.CHECKING,receipt(calendar)))
  val unknown=target("uncertain","unavailable")
  assertEquals(check.message,chatCheckMessage(check,receipt(calendar,unknown)))
 }

 @Test fun verifiedChangesAreDistinctFromUnknownConflictsAndReads(){
  val saved=target("applied","verified")
  val unresolved=target("applied","unavailable")
  val check=HermesReceiptCheck.PARTIAL
  assertEquals("The changes shown were saved.",chatCheckMessage(check,receipt(saved,saved)))
  assertEquals(check.message,chatCheckMessage(check,receipt(saved,unresolved)))
  assertEquals("Not confirmed",unresolved.chatTargetStatus())
  assertEquals("Not saved",target("conflict","unavailable").chatTargetStatus())
  assertEquals("",target("ok","verified").put("action","read").chatTargetStatus())
  assertEquals("Deleted",saved.put("action","deleted").chatTargetStatus())
 }
}
