package com.example.movie.data.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistRewriteTest {
    @Test
    fun keepsNamedDashAudioAndFallsBackToIndex() {
        val xml = """
            <MPD>
              <AdaptationSet mimeType="video/mp4"><Representation height="1080"/></AdaptationSet>
              <AdaptationSet mimeType="audio/mp4"><Label>LostFilm</Label><Representation id="a"/></AdaptationSet>
              <AdaptationSet mimeType="audio/mp4"><Label>HDRezka</Label><Representation id="b"/></AdaptationSet>
            </MPD>
        """.trimIndent()
        val named = narrowDashAudio(xml, 0, "HDRezka")
        assertTrue(named.contains("HDRezka"))
        assertTrue(named.contains("video/mp4"))
        assertFalse(named.contains("LostFilm"))
        val indexed = narrowDashAudio(xml, 1, "нет такой")
        assertTrue(indexed.contains("HDRezka"))
        assertFalse(indexed.contains("LostFilm"))
        val single = """
            <MPD>
              <AdaptationSet mimeType="audio/mp4"><Label>LostFilm</Label><Representation id="a"/></AdaptationSet>
            </MPD>
        """.trimIndent()
        assertEquals(single, narrowDashAudio(single, 1, "HDRezka"))
    }

    @Test
    fun rewritesHlsVariantsAndKey() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1
            720/index.m3u8
            #EXT-X-KEY:METHOD=AES-128,URI="key.key"
        """.trimIndent()
        val out = rewriteHls(text, "https://cdn.example/a/master.m3u8") { "L:$it" }
        assertTrue(out.contains("L:https://cdn.example/a/720/index.m3u8"))
        assertTrue(out.contains("URI=\"L:https://cdn.example/a/key.key\""))
    }

    @Test
    fun keepsOnlyChosenHeightAndAudio() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="LostFilm",DEFAULT=YES,AUTOSELECT=YES,URI="lost.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="HDRezka",DEFAULT=NO,AUTOSELECT=NO,URI="rezka.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2,RESOLUTION=1920x1080,AUDIO="a"
            1080/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1280x720,AUDIO="a"
            720/index.m3u8
        """.trimIndent()
        val out = narrowHls(text, 720, "HDRezka", 0)
        assertTrue(out.contains("720/index.m3u8"))
        assertFalse(out.contains("1080/index.m3u8"))
        assertTrue(out.contains("NAME=\"HDRezka\",DEFAULT=YES,AUTOSELECT=YES"))
        assertTrue(out.contains("NAME=\"LostFilm\",DEFAULT=NO,AUTOSELECT=NO"))
    }

    @Test
    fun keepsOneAudioAndDropsSideTracks() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="LostFilm",DEFAULT=YES,URI="lost.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="HDRezka",DEFAULT=NO,URI="rezka.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="Рус",URI="ru.vtt"
            #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=1,URI="iframe.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1280x720,AUDIO="a"
            720/index.m3u8
        """.trimIndent()
        val out = narrowHls(text, null, "HDRezka", 0, exclusiveAudio = true)
        assertTrue(out.contains("NAME=\"HDRezka\",DEFAULT=YES"))
        assertTrue(out.contains("720/index.m3u8"))
        assertFalse(out.contains("LostFilm"))
        assertFalse(out.contains("SUBTITLES"))
        assertFalse(out.contains("I-FRAME"))
        assertEquals(
            "http://10.0.2.15:9/p/abc/q720-a1.m3u8",
            externalStreamUrl("http://10.0.2.15:9/p/abc.m3u8?q=1", 720, 1),
        )
        assertEquals(
            "http://127.0.0.1:8765/p/abc/q0-a0.mpd",
            externalStreamUrl("http://127.0.0.1:8765/p/abc.mpd", null, 0),
        )
        assertEquals("abc", proxyNameToken("abc/q720-a1.m3u8"))
        assertEquals("abc", proxyNameToken("abc.m3u8"))
    }

    @Test
    fun keepsVariantsWhenHeightIsMissing() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:RESOLUTION=1920x1080
            1080/index.m3u8
            #EXTINF:6,
            seg.ts
        """.trimIndent()
        val master = narrowHls(text, 480, null, 0)
        assertTrue(master.contains("1080/index.m3u8"))
        val media = narrowHls("#EXTM3U\n#EXTINF:6,\nseg.ts", 720, null, 0)
        assertEquals("#EXTM3U\n#EXTINF:6,\nseg.ts", media)
    }

    @Test
    fun dropsEmptyDashSetsWhenHeightIsChosen() {
        val xml = """
            <MPD>
            <AdaptationSet id="4k"><Representation height="2160" id="u"><BaseURL>u.m4s</BaseURL></Representation></AdaptationSet>
            <AdaptationSet id="fhd"><Representation height="1080" id="f"><BaseURL>f.m4s</BaseURL></Representation></AdaptationSet>
            <AdaptationSet id="audio"><Representation id="a"><BaseURL>a.m4s</BaseURL></Representation></AdaptationSet>
            </MPD>
        """.trimIndent()
        val out = narrowDash(xml, 1080)
        assertFalse(out.contains("id=\"4k\""))
        assertFalse(out.contains("2160"))
        assertTrue(out.contains("f.m4s"))
        assertTrue(out.contains("a.m4s"))
    }

    @Test
    fun dropsOtherDashHeights() {
        val xml = """
            <MPD>
            <Representation height="1080" id="a"><BaseURL>a.m4s</BaseURL></Representation>
            <Representation height="720" id="b"><BaseURL>b.m4s</BaseURL></Representation>
            <Representation id="audio"><BaseURL>audio.m4s</BaseURL></Representation>
            </MPD>
        """.trimIndent()
        val out = narrowDash(xml, 720)
        assertFalse(out.contains("height=\"1080\""))
        assertTrue(out.contains("height=\"720\""))
        assertTrue(out.contains("audio.m4s"))
    }

    @Test
    fun rewritesDashTemplatesOntoLocalBase() {
        val xml = """
            <MPD>
            <BaseURL>https://cdn.example/v/</BaseURL>
            <SegmentTemplate media="seg_${'$'}Number${'$'}.m4s" initialization="init.mp4"/>
            </MPD>
        """.trimIndent()
        val (out, base) = rewriteDash(xml, "https://cdn.example/v/index.mpd", "http://phone/b/1/") { "L:$it" }
        assertEquals("https://cdn.example/v/", base)
        assertTrue(out.contains("<BaseURL>http://phone/b/1/</BaseURL>"))
        assertTrue(out.contains("media=\"http://phone/b/1/seg_\$Number\$.m4s\""))
        assertTrue(out.contains("initialization=\"L:https://cdn.example/v/init.mp4\""))
    }

    @Test
    fun parsesAvTransportControl() {
        val xml = """
            <root>
            <device><friendlyName>Living Room</friendlyName></device>
            <service>
            <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
            <controlURL>/av</controlURL>
            </service>
            </root>
        """.trimIndent()
        val device = parseDevice(xml, "http://192.168.1.20:1400/device.xml")
        assertEquals("Living Room", device?.name)
        assertEquals("http://192.168.1.20:1400/av", device?.controlUrl)
    }

    @Test
    fun keepsSegmentQueryWhenRewritingMediaPlaylist() {
        val base = "https://cdn.example/a/BNDSNAJC.mp4/index-v1.m3u8?hx=MASTER_token-1"
        val text = """
            #EXTM3U
            #EXTINF:10.427,
            seg-1-v1.ts?hx=7P9k6TTQDog-OvXxEUQG40EN9R2f-RXZ
        """.trimIndent()
        assertEquals(
            "https://cdn.example/a/BNDSNAJC.mp4/seg-1-v1.ts?hx=7P9k6TTQDog-OvXxEUQG40EN9R2f-RXZ",
            resolveUrl(base, "seg-1-v1.ts?hx=7P9k6TTQDog-OvXxEUQG40EN9R2f-RXZ"),
        )
        val out = rewriteHls(text, base) { "http://127.0.0.1:9/p/$it" }
        assertTrue(out.contains("http://127.0.0.1:9/p/https://cdn.example/a/BNDSNAJC.mp4/seg-1-v1.ts?hx=7P9k6TTQDog-OvXxEUQG40EN9R2f-RXZ"))
        assertTrue(localPlaylist("#EXTM3U\nhttp://127.0.0.1:9/p/abc.m3u8\n"))
        assertFalse(localPlaylist("#EXTM3U\nhttps://cdn.example/a/index.m3u8\n"))
        assertFalse(localPlaylist("upstream"))
        val partial = byteRange("0123456789".toByteArray(), "bytes=2-5")
        assertEquals("2345", partial?.bytes?.decodeToString())
        assertEquals("bytes 2-5/10", partial?.header)
        assertEquals("89", byteRange("0123456789".toByteArray(), "bytes=-2")?.bytes?.decodeToString())
    }

    @Test
    fun rejectsParentSegments() {
        assertFalse(safeRelative("../secret"))
        assertFalse(safeRelative("/etc/passwd"))
        assertTrue(safeRelative("video/1.m4s"))
    }
}
