package dev.benyamin.lethe.ui.sync

import dev.benyamin.lethe.data.sync.SyncOutcome
import dev.benyamin.lethe.data.sync.SyncProgress

/** The honest state behind the header and status-card chip. */
internal enum class SyncStatusKind { NotConnected, Reconnect, Syncing, Synced, Online, Offline }

internal fun syncStatusKind(
    configured: Boolean,
    authRevoked: Boolean,
    online: Boolean,
    progress: SyncProgress,
    pendingChanges: Int,
    downloading: Boolean = false,
): SyncStatusKind = when {
    authRevoked -> SyncStatusKind.Reconnect
    !configured -> SyncStatusKind.NotConnected
    progress.running || downloading -> SyncStatusKind.Syncing
    progress.outcome == SyncOutcome.Success && pendingChanges == 0 -> SyncStatusKind.Synced
    online -> SyncStatusKind.Online
    else -> SyncStatusKind.Offline
}
