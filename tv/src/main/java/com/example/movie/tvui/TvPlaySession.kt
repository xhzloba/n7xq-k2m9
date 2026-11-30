package com.example.movie.tvui

import com.example.movie.data.player.FrameCrop
import com.example.movie.data.player.WatchCodec
import com.example.movie.data.player.WatchEpisode
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import com.example.movie.data.player.WatchSubtitle

internal enum class TvScale(val label: String) {
    Fit("По размеру"),
    Crop("Убрать полосы"),
    Fill("Заполнить"),
    Stretch("Растянуть"),
}

internal data class TvQueuedEpisode(
    val season: Int,
    val episode: Int,
    val manifests: List<WatchManifest>,
    val audioNames: List<String>,
    val audioOrder: List<Int>,
    val crops: Map<String, List<FrameCrop>>,
    val subtitles: List<WatchSubtitle> = emptyList(),
)

internal fun WatchEpisode.queued(): TvQueuedEpisode = TvQueuedEpisode(
    season = season,
    episode = episode,
    manifests = stream.manifests.ifEmpty { listOf(WatchManifest(stream.url, stream.kind)) },
    audioNames = stream.audioNames,
    audioOrder = stream.audioOrder,
    crops = stream.crops,
    subtitles = stream.subtitles,
)

internal object TvPlaySession {
    var episodes: List<TvQueuedEpisode> = emptyList()
    var index: Int = 0
    var subtitles: List<WatchSubtitle> = emptyList()

    fun publish(items: List<TvQueuedEpisode>, at: Int, opening: List<WatchSubtitle>) {
        episodes = items
        index = at.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        subtitles = opening
    }
}

internal interface TvPlayerHost {
    fun applyScale(mode: TvScale)
    fun playRelative(delta: Int)
    fun playIndex(index: Int)
    fun episodes(): List<TvQueuedEpisode>
    fun episodeIndex(): Int
}

internal fun List<WatchManifest>.matching(kind: String, codec: String): WatchManifest? {
    if (isEmpty()) return null
    val hls = kind == "hls"
    return firstOrNull { (it.kind == WatchKind.Hls) == hls && it.codec.name.equals(codec, ignoreCase = true) }
        ?: firstOrNull { (it.kind == WatchKind.Hls) == hls }
        ?: firstOrNull { it.kind == WatchKind.Hls }
        ?: firstOrNull { it.codec == WatchCodec.H264 }
        ?: first()
}

internal fun TvQueuedEpisode.cropFor(kind: String, codec: String, videoHeight: Int): FrameCrop? {
    if (videoHeight <= 0 || crops.isEmpty()) return null
    val key = when {
        kind == "hls" -> "hls"
        codec.equals("Av1", ignoreCase = true) -> "dash_av1"
        codec.equals("Vp9", ignoreCase = true) -> "dash_vp9"
        else -> "dash"
    }
    val pool = crops[key].orEmpty().ifEmpty { crops.values.flatten() }
    return pool.minByOrNull { kotlin.math.abs(it.height - videoHeight) }
}

internal fun TvQueuedEpisode.audioLabel(trackIndex: Int): String {
    val voice = audioOrder.indexOf(trackIndex).let { if (it >= 0) it else trackIndex }
    return audioNames.getOrNull(voice).orEmpty()
}

internal fun FrameCrop.hasBars(): Boolean {
    if (width <= 0 || height <= 0 || activeWidth <= 0 || activeHeight <= 0) return false
    return activeWidth < width * 0.98f || activeHeight < height * 0.98f
}
