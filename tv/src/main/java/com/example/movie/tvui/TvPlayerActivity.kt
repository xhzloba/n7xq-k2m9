package com.example.movie.tvui

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import coil.imageLoader
import coil.request.ImageRequest
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.movie.MovieApplication
import com.example.movie.data.player.FrameCrop
import com.example.movie.data.player.WatchCodec
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import com.example.movie.data.player.WatchSubtitle
import com.example.movie.domain.model.ResumeItem
import com.example.movie.domain.model.toSaved
import kotlin.math.max
/**
 * ТВ-плеер как TvNativePlayerActivity у Lift: Media3 внутри приложения.
 * На фильмах расширения выключены (tv_vp9_libvpx_only = false), VP9 берёт чип.
 * Запрос идёт с их User-Agent `Lift/0.2.52`, таймауты 10 с.
 */
@UnstableApi
class TvPlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var surface: PlayerView? = null
    private var spinner: ProgressBar? = null
    private var error: TextView? = null
    private var audioApplied = false
    private var chrome: TvPlayerChrome? = null
    private var episodeAt = 0
    private var preferredKind = "hls"
    private var preferredCodec = "H264"
    private var heightCap = 0
    private var audioIndex = 0
    private var scaleMode = TvScale.Fit
    private var resume: ResumeStamp? = null
    private val ticker = Handler(Looper.getMainLooper())
    private val tick: Runnable = Runnable {
        saveProgress()
        ticker.postDelayed(tick, 5_000L)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        if (url.isBlank()) {
            finish()
            return
        }
        val kind = intent.getStringExtra(EXTRA_KIND).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val height = intent.getIntExtra(EXTRA_HEIGHT, 0)
        val audio = intent.getIntExtra(EXTRA_AUDIO, 0)
        val audioName = intent.getStringExtra(EXTRA_AUDIO_NAME).orEmpty()
        val codec = intent.getStringExtra(EXTRA_CODEC).orEmpty()
        val logo = intent.getStringExtra(EXTRA_LOGO).orEmpty()
        val movieId = intent.getStringExtra(EXTRA_MOVIE).orEmpty()
        val franchiseId = intent.getIntExtra(EXTRA_FRANCHISE, 0)
        val start = intent.getLongExtra(EXTRA_POSITION, 0L)
        if (movieId.isNotBlank() && franchiseId > 0) {
            resume = ResumeStamp(
                movieId = movieId,
                title = title,
                posterUrl = intent.getStringExtra(EXTRA_POSTER)?.takeIf { it.isNotBlank() },
                backdropUrl = intent.getStringExtra(EXTRA_BACKDROP)?.takeIf { it.isNotBlank() },
                year = intent.getIntExtra(EXTRA_YEAR, -1).takeIf { it > 0 },
                type = intent.getStringExtra(EXTRA_TYPE).orEmpty().ifBlank { "movie" },
                logoUrl = logo.takeIf { it.isNotBlank() },
                franchiseId = franchiseId,
                kind = kind.ifBlank { "hls" },
                codec = codec.ifBlank { "H264" },
                quality = height,
                audioIndex = audio,
                audioName = audioName,
            )
        }
        preferredKind = kind.ifBlank { "hls" }
        preferredCodec = codec.ifBlank { "H264" }
        heightCap = height
        audioIndex = audio
        episodeAt = TvPlaySession.index
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val video = PlayerView(this)
        video.useController = false
        video.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        styleSubtitles(video)
        video.keepScreenOn = true
        video.isFocusable = false
        video.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        val busy = ProgressBar(this).apply {
            isIndeterminate = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
        }
        val fail = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(48, 48, 48, 48)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
        }
        root.addView(video)
        val showLogo = (application as MovieApplication).container.userSettings.settings.value.playerLogo
        if (showLogo && logo.isNotBlank()) root.addView(movieLogo(logo))
        root.addView(busy)
        root.addView(fail)
        setContentView(root)
        surface = video
        spinner = busy
        error = fail
        val built = buildPlayer(height, kind)
        player = built
        video.player = built
        built.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                busy.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (state == Player.STATE_READY) applyAudio(built, audioIndex)
            }

            override fun onTracksChanged(tracks: Tracks) {
                applyAudio(built, audioIndex)
                chrome?.onTracks()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (scaleMode == TvScale.Crop) applyScale(TvScale.Crop)
            }

            override fun onPlayerError(playbackError: PlaybackException) {
                busy.visibility = View.GONE
                fail.visibility = View.VISIBLE
                fail.text = playbackError.errorCodeName
            }
        })
        built.setMediaItem(mediaItem(url, kind, TvPlaySession.subtitles))
        if (start > 0L) built.seekTo(start)
        built.playWhenReady = true
        built.prepare()
        if (resume != null) ticker.postDelayed(tick, 5_000L)
        chrome = TvPlayerChrome(
            root = root,
            player = { player },
            title = title,
            quality = qualityLabel(height, codec),
            audio = audioName,
            host = object : TvPlayerHost {
                override fun applyScale(mode: TvScale) = this@TvPlayerActivity.applyScale(mode)
                override fun playRelative(delta: Int) = this@TvPlayerActivity.playRelative(delta)
                override fun playIndex(index: Int) = this@TvPlayerActivity.playIndex(index)
                override fun episodes() = TvPlaySession.episodes
                override fun episodeIndex() = episodeAt
            },
            onExit = { finish() },
        ).also {
            it.attach()
            root.bringChildToFront(busy)
            root.bringChildToFront(fail)
        }
        onBackPressedDispatcher.addCallback(this) {
            if (chrome?.onBack() != true) finish()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val back = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE
        if (!back && chrome?.onKey(event) == true) return true
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val exo = player
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            -> {
                if (exo == null) return true
                if (exo.isPlaying) exo.pause() else exo.play()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            -> {
                exo?.seekBy(-10_000)
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            -> {
                exo?.seekBy(10_000)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        saveProgress()
        super.onPause()
    }

    override fun onDestroy() {
        ticker.removeCallbacks(tick)
        saveProgress()
        chrome?.release()
        chrome = null
        surface?.player = null
        player?.release()
        player = null
        if (preferredKind == "file") TvTorrentPlay.stop(this)
        resume = null
        surface = null
        super.onDestroy()
    }

    private fun saveProgress() {
        val stamp = resume ?: return
        val exo = player ?: return
        val duration = exo.duration
        if (duration <= 0L || duration == C.TIME_UNSET) return
        val queued = TvPlaySession.episodes
        val current = queued.getOrNull(episodeAt)
        val series = queued.size > 1 && current != null
        val item = ResumeItem(
            id = stamp.movieId,
            title = stamp.title,
            posterUrl = stamp.posterUrl,
            backdropUrl = stamp.backdropUrl,
            year = stamp.year,
            type = stamp.type,
            logoUrl = stamp.logoUrl,
            franchiseId = stamp.franchiseId,
            season = if (series) current?.season else null,
            episode = if (series) current?.episode else null,
            positionMs = exo.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            streamKind = stamp.kind,
            codec = stamp.codec,
            quality = stamp.quality,
            audioIndex = stamp.audioIndex,
            audioName = stamp.audioName,
        )
        val container = (application as MovieApplication).container
        val finished = container.resume.record(item, container.userSettings.settings.value.watchedPercent, 1_000L)
        if (finished) {
            container.watched.add(item.toSaved())
            container.favorites.remove(item.id)
        }
    }

    private fun movieLogo(url: String): ImageView {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_START
            adjustViewBounds = true
            alpha = 0.55f
            visibility = View.GONE
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(32),
                Gravity.TOP or Gravity.START,
            ).apply {
                marginStart = dp(40)
                topMargin = dp(28)
            }
        }
        image.maxWidth = dp(168)
        imageLoader.enqueue(
            ImageRequest.Builder(this)
                .data(url)
                .target(image)
                .listener(
                    onSuccess = { _, _ -> image.visibility = View.VISIBLE },
                    onError = { _, _ -> image.visibility = View.GONE },
                )
                .build(),
        )
        return image
    }

    private fun playRelative(delta: Int) {
        if (preferredKind == "file") return
        val next = episodeAt + delta
        if (next !in TvPlaySession.episodes.indices) return
        playIndex(next)
    }

    private fun playIndex(index: Int) {
        if (index !in TvPlaySession.episodes.indices || index == episodeAt) return
        val episode = TvPlaySession.episodes[index]
        val manifest = episode.manifests.matching(preferredKind, preferredCodec)
            ?.let { episode.manifests.playable(it) } ?: return
        val exo = player ?: return
        episodeAt = index
        TvPlaySession.index = index
        audioApplied = false
        error?.visibility = View.GONE
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        exo.setMediaItem(mediaItem(manifest.url, if (manifest.kind == WatchKind.Hls) "hls" else "dash", episode.subtitles))
        exo.playWhenReady = true
        exo.prepare()
        chrome?.onMediaChanged(qualityLabel(heightCap, manifest.codec.name), episode.audioLabel(audioIndex))
        applyScale(scaleMode)
    }

    private fun applyScale(mode: TvScale) {
        scaleMode = mode
        val view = surface ?: return
        view.videoSurfaceView?.let { video ->
            video.pivotX = video.width / 2f
            video.pivotY = video.height / 2f
            video.scaleX = 1f
            video.scaleY = 1f
            video.translationX = 0f
            video.translationY = 0f
        }
        when (mode) {
            TvScale.Fit -> view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            TvScale.Fill -> view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            TvScale.Stretch -> view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
            TvScale.Crop -> {
                val crop = currentCrop()
                if (crop == null || !crop.hasBars()) {
                    view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    view.post { zoomCrop(crop) }
                }
            }
        }
    }

    private fun currentCrop(): FrameCrop? {
        val episode = TvPlaySession.episodes.getOrNull(episodeAt) ?: return null
        val height = player?.videoSize?.height ?: return null
        return episode.cropFor(preferredKind, preferredCodec, height)
    }

    private fun zoomCrop(crop: FrameCrop) {
        if (scaleMode != TvScale.Crop) return
        val video = surface?.videoSurfaceView ?: return
        if (video.width == 0 || video.height == 0 || crop.width <= 0 || crop.height <= 0) return
        if (crop.activeWidth <= 0 || crop.activeHeight <= 0) return
        val scale = max(
            crop.width.toFloat() / crop.activeWidth,
            crop.height.toFloat() / crop.activeHeight,
        )
        video.pivotX = video.width / 2f
        video.pivotY = video.height / 2f
        video.scaleX = scale
        video.scaleY = scale
        val centerX = crop.activeX + crop.activeWidth / 2f
        val centerY = crop.activeY + crop.activeHeight / 2f
        video.translationX = (crop.width / 2f - centerX) / crop.width * video.width * scale
        video.translationY = (crop.height / 2f - centerY) / crop.height * video.height * scale
    }

    private fun mediaItem(url: String, kind: String, subtitles: List<WatchSubtitle>): MediaItem {
        val configs = subtitles.map { sub ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(subtitleMime(sub.url))
                .setLabel(sub.name.ifBlank { "Субтитры" })
                .build()
        }
        val builder = MediaItem.Builder()
            .setUri(Uri.parse(url))
            .setSubtitleConfigurations(configs)
        when (kind) {
            "hls" -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            "file" -> Unit
            else -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        return builder.build()
    }

    private fun subtitleMime(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            path.endsWith(".ttml") || path.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.TEXT_VTT
        }
    }

    private fun styleSubtitles(video: PlayerView) {
        val cues = video.subtitleView ?: return
        cues.setApplyEmbeddedStyles(false)
        cues.setApplyEmbeddedFontSizes(false)
        cues.setStyle(
            CaptionStyleCompat(
                Color.WHITE,
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                Typeface.DEFAULT_BOLD,
            ),
        )
        cues.setFractionalTextSize(0.04f)
        cues.setBottomPaddingFraction(0.22f)
    }

    private fun buildPlayer(height: Int, kind: String): ExoPlayer {
        val slow = kind == "file"
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(liftPlayerAgent())
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(if (slow) 15_000 else 10_000)
            .setReadTimeoutMs(if (slow) 60_000 else 10_000)
        val cap = if (height > 0) height else Int.MAX_VALUE
        val selector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setMaxVideoSize(Int.MAX_VALUE, cap)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setExceedVideoConstraintsIfNecessary(true)
                .clearViewportSizeConstraints()
                .build()
        }
        val renderers = DefaultRenderersFactory(this).apply {
            setEnableDecoderFallback(true)
            forceDisableMediaCodecAsynchronousQueueing()
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            setMediaCodecSelector(Av1OnChip)
        }
        val seek = if (Build.VERSION.SDK_INT <= 30) {
            SeekParameters.PREVIOUS_SYNC
        } else {
            SeekParameters.CLOSEST_SYNC
        }
        return ExoPlayer.Builder(this, renderers)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
            .setSeekParameters(seek)
            .build()
    }

    private fun liftPlayerAgent(): String {
        fun clean(value: String): String {
            val out = value.map { ch ->
                if (ch < ' ' || ch.code >= 127 || ch == '(' || ch == ')' || ch == ';') '_' else ch
            }.joinToString("").trim().take(120)
            return out.ifBlank { "unknown" }
        }
        val release = clean(Build.VERSION.RELEASE)
        val model = clean(Build.MODEL)
        val id = clean(Build.ID)
        return "Mozilla/5.0 (Linux; Android $release; $model Build/$id) Lift/0.2.52"
    }

    private fun applyAudio(exo: ExoPlayer, index: Int) {
        if (audioApplied || index < 0) return
        val flat = ArrayList<Pair<Tracks.Group, Int>>()
        exo.currentTracks.groups.forEach { group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEach
            for (track in 0 until group.length) {
                if (group.isTrackSupported(track)) flat += group to track
            }
        }
        val pick = flat.getOrNull(index) ?: return
        audioApplied = true
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(pick.first.mediaTrackGroup, listOf(pick.second)))
            .build()
    }

    private fun ExoPlayer.seekBy(delta: Long) {
        val length = duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        seekTo((currentPosition + delta).coerceIn(0L, length))
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_KIND = "kind"
        const val EXTRA_CODEC = "codec"
        const val EXTRA_TITLE = "title"
        const val EXTRA_PAGE = "page"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_AUDIO_NAME = "audio_name"
        const val EXTRA_LOGO = "logo"
        const val EXTRA_MOVIE = "movie"
        const val EXTRA_POSTER = "poster"
        const val EXTRA_BACKDROP = "backdrop"
        const val EXTRA_YEAR = "year"
        const val EXTRA_TYPE = "type"
        const val EXTRA_FRANCHISE = "franchise"
        const val EXTRA_POSITION = "position"

        fun qualityLabel(height: Int, codec: String): String = when {
            height >= 2000 -> "4K"
            height > 0 -> "${height}p"
            codec.isNotBlank() -> codec.uppercase()
            else -> "—"
        }
    }
}

private data class ResumeStamp(
    val movieId: String,
    val title: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val year: Int?,
    val type: String,
    val logoUrl: String?,
    val franchiseId: Int,
    val kind: String,
    val codec: String,
    val quality: Int,
    val audioIndex: Int,
    val audioName: String,
)

@OptIn(UnstableApi::class)
private val av1OnDevice: Boolean by lazy {
    runCatching { Av1OnChip.getDecoderInfos(MimeTypes.VIDEO_AV1, false, false).isNotEmpty() }.getOrDefault(false)
}

@OptIn(UnstableApi::class)
private val vp9OnDevice: Boolean by lazy {
    runCatching {
        MediaCodecSelector.DEFAULT.getDecoderInfos(MimeTypes.VIDEO_VP9, false, false).isNotEmpty()
    }.getOrDefault(false)
}

/** Без декодера AV1 играет только звук, поэтому как Lift: AV1 → DASH VP9 → HLS. */
internal fun List<WatchManifest>.playable(manifest: WatchManifest): WatchManifest {
    if (manifest.codec != WatchCodec.Av1 || av1OnDevice) return manifest
    return firstOrNull { it.codec == WatchCodec.Vp9 && it.kind == WatchKind.Dash && vp9OnDevice }
        ?: firstOrNull { it.kind == WatchKind.Hls }
        ?: firstOrNull { it.codec == WatchCodec.H264 }
        ?: manifest
}

@UnstableApi
private val Av1OnChip = MediaCodecSelector { mime, secure, tunneling ->
    val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
    if (mime != MimeTypes.VIDEO_AV1) all else all.filter { it.chipDecoder() }
}

@UnstableApi
private fun MediaCodecInfo.chipDecoder(): Boolean {
    val decoder = name.lowercase()
    if (decoder.startsWith("omx.google.") ||
        decoder.startsWith("c2.android.") ||
        decoder.startsWith("c2.google.") ||
        "ffmpeg" in decoder ||
        "software" in decoder ||
        ".sw." in decoder ||
        softwareOnly
    ) {
        return false
    }
    if (hardwareAccelerated || vendor) return true
    return listOf(
        "qti", "qcom", "exynos", "mtk", "mediatek", "amlogic", "realtek",
        "broadcom", "nvidia", "rockchip", "hisilicon", "allwinner",
    ).any { it in decoder }
}
