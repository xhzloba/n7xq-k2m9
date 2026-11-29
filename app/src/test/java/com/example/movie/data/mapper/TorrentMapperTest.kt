package com.example.movie.data.mapper

import com.example.movie.data.remote.dto.TorrentChannelDto
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class TorrentMapperTest {
    @Test
    fun keepsMagnetsAndSortsBySeeds() {
        val offers = listOf(
            TorrentChannelDto(
                title = "  Медленный  ",
                magnet = "magnet:?xt=urn:btih:aaa",
                quality = JsonPrimitive("720"),
                sizeName = "1 GB",
                voice = "Дубляж",
                trackerName = "rutor",
                sid = JsonPrimitive(2),
                pir = JsonPrimitive("1"),
                bitrate = "SDR",
            ),
            TorrentChannelDto(
                title = "Быстрый",
                magnet = "magnet:?xt=urn:btih:bbb",
                quality = JsonPrimitive(1080),
                sizeName = "4 GB",
                trackerName = "rutracker",
                sid = JsonPrimitive(40),
                pir = JsonPrimitive(3),
            ),
            TorrentChannelDto(
                title = "Не магнит",
                magnet = "https://example.com/file.torrent",
            ),
        ).toTorrentOffers()

        assertEquals(listOf("Быстрый", "Медленный"), offers.map { it.title })
        assertEquals(1080, offers[0].quality)
        assertEquals(40, offers[0].seeds)
        assertEquals(3, offers[0].peers)
        assertEquals(720, offers[1].quality)
        assertEquals(2, offers[1].seeds)
        assertEquals("Дубляж", offers[1].voice)
    }
}
