package dev.benyamin.lethe.data.sync

sealed interface SyncError {
    data object Offline : SyncError
    data object TokenRevoked : SyncError
    data class Http(val code: Int) : SyncError
    data class Network(val message: String) : SyncError
    data class InvalidResponse(val message: String) : SyncError
}

class SyncException(val error: SyncError) : Exception(error.toString())
