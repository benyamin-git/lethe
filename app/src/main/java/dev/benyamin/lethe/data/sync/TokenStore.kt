package dev.benyamin.lethe.data.sync

interface TokenStore {
    suspend fun get(): String?
    suspend fun put(token: String)
    suspend fun clear()
}
