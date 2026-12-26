package online.captnuu.dcc

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class EaseTest {
    private fun source(name:String) = File("src/main/java/online/captnuu/dcc/$name.kt").readText()
    @Test fun refreshIndependent() = assertFalse(source("WorkspaceModel").contains("refresh() = operation"))
    @Test fun readerHasIndependentLifetime() = assertFalse(source("Inbox").contains("else LaunchedEffect(id){close()}"))
    @Test fun respondsToDateChanges() = assertTrue(File("src/main/java").walk().any{it.extension=="kt" && "Intent.ACTION_DATE_CHANGED" in it.readText()})
    @Test fun setupDoesNotPause() = assertFalse("if(timer.running)model?.toggle();setup" in source("DccApp"))
    @Test fun commentsOutlivePage() = assertTrue("commentDraft" in source("WorkspaceModel"))
    @Test fun reuseActivity() = assertTrue("singleTop" in File("src/main/AndroidManifest.xml").readText() && "onNewIntent" in source("MainActivity"))
    @Test fun offlineRestore() = assertTrue("restorePending" in source("TodayScreen"))
}
