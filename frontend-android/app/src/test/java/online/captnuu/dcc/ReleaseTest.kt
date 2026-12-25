package online.captnuu.dcc
import org.junit.Test
import org.json.JSONObject
import org.junit.Assert.*
class ReleaseTest {
 @Test fun stableVersions(){assertTrue(newerRelease("v1.10.0","1.9.9"));assertFalse(newerRelease("v1.0.0","1.0.0"));assertFalse(newerRelease("v1.0.0-beta","0.1.0"));assertFalse(newerRelease("bad","0.1.0"));assertFalse(newerRelease("v0.0.9","0.1.0"))}

 private fun stable() = JSONObject("""{"tag_name":"v0.3.8","html_url":"https://github.com/nuuenkdaniel/dcc/releases/tag/v0.3.8","assets":[{"name":"dcc-0.3.8.apk","state":"uploaded","size":4200}]}""")
 @Test fun onlyPublishedNewAndroidBuildsQualify() {
  assertEquals("v0.3.8", androidUpdate(stable(), "0.3.7"))
  for (flag in listOf("draft","prerelease")) assertNull(androidUpdate(stable().put(flag,true),"0.3.7"))
  assertNull(androidUpdate(stable().put("html_url","https://example.com/"),"0.3.7"))
  assertNull(androidUpdate(stable(),"0.3.8"))
  for ((key,value) in listOf("name" to "source.zip","size" to 0,"state" to "starter")) {
   val release = stable()
   release.getJSONArray("assets").getJSONObject(0).put(key,value)
   assertNull(androidUpdate(release,"0.3.7"))
  }
 }
 @Test fun dismissAppliesOnlyToOneReleaseAndOldCacheCannotPromptAfterInstall() {
  assertFalse(showUpdate("v0.3.8","0.3.7","v0.3.8"))
  assertTrue(showUpdate("v0.3.9","0.3.7","v0.3.8"))
  assertFalse(showUpdate("v0.3.8","0.3.8",""))
 }
 @Test fun foregroundChecksRespectCooldownAndRecoverAfterFailureOrClockChange() {
  val last = 50L
  assertTrue(updateDue(last,0,false))
  assertFalse(updateDue(last+3599999,last,false))
  assertTrue(updateDue(last+3600000,last,false))
  assertFalse(updateDue(last+899999,last,true))
  assertTrue(updateDue(last+900000,last,true))
  assertTrue(updateDue(last-1,last,false))
 }
}
