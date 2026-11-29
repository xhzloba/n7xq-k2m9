package com.example.movie.data.remote.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class TorrentsResponseDto(
    val channels: List<TorrentChannelDto> = emptyList(),
)

@Serializable
internal data class TorrentChannelDto(
    val title: String = "",
    val magnet: String = "",
    val quality: JsonElement? = null,
    val sizeName: String = "",
    val voice: String = "",
    val trackerName: String = "",
    val sid: JsonElement? = null,
    val pir: JsonElement? = null,
    val bitrate: String = "",
)
