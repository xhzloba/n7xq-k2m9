package com.example.movie.data.mapper

import com.example.movie.data.remote.dto.TorrentChannelDto
import com.example.movie.domain.model.TorrentOffer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal fun List<TorrentChannelDto>.toTorrentOffers(): List<TorrentOffer> =
    mapIndexedNotNull { index, channel -> channel.toOffer(index) }
        .sortedWith(compareByDescending<TorrentOffer> { it.seeds }.thenByDescending { it.quality ?: 0 })

private fun TorrentChannelDto.toOffer(index: Int): TorrentOffer? {
    val link = magnet.trim()
    if (!link.startsWith("magnet:")) return null
    val quality = quality.looseInt()?.takeIf { it > 0 }
    val tracker = trackerName.trim().ifBlank { "tracker" }
    return TorrentOffer(
        id = "$index-$tracker-${quality ?: 0}-${sid.looseInt() ?: 0}",
        title = title.trim().ifBlank { "Без названия" },
        quality = quality,
        sizeName = sizeName.trim().ifBlank { "—" },
        voice = voice.trim(),
        trackerName = tracker,
        seeds = (sid.looseInt() ?: 0).coerceAtLeast(0),
        peers = (pir.looseInt() ?: 0).coerceAtLeast(0),
        bitrate = bitrate.trim(),
        magnet = link,
    )
}

private fun JsonElement?.looseInt(): Int? = when (this) {
    null, is JsonNull -> null
    is JsonPrimitive -> intOrNull ?: contentOrNull?.trim()?.toDoubleOrNull()?.toInt()
    else -> null
}
