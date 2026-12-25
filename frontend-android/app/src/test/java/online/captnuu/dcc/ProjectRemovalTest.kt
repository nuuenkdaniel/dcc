package online.captnuu.dcc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProjectRemovalTest {
 @Test fun includesCompletedAndOpenButExcludesOtherProjectsAndStudy(){
  val project=JSONObject("""{"version":3,"data":{"id":"p","title":"Example"}}""")
  val planner=JSONObject("""{"actions":[
   {"version":1,"data":{"id":"one","projectId":"p"}},
   {"version":2,"data":{"id":"two","projectId":"p","completed":true}},
   {"version":1,"data":{"id":"three","projectId":"other"}},
   {"version":1,"data":{"id":"four","projectId":"p","preparationId":"study"}}
  ]}""")
  val owner=HermesOwnerFence("owner",1)
  val plan=projectRemoval(planner,project,owner)!!
  assertEquals(mapOf("one" to 1,"two" to 2),plan.tasks)
  assertEquals(1,plan.completed)
  assertEquals(2,plan.body().getJSONArray("tasks").length())
  val first=planner.getJSONArray("actions").getJSONObject(0)
  first.put("version",2)
  assertNotEquals(plan,projectRemoval(planner,project,owner))
  first.put("pending",true)
  assertNull(projectRemoval(planner,project,owner))
  assertNull(projectRemoval(JSONObject(),project,owner))
 }
}
