package com.example.movie.tvui

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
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
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val video = PlayerView(this)
        video.useController = false
        video.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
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
        val name = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            text = title
            setPadding(36, 28, 36, 0)
        }
        root.addView(video)
        root.addView(busy)
        root.addView(fail)
        root.addView(name)
        setContentView(root)
        surface = video
        spinner = busy
        error = fail
        val built = buildPlayer(height)
        player = built
        video.player = built
        built.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                busy.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (state == Player.STATE_READY) applyAudio(built, audio)
            }

            override fun onTracksChanged(tracks: Tracks) {
                applyAudio(built, audio)
            }

            override fun onPlayerError(playbackError: PlaybackException) {
                busy.visibility = View.GONE
                fail.visibility = View.VISIBLE
                fail.text = playbackError.errorCodeName
            }
        })
        val mime = if (kind == "hls") MimeTypes.APPLICATION_M3U8 else MimeTypes.APPLICATION_MPD
        built.setMediaItem(
            MediaItem.Builder().setUri(Uri.parse(url)).setMimeType(mime).build(),
        )
        built.playWhenReady = true
        built.prepare()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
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
            KeyEvent.KEYCODE_BACK -> {
                finish()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        surface?.player = null
        player?.release()
        player = null
        surface = null
        super.onDestroy()
    }

    private fun buildPlayer(height: Int): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(liftPlayerAgent())
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(10_000)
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
    }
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
