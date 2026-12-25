package online.captnuu.dcc

import org.junit.Assert.*
import org.junit.Test

class RefreshConnectionTest {
    @Test fun failedRefreshStaysOutOfThePageAndClearsAfterRecovery() {
        val original = WorkspaceState(signedIn = true, online = true, notice = "",
            snapshots = mapOf("task" to "cached"))
        val retry = original.refreshConnection(true)
        assertEquals("", retry.notice)
        assertEquals(original.snapshots, retry.snapshots)
        assertEquals("Reconnecting…", retry.connectionLabel())
        assertEquals(original, retry.refreshConnection(false))
        assertEquals("Connected", original.connectionLabel())
    }

    @Test fun retryDoesNotOverwriteWriteWarningsOrRequestSignIn() {
        val state = WorkspaceState(signedIn = true, notice = "Couldn’t sync this task.", failedWrite = "draft")
        assertEquals(state, state.refreshConnection(true).refreshConnection(false))
        assertFalse(WorkspaceState().refreshConnection(true).reconnecting)
        assertTrue(WorkspaceState(restorePending = true).refreshConnection(true).reconnecting)
    }
}
