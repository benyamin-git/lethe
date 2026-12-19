package dev.benyamin.lethe.ui.sync

import dev.benyamin.lethe.data.sync.SyncOutcome
import dev.benyamin.lethe.data.sync.SyncPhase
import dev.benyamin.lethe.data.sync.SyncProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncStatusKindTest {

    @Test
    fun successfulRunWithoutPendingChangesIsSynced() {
        val kind = syncStatusKind(
            configured = true,
            authRevoked = false,
            online = true,
            progress = SyncProgress(outcome = SyncOutcome.Success),
            pendingChanges = 0,
        )

        assertEquals(SyncStatusKind.Synced, kind)
    }

    @Test
    fun reachableServerWithPendingChangesIsOnlyOnline() {
        val kind = syncStatusKind(
            configured = true,
            authRevoked = false,
            online = true,
            progress = SyncProgress(outcome = SyncOutcome.Success),
            pendingChanges = 4,
        )

        assertEquals(SyncStatusKind.Online, kind)
    }

    @Test
    fun aRunningPassAlwaysShowsSyncing() {
        val kind = syncStatusKind(
            configured = true,
            authRevoked = false,
            online = false,
            progress = SyncProgress(running = true, phase = SyncPhase.Uploading),
            pendingChanges = 4,
        )

        assertEquals(SyncStatusKind.Syncing, kind)
    }

    @Test
    fun aLiveMirrorDownloadShowsSyncing() {
        val kind = syncStatusKind(
            configured = true,
            authRevoked = false,
            online = true,
            progress = SyncProgress(outcome = SyncOutcome.Success),
            pendingChanges = 0,
            downloading = true,
        )

        assertEquals(SyncStatusKind.Syncing, kind)
    }

    @Test
    fun reachableWithoutASuccessfulRunIsNotSynced() {
        val kind = syncStatusKind(
            configured = true,
            authRevoked = false,
            online = true,
            progress = SyncProgress(outcome = SyncOutcome.None),
            pendingChanges = 0,
        )

        assertEquals(SyncStatusKind.Online, kind)
    }
}
