package dev.benyamin.lethe.data.sync

import kotlinx.serialization.Serializable

@Serializable
data class ServerConfig(
    val id: String,
    val name: String,
    val urls: List<String>,
    val deviceName: String,
)
