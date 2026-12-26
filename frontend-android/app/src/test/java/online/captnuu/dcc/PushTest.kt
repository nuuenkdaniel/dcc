package online.captnuu.dcc
import org.junit.Assert.*
import org.junit.Test

class PushTest {
 @Test fun alertsAreBoundToDeviceAndPreferences(){
  val data=mapOf("event" to java.util.UUID.randomUUID().toString(),"device" to "this","category" to "jira")
  assertTrue(pushAllowed(data,"this",true,false))
  assertFalse(pushAllowed(data,"old",true,false))
  assertFalse(pushAllowed(data,null,true,false))
  assertFalse(pushAllowed(data,"this",false,false))
  assertFalse(pushAllowed(data,"this",true,true))
  assertFalse(pushAllowed(data-"event","this",true,false))
  assertFalse(pushAllowed(data+("category" to "unknown"),"this",true,false))
  assertTrue(pushAllowed(data+("category" to "test"),"this",true,true))
 }
 @Test fun quietHoursCrossMidnight(){
  assertTrue(quietNow(1320,1320,420))
  assertTrue(quietNow(419,1320,420))
  assertFalse(quietNow(420,1320,420))
  assertFalse(quietNow(700,1320,420))
  assertTrue(quietNow(700,600,800))
 }
}
