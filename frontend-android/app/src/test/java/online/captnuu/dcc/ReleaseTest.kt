package online.captnuu.dcc
import org.junit.Test
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
class ReleaseTest {
 @Test fun stableVersions(){assertTrue(newerRelease("v1.10.0","1.9.9"));assertFalse(newerRelease("v1.0.0","1.0.0"));assertFalse(newerRelease("v1.0.0-beta","0.1.0"));assertFalse(newerRelease("bad","0.1.0"));assertFalse(newerRelease("v0.0.9","0.1.0"))}

 private fun stable() = JSONObject("""{"tag_name":"v0.3.8","html_url":"https://github.com/nuuenkdaniel/dcc/releases/tag/v0.3.8","assets":[{"name":"dcc-0.3.8.apk","state":"uploaded","browser_download_url":"https://github.com/nuuenkdaniel/dcc/releases/download/v0.3.8/dcc-0.3.8.apk","size":3,"digest":"sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"}]}""")
 @Test fun onlyPublishedNewAndroidBuildsQualify() {
  assertEquals("v0.3.8", updateAsset(stable(), "0.3.7")?.tag)
  for (flag in listOf("draft","prerelease")) assertNull(updateAsset(stable().put(flag,true),"0.3.7"))
  assertNull(updateAsset(stable().put("html_url","https://example.com/"),"0.3.7"))
  assertNull(updateAsset(stable(),"0.3.8"))
  for ((key,value) in listOf("name" to "source.zip","size" to 0,"state" to "starter")) {
   val release = stable()
   release.getJSONArray("assets").getJSONObject(0).put(key,value)
   assertNull(updateAsset(release,"0.3.7"))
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

 @Test fun acceptOnlyTheAdvertisedUpgradeFromTheInstalledSigner() {
  val current = ApkIdentity("online.captnuu.dcc", "0.3.7", 20, setOf("signer"))
  val next = current.copy(version = "0.3.8", code = 21)
  assertTrue(isExpectedUpgrade(current, next, "v0.3.8"))
  for (invalid in listOf(next.copy(packageName = "other"), next.copy(version = "0.3.9"),
   next.copy(code = 20), next.copy(code = 19), next.copy(signers = emptySet()),
   next.copy(signers = setOf("other")), next.copy(signers = setOf("signer","other")))) {
   assertFalse(isExpectedUpgrade(current, invalid, "v0.3.8"))
  }
  assertFalse(isExpectedUpgrade(current, next.copy(version = "0.3.6"), "v0.3.6"))
 }
 @Test fun malformedMetadataCannotOfferAnInstaller() {
  for ((key,value) in listOf("browser_download_url" to "https://example.org/other.apk",
   "digest" to "sha256:bad", "size" to 200000000, "name" to "other.apk")) {
   val release = stable()
   release.getJSONArray("assets").getJSONObject(0).put(key, value)
   assertNull(updateAsset(release, "0.3.7"))
  }
 }
 @Test fun rejectTruncatedOversizedAndTamperedApks() {
  val asset = requireNotNull(updateAsset(stable(), "0.3.7"))
  for (text in listOf("ab","abcd","abd")) {
   assertThrows(IllegalArgumentException::class.java) {
    verifyStream(text.byteInputStream(), asset) { _,_ -> }
   }
  }
  verifyStream("abc".byteInputStream(), asset) { _,_ -> }
 }
 @Test fun partialDownloadsAreRemovedAndOnlyVerifiedFilesAreReused() {
  val asset = requireNotNull(updateAsset(stable(), "0.3.7"))
  val dir = java.nio.file.Files.createTempDirectory("dcc-update").toFile()
  var calls = 0
  val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
   calls++
   okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
    .code(200).message("OK").body((if(calls==1)"bad" else "abc").toResponseBody()).build()
  }.build()
  try {
   assertThrows(IllegalArgumentException::class.java) { downloadUpdate(client, asset, dir) {} }
   assertTrue(dir.listFiles()!!.isEmpty())
   val file = downloadUpdate(client, asset, dir) {}
   assertEquals("abc", file.readText())
   assertEquals(file, downloadUpdate(client, asset, dir) {})
   assertEquals(2, calls)
   file.writeText("bad")
   assertEquals("abc", downloadUpdate(client, asset, dir) {}.readText())
   assertEquals(3, calls)
  } finally { dir.deleteRecursively() }
 }
}
