package com.example.movie.presentation.detail

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.os.Build
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.util.Rational
import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.VideoSize
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.video.VideoDecoderOutputBufferRenderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.movie.R
import com.example.movie.presentation.tv.LocalPlayerTurn
import com.example.movie.presentation.tv.LocalTelevision
import com.example.movie.presentation.tv.dpadSkip
import com.example.movie.presentation.tv.tvRing
import com.example.movie.data.download.MediaCache
import com.example.movie.data.player.CodecCeiling
import com.example.movie.data.player.WatchCodec
import com.example.movie.data.player.WatchEpisode
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import com.example.movie.data.player.WatchPlayback
import com.example.movie.data.player.WatchStream
import com.example.movie.data.player.frameCrop
import com.example.movie.data.player.FrameCrop
import com.example.movie.data.player.fallbackManifest
import com.example.movie.data.player.nextPlayableManifest
import com.example.movie.data.player.preferPlayableManifest
import com.example.movie.data.player.selectManifest
import com.example.movie.data.player.withCodec
import com.example.movie.domain.model.HapticSlot
import com.example.movie.presentation.haptic.rememberHaptic
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.presentation.shell.ShellIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Composable
internal fun RektPlayer(
    playback: WatchPlayback,
    title: String,
    logoUrl: String?,
    startPositionMs: Long = 0L,
    downloadIdOf: ((WatchStream) -> String?)? = null,
    onProgress: (Long, Long, Int?, Int?) -> Unit = { _, _, _, _ -> },
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val activity = view.context.hostActivity()
    val window = remember(view) { view.hostWindow(activity) }
    val television = LocalTelevision.current
    val settingsRepository = LocalUserSettings.current
    val settings by settingsRepository.settings.collectAsStateWithLifecycle()
    val delayProcessor = remember { AudioDelayProcessor() }
    var current by remember(playback) { mutableStateOf(playback.stream) }
    var codecPick by remember(playback) { mutableStateOf<WatchManifest?>(null) }
    fun openEpisode(stream: WatchStream) {
        val pick = codecPick
        current = if (pick == null) stream.copy(manifestPicked = false) else stream.withCodec(pick.codec, pick.kind)
    }
    val player = remember(playback) {
        runCatching {
        val source = MediaCache.readSource(activity)
        val selector = DefaultTrackSelector(activity).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setExceedVideoConstraintsIfNecessary(true)
                .clearViewportSizeConstraints()
                .setAudioOffloadPreferences(
                    AudioOffloadPreferences.Builder()
                        .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                        .build(),
                )
                .build()
        }
        val renderers = object : DefaultRenderersFactory(activity) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParameters: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput && !television)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters && !television)
                .setAudioProcessors(arrayOf(delayProcessor))
                .build()
        }.apply {
            if (television) {
                setEnableDecoderFallback(true)
                forceDisableMediaCodecAsynchronousQueueing()
                setEnableAudioFloatOutput(false)
                setEnableAudioOutputPlaybackParameters(false)
                // Как у Lift: расширения впереди чипа. VP9 берёт libvpx, AC3/E-AC3 фильмов — FFmpeg.
                setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                setMediaCodecSelector(TvVp9Codecs)
            }
        }
        ExoPlayer.Builder(activity, renderers)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(activity).setDataSourceFactory(source))
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply { playWhenReady = true }
    }.getOrNull()
}
if (player == null) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.player_open_failed),
            color = Color.White,
            fontSize = 18.sp,
        )
    }
    return
}
    val playBuzz = rememberHaptic(HapticSlot.Play)
    val playNow = rememberUpdatedState(playBuzz)
    DisposableEffect(player, current.url) {
        var armed = true
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (!armed || state != Player.STATE_READY) return
                armed = false
                playNow.value?.invoke()
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    var pendingStart by remember(playback) { mutableLongStateOf(startPositionMs) }
    val resolveDownload = remember(downloadIdOf) { downloadIdOf }
    val progressNow = rememberUpdatedState(onProgress)
    val bound = remember(playback) {
        object {
            var season: Int? = null
            var episode: Int? = null
            var url: String? = null
            var accept: Boolean = false
        }
    }
    LaunchedEffect(current.url, current.kind, current.manifestPicked, current.alternateUrl, resolveDownload) {
        // Офлайн: не ходим в сеть за «более богатым» манифестом.
        if (resolveDownload?.invoke(current) == null &&
            !current.manifestPicked &&
            current.alternateUrl != null
        ) {
            val screenHdr = activity.displaySupportsHdr() && !television
            val ceiling = settings.playerCodec.asCodecCeiling().tvSafe(television)
            val picked = withContext(Dispatchers.IO) { current.preferPlayableManifest(screenHdr, ceiling) }
            codecPick = if (ceiling == CodecCeiling.Auto) {
                null
            } else {
                picked.manifests.firstOrNull { it.url == picked.url }
            }
            current = picked
            return@LaunchedEffect
        }
        val playing = player.currentMediaItem?.localConfiguration?.uri?.toString()
        if (playing == current.url && player.playbackState != Player.STATE_IDLE) return@LaunchedEffect
        val opened = playback.episodes.firstOrNull { it.stream.sameSource(current) }
        bound.accept = false
        val leaving = bound.episode != null &&
            (bound.season != opened?.season || bound.episode != opened?.episode)
        if (leaving) {
            val length = player.duration
            val played = player.currentPosition
            if (length > 0L && played > 0L) {
                progressNow.value(played, length, bound.season, bound.episode)
            }
        }
        bound.season = opened?.season
        bound.episode = opened?.episode
        bound.url = current.url
        val held = playing
            ?.takeIf { previous -> current.manifests.any { it.url == previous } }
            ?.let { player.currentPosition }
            ?: 0L
        val textOff = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
        val downloadId = resolveDownload?.invoke(current)
        val mediaItem = downloadId?.let { MediaCache.mediaItem(activity, it) } ?: current.toMediaItem()
        player.setMediaItem(mediaItem)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, textOff)
            .setAudioOffloadPreferences(
                AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                    .build(),
            )
            .build()
        runCatching { player.prepare() }.onFailure {
            player.playWhenReady = false
            return@LaunchedEffect
        }
        player.playWhenReady = true
        val jump = held.takeIf { it > 1_000L } ?: pendingStart
        if (jump > 1_000L) {
            player.seekTo(jump)
            pendingStart = 0L
        }
    }
    var tracks by remember(player) { mutableStateOf(player.currentTracks) }
    var page by remember(player) { mutableStateOf<PlayerPage?>(null) }
    var fromSettings by remember(player) { mutableStateOf(false) }
    var picture by remember(player) { mutableStateOf(settings.playerPicture.toPictureMode()) }
    var videoHeight by remember(player) { mutableIntStateOf(player.videoSize.height) }
    var chrome by remember(player) { mutableStateOf(true) }
    var locked by remember(player) { mutableStateOf(false) }
    var poke by remember(player) { mutableIntStateOf(0) }
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    var buffering by remember(player) { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var scrubbing by remember(player) { mutableStateOf(false) }
    var delayUs by remember(player) { mutableLongStateOf(settings.playerDelayUs) }
    var brightness by remember(player) { mutableStateOf(settings.playerBrightness) }
    var autoNext by remember(player) { mutableStateOf(settings.playerAutoNext) }
    var underCamera by remember(player) { mutableStateOf(settings.playerUnderCamera) }
    var hdr by remember(player) { mutableStateOf(settings.playerHdr) }
    var qualityPinned by remember(player) { mutableStateOf(false) }
    var inPip by remember(player) { mutableStateOf(activity.isInPictureInPictureMode) }
    val episode = playback.episodes.firstOrNull { it.stream.sameSource(current) }
    val episodeIndex = playback.episodes.indexOfFirst { it.stream.sameSource(current) }
    val follow = remember(playback) {
        object {
            var index = -1
            var auto = false
            var episodes: List<WatchEpisode> = emptyList()
            var stream: WatchStream = playback.stream
            var season: Int? = null
            var episode: Int? = null
            var emit: (Long, Long, Int?, Int?) -> Unit = { _, _, _, _ -> }
            var codec: WatchManifest? = null
            var displayHdr: Boolean = false
            var ceiling: CodecCeiling = CodecCeiling.Auto
        }
    }
    val scope = rememberCoroutineScope()
    follow.index = episodeIndex
    follow.auto = autoNext
    follow.episodes = playback.episodes
    follow.codec = codecPick
    follow.displayHdr = activity.displaySupportsHdr() && !television
    follow.ceiling = settings.playerCodec.asCodecCeiling().tvSafe(television)
    follow.stream = current
    follow.season = episode?.season
    follow.episode = episode?.episode
    follow.emit = onProgress
    val haze = rememberHazeState()
    val turn = LocalPlayerTurn.current
    DisposableEffect(activity, window) {
        if (turn) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val previous = window.attributes.screenBrightness
        val cutoutOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val previousCutout = if (cutoutOk) window.attributes.layoutInDisplayCutoutMode else 0
        val previousColor = runCatching { window.colorMode }.getOrDefault(ActivityInfo.COLOR_MODE_DEFAULT)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        val pipListener = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> {
            inPip = it.isInPictureInPictureMode
        }
        activity.addOnPictureInPictureModeChangedListener(pipListener)
        onDispose {
            if (turn) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
            activity.removeOnPictureInPictureModeChangedListener(pipListener)
            runCatching { window.colorMode = previousColor }
            window.attributes = window.attributes.apply {
                screenBrightness = previous
                if (cutoutOk) layoutInDisplayCutoutMode = previousCutout
            }
        }
    }
    LaunchedEffect(hdr) {
        if (television) return@LaunchedEffect
        runCatching {
            window.colorMode = if (hdr && activity.displaySupportsHdr()) {
                ActivityInfo.COLOR_MODE_HDR
            } else {
                ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }
    LaunchedEffect(current.url) {
        qualityPinned = false
    }
    LaunchedEffect(tracks, hdr, qualityPinned) {
        if (!qualityPinned) player.preferVideoRange(hdr && !television, activity.displaySupportsHdr() && !television)
    }
    LaunchedEffect(underCamera) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@LaunchedEffect
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (underCamera) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
            }
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(currentTracks: Tracks) {
                tracks = currentTracks
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoHeight = videoSize.height
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                val media = player.currentMediaItem?.localConfiguration?.uri?.toString()
                if (state == Player.STATE_READY && media != null && media == bound.url) {
                    bound.accept = true
                }
                if (state == Player.STATE_ENDED && bound.accept && bound.episode != null) {
                    val length = player.duration
                    if (length > 0L) {
                        bound.accept = false
                        follow.emit(length, length, bound.season, bound.episode)
                    }
                }
                if (state == Player.STATE_ENDED && follow.auto) {
                    val next = follow.episodes.getOrNull(follow.index + 1) ?: return
                    val pick = follow.codec
                    current = if (pick == null) next.stream.copy(manifestPicked = false) else next.stream.withCodec(pick.codec, pick.kind)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Офлайн: fallback манифеста снова полезет в сеть — пропускаем.
                if (resolveDownload?.invoke(follow.stream) != null) return
                if (follow.codec != null) {
                    val next = follow.stream.fallbackManifest() ?: return
                    if (next.url == follow.stream.url) return
                    current = next
                    return
                }
                val screenHdr = follow.displayHdr
                val ceiling = follow.ceiling
                val failed = follow.stream
                scope.launch {
                    val next = withContext(Dispatchers.IO) {
                        failed.nextPlayableManifest(screenHdr, ceiling)
                    } ?: return@launch
                    if (next.url == failed.url) return@launch
                    current = next
                }
            }
        }
        player.addListener(listener)
        onDispose {
            val played = player.currentPosition
            val length = player.duration
            if (bound.accept && length > 0L && played > 0L) {
                follow.emit(played, length, bound.season, bound.episode)
            }
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(current.url) {
        var reported = 0L
        while (true) {
            if (!scrubbing) {
                position = player.currentPosition.coerceAtLeast(0L)
                duration = player.duration.takeIf { it > 0 } ?: 0L
                playing = player.isPlaying
                val now = android.os.SystemClock.elapsedRealtime()
                if (
                    bound.accept &&
                    duration > 0L &&
                    position > 0L &&
                    now - reported >= 5_000L
                ) {
                    reported = now
                    follow.emit(position, duration, bound.season, bound.episode)
                }
            }
            delay(250)
        }
    }
    LaunchedEffect(player) {
        player.setPlaybackSpeed(settings.playerSpeed)
    }
    LaunchedEffect(delayUs) {
        delayProcessor.delayUs = delayUs
    }
    LaunchedEffect(brightness) {
        window.attributes = window.attributes.apply {
            screenBrightness = brightness ?: -1f
        }
    }
    LaunchedEffect(chrome, page, locked, playing, poke) {
        if (chrome && page == null && !locked && playing) {
            delay(3_000)
            chrome = false
        }
    }
    fun showChrome() {
        chrome = true
        poke++
    }
    fun open(target: PlayerPage, settings: Boolean) {
        page = target
        fromSettings = settings
        chrome = false
    }
    fun closeMenu() {
        page = null
        showChrome()
    }
    BackHandler {
        when {
            page != null && fromSettings && page != PlayerPage.Root -> page = PlayerPage.Root
            page != null -> closeMenu()
            locked -> locked = false
            else -> onDismiss()
        }
    }
    val barsCrop = remember { BarsCrop() }
    val activeCrop = if (picture == PictureMode.Bars) current.frameCrop(videoHeight) else null
    barsCrop.crop = activeCrop
    val root = remember { FocusRequester() }
    val play = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val lockFocus = remember { FocusRequester() }
    val pipFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val rewindFocus = remember { FocusRequester() }
    val prevFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val forwardFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val audioFocus = remember { FocusRequester() }
    val episodesFocus = remember { FocusRequester() }
    val subsFocus = remember { FocusRequester() }
    val hasEpisodes = playback.episodes.size > 1
    val padRows = if (hasEpisodes) {
        listOf(
            listOf(Pad.Back, Pad.Lock, Pad.Pip, Pad.Settings),
            listOf(Pad.Rewind, Pad.Prev, Pad.Play, Pad.Next, Pad.Forward),
            listOf(Pad.Quality, Pad.Audio, Pad.Episodes, Pad.Subs),
        )
    } else {
        listOf(
            listOf(Pad.Back, Pad.Lock, Pad.Pip, Pad.Settings),
            listOf(Pad.Rewind, Pad.Play, Pad.Forward),
            listOf(Pad.Quality, Pad.Audio, Pad.Subs),
        )
    }
    var pad by remember { mutableStateOf(Pad.Play) }
    val menuPad = remember { TvMenuPad() }
    val keyStamp = remember { longArrayOf(0L, -1L) }
    LaunchedEffect(chrome, page, television) {
        if (!television) return@LaunchedEffect
        if (page == null && chrome) pad = Pad.Play
        repeat(8) {
            if (runCatching { root.requestFocus() }.getOrNull() != false) return@LaunchedEffect
            delay(32)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(root)
            .focusProperties { canFocus = television }
            .focusable(television)
            .then(
                if (!television) {
                    Modifier
                } else {
                    Modifier.onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val stamp = event.nativeKeyEvent.eventTime
                        val code = event.nativeKeyEvent.keyCode.toLong()
                        if (stamp == keyStamp[0] && code == keyStamp[1]) return@onPreviewKeyEvent true
                        keyStamp[0] = stamp
                        keyStamp[1] = code
                        val repeat = event.nativeKeyEvent.repeatCount > 0
                        if (page != null) {
                            when (event.key) {
                                Key.DirectionUp -> menuPad.up()
                                Key.DirectionDown -> menuPad.down()
                                Key.DirectionLeft -> menuPad.back()
                                Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    if (!repeat) menuPad.ok()
                                }
                                else -> return@onPreviewKeyEvent false
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (locked) {
                            val ok = event.key == Key.DirectionCenter || event.key == Key.Enter ||
                                event.key == Key.NumPadEnter || event.key == Key.DirectionUp
                            if (!ok || repeat) return@onPreviewKeyEvent ok
                            locked = false
                            showChrome()
                            true
                        }
                        when (event.key) {
                            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.Spacebar -> {
                                if (player.isPlaying) player.pause() else player.play()
                                showChrome()
                                true
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                if (repeat) return@onPreviewKeyEvent true
                                if (!chrome) {
                                    if (player.isPlaying) player.pause() else player.play()
                                    showChrome()
                                    return@onPreviewKeyEvent true
                                }
                                when (pad) {
                                    Pad.Back -> onDismiss()
                                    Pad.Lock -> locked = true
                                    Pad.Pip -> activity.enterPip()
                                    Pad.Settings -> open(PlayerPage.Root, settings = true)
                                    Pad.Rewind -> player.seekBy(-10_000)
                                    Pad.Prev -> playback.episodes.getOrNull(episodeIndex - 1)?.let { openEpisode(it.stream) }
                                    Pad.Play -> if (player.isPlaying) player.pause() else player.play()
                                    Pad.Next -> playback.episodes.getOrNull(episodeIndex + 1)?.let { openEpisode(it.stream) }
                                    Pad.Forward -> player.seekBy(10_000)
                                    Pad.Quality -> open(PlayerPage.Quality, settings = false)
                                    Pad.Audio -> open(PlayerPage.Audio, settings = false)
                                    Pad.Episodes -> open(PlayerPage.Episodes, settings = false)
                                    Pad.Subs -> open(PlayerPage.Subtitles, settings = false)
                                }
                                showChrome()
                                true
                            }
                            Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                                if (!chrome) {
                                    when (event.key) {
                                        Key.DirectionLeft, Key.DirectionRight -> {
                                            val delta = if (event.key == Key.DirectionLeft) -10_000L else 10_000L
                                            val length = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                            player.seekTo((player.currentPosition + delta).coerceIn(0L, length))
                                        }
                                        else -> Unit
                                    }
                                    pad = Pad.Play
                                    showChrome()
                                    return@onPreviewKeyEvent true
                                }
                                val row = padRows.indexOfFirst { pad in it }.let { if (it < 0) 1 else it }
                                val column = padRows[row].indexOf(pad).let { if (it < 0) 0 else it }
                                val next = when (event.key) {
                                    Key.DirectionLeft -> row to (column - 1).coerceAtLeast(0)
                                    Key.DirectionRight -> row to (column + 1).coerceAtMost(padRows[row].lastIndex)
                                    Key.DirectionUp -> {
                                        val target = (row - 1).coerceAtLeast(0)
                                        target to column.coerceAtMost(padRows[target].lastIndex)
                                    }
                                    else -> {
                                        val target = (row + 1).coerceAtMost(padRows.lastIndex)
                                        target to column.coerceAtMost(padRows[target].lastIndex)
                                    }
                                }
                                pad = padRows[next.first][next.second]
                                showChrome()
                                true
                            }
                            else -> false
                        }
                    }
                },
            ),
    ) {
        key(if (television) current.url else Unit) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .then(if (television) Modifier else Modifier.hazeSource(haze))
                .then(
                    if (underCamera) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout),
                ),
            factory = { viewContext ->
                // YV12 libvpx эта поверхность рисует полосами. VP9 идёт в GL-кадр Media3, чип его не видит.
                val vp9 = television &&
                    current.manifests.firstOrNull { it.url == current.url }?.codec == WatchCodec.Vp9
                val view = if (vp9) {
                    LayoutInflater.from(viewContext).inflate(R.layout.player_vp9, null) as PlayerView
                } else {
                    PlayerView(viewContext)
                }
                view.apply {
                    if (television) setEnableComposeSurfaceSyncWorkaround(true)
                    this.player = player
                    val surface = videoSurfaceView as? SurfaceView
                    if (!vp9 && surface != null) player.setVideoSurfaceView(surface)
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    keepScreenOn = true
                    clipChildren = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    addOnLayoutChangeListener { changed, _, _, _, _, _, _, _, _ ->
                        (changed as PlayerView).applyBars(barsCrop.crop)
                    }
                }
            },
            update = {
                it.isFocusable = false
                it.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                if (it.hasFocus()) it.clearFocus()
                it.player = player
                val surface = it.videoSurfaceView
                if (television && surface is SurfaceView && surface !is VideoDecoderOutputBufferRenderer) {
                    player.setVideoSurfaceView(surface)
                }
                it.resizeMode = when {
                    picture != PictureMode.Bars -> picture.resizeMode
                    activeCrop != null || videoHeight <= 0 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    else -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                it.applyBars(activeCrop)
            },
            onRelease = {
                val surface = it.videoSurfaceView
                surface?.resetPictureScale()
                if (surface is SurfaceView && surface !is VideoDecoderOutputBufferRenderer) {
                    player.clearVideoSurfaceView(surface)
                }
                it.player = null
            },
        )
        }
        if (buffering && !inPip && !chrome) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(48.dp),
            )
        }
        val menu = page
        if (!inPip && menu == null && !chrome && !locked) {
            Box(
                Modifier
                    .fillMaxSize()
                    .dpadSkip()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showChrome() },
                    )
                    .focusProperties { canFocus = !television },
            )
        }
        if (!inPip && menu == null && chrome && !locked) {
            val chromeInsets = if (underCamera) {
                WindowInsets.systemBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            } else {
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
            }
            Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .dpadSkip()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { chrome = false },
                    )
                    .focusProperties { canFocus = !television },
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(chromeInsets)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                TopBar(
                    title = title,
                    logoUrl = logoUrl,
                    showLogo = settings.playerLogo,
                    episode = episode,
                    backFocus = backFocus,
                    lockFocus = lockFocus,
                    pipFocus = pipFocus,
                    settingsFocus = settingsFocus,
                    backLit = pad == Pad.Back,
                    lockLit = pad == Pad.Lock,
                    pipLit = pad == Pad.Pip,
                    settingsLit = pad == Pad.Settings,
                    onBack = onDismiss,
                    onLock = { locked = true },
                    onPip = { activity.enterPip() },
                    onSettings = { open(PlayerPage.Root, settings = true) },
                )
                Spacer(Modifier.weight(1f))
                BottomBar(
                    position = position,
                    duration = duration,
                    hasEpisodes = playback.episodes.size > 1,
                    onScrub = {
                        scrubbing = true
                        position = it
                        showChrome()
                    },
                    onScrubFinished = {
                        player.seekTo(position)
                        scrubbing = false
                        showChrome()
                    },
                    onQuality = { open(PlayerPage.Quality, settings = false) },
                    onAudio = { open(PlayerPage.Audio, settings = false) },
                    onEpisodes = { open(PlayerPage.Episodes, settings = false) },
                    onSubtitles = { open(PlayerPage.Subtitles, settings = false) },
                    qualityFocus = qualityFocus,
                    audioFocus = audioFocus,
                    episodesFocus = episodesFocus,
                    subsFocus = subsFocus,
                    qualityLit = pad == Pad.Quality,
                    audioLit = pad == Pad.Audio,
                    episodesLit = pad == Pad.Episodes,
                    subsLit = pad == Pad.Subs,
                    caption = trackCaption(
                        player,
                        tracks,
                        current.audioNames,
                        current.audioOrder,
                        qualityPinned,
                    ),
                )
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CenterControls(
                    haze = haze,
                    playing = playing,
                    hasEpisodes = hasEpisodes,
                    playFocus = play,
                    rewindFocus = rewindFocus,
                    prevFocus = prevFocus,
                    nextFocus = nextFocus,
                    forwardFocus = forwardFocus,
                    rewindLit = pad == Pad.Rewind,
                    prevLit = pad == Pad.Prev,
                    playLit = pad == Pad.Play,
                    nextLit = pad == Pad.Next,
                    forwardLit = pad == Pad.Forward,
                    onRewind = {
                        player.seekBy(-10_000)
                        showChrome()
                    },
                    onPrevious = {
                        playback.episodes.getOrNull(episodeIndex - 1)?.let { openEpisode(it.stream) }
                        showChrome()
                    },
                    onPlay = {
                        if (player.isPlaying) player.pause() else player.play()
                        showChrome()
                    },
                    onNext = {
                        playback.episodes.getOrNull(episodeIndex + 1)?.let { openEpisode(it.stream) }
                        showChrome()
                    },
                    onForward = {
                        player.seekBy(10_000)
                        showChrome()
                    },
                )
            }
            }
        }
        if (!inPip && locked && menu == null) {
            PlayerGlyph(
                icon = R.drawable.ic_player_lock,
                description = stringResource(R.string.player_unlock),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .padding(top = 8.dp, end = 12.dp)
                    .size(48.dp),
                onClick = { locked = false },
            )
        }
        if (!inPip && menu != null) {
            CompositionLocalProvider(LocalTvMenuPad provides menuPad) {
            PlayerMenu(
                player = player,
                tracks = tracks,
                page = menu,
                picture = picture,
                episodes = playback.episodes,
                selectedEpisode = episode,
                delayUs = delayUs,
                brightness = brightness,
                autoNext = autoNext,
                underCamera = underCamera,
                showLogo = settings.playerLogo,
                hdr = hdr,
                qualityPinned = qualityPinned,
                audioNames = current.audioNames,
                audioOrder = current.audioOrder,
                manifests = current.manifests,
                selectedManifest = current.url,
                autoCodec = codecPick == null,
                onManifest = { picked ->
                    qualityPinned = false
                    codecPick = picked
                    settingsRepository.setPlayerCodec(picked.ceilingKey())
                    current = current.selectManifest(picked)
                },
                onAutoCodec = {
                    qualityPinned = false
                    codecPick = null
                    settingsRepository.setPlayerCodec("auto")
                    current = current.copy(manifestPicked = false)
                },
                onPage = { page = it },
                onBack = {
                    if (fromSettings && page != PlayerPage.Root) page = PlayerPage.Root else closeMenu()
                },
                onClose = { closeMenu() },
                onSpeed = { speed ->
                    player.setPlaybackSpeed(speed)
                    settingsRepository.setPlayerSpeed(speed)
                },
                onPicture = {
                    picture = it
                    settingsRepository.setPlayerPicture(it.stored())
                },
                onEpisode = { openEpisode(it.stream) },
                onAudio = { group, index -> player.switchAudio(group, index) },
                onDelay = { picked ->
                    delayUs = picked
                    delayProcessor.delayUs = picked
                    settingsRepository.setPlayerDelayUs(picked)
                    player.seekTo(player.currentPosition)
                },
                onBrightness = {
                    brightness = it
                    settingsRepository.setPlayerBrightness(it)
                },
                onAutoNext = {
                    autoNext = it
                    settingsRepository.setPlayerAutoNext(it)
                },
                onUnderCamera = {
                    underCamera = it
                    settingsRepository.setPlayerUnderCamera(it)
                },
                onShowLogo = settingsRepository::setPlayerLogo,
                onHdr = {
                    hdr = it
                    qualityPinned = false
                    settingsRepository.setPlayerHdr(it)
                },
                onVideoPinned = { qualityPinned = it },
            )
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun ExoPlayer.seekBy(deltaMs: Long) {
    val now = currentPosition.coerceAtLeast(0L)
    val length = duration
    val raw = now + deltaMs
    val target = when {
        raw < 0L -> 0L
        length > now && raw > length -> length
        else -> raw
    }
    // CLOSEST_SYNC snaps a short forward jump back to the previous keyframe
    // when the next one is not in the buffer yet. Exact keeps the +10s.
    setSeekParameters(SeekParameters.EXACT)
    seekTo(target)
    setSeekParameters(SeekParameters.CLOSEST_SYNC)
}

@OptIn(UnstableApi::class)
private fun ExoPlayer.switchAudio(group: Tracks.Group, index: Int) {
    if (group.isTrackSelected(index)) return
    val at = currentPosition
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(index)))
        .build()
    seekTo(at)
}

private fun String.asCodecCeiling(): CodecCeiling = when (this) {
    "av1" -> CodecCeiling.Av1
    "vp9" -> CodecCeiling.Vp9
    "h264" -> CodecCeiling.H264
    else -> CodecCeiling.Auto
}

/** На ТВ Auto открывает VP9: его играет libvpx, как tvVp9LibvpxOnly у Lift. */
private fun CodecCeiling.tvSafe(television: Boolean): CodecCeiling =
    if (television && this == CodecCeiling.Auto) CodecCeiling.Vp9 else this

/** Чип не открывает VP9. AV1, H.264 и HEVC остаются его декодерами. */
@OptIn(UnstableApi::class)
private val TvVp9Codecs = MediaCodecSelector { mime, secure, tunneling ->
    if (mime == MimeTypes.VIDEO_VP9) {
        emptyList()
    } else {
        MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
    }
}

private fun WatchManifest.ceilingKey(): String = when (codec) {
    WatchCodec.Av1 -> "av1"
    WatchCodec.Vp9 -> "vp9"
    else -> "h264"
}

private fun Activity.displaySupportsHdr(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    return runCatching {
        val display = display ?: return false
        display.supportedModes.any { it.supportedHdrTypes?.isNotEmpty() == true }
    }.getOrDefault(false)
}

@OptIn(UnstableApi::class)
private fun Format.isHdr(): Boolean {
    val transfer = colorInfo?.colorTransfer ?: Format.NO_VALUE
    if (transfer == C.COLOR_TRANSFER_ST2084 || transfer == C.COLOR_TRANSFER_HLG) return true
    if (sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) return true
    val codec = codecs ?: return false
    return codec.startsWith("dvh1") || codec.startsWith("dvhe") || codec.startsWith("dav1")
}

private data class VideoPick(val group: Tracks.Group, val indices: List<Int>)

@OptIn(UnstableApi::class)
private fun Tracks.pickVideo(preferHdr: Boolean, displayHdr: Boolean): VideoPick? {
    data class Item(
        val group: Tracks.Group,
        val index: Int,
        val hdr: Boolean,
        val withinCaps: Boolean,
        val pixels: Int,
        val bitrate: Int,
    )
    val items = ArrayList<Item>()
    groups.forEach { group ->
        if (group.type != C.TRACK_TYPE_VIDEO) return@forEach
        for (index in 0 until group.length) {
            if (!group.isTrackSupported(index, true)) continue
            val format = group.getTrackFormat(index)
            val hdr = format.isHdr()
            items += Item(
                group = group,
                index = index,
                hdr = hdr,
                withinCaps = group.isTrackSupported(index),
                pixels = format.width.coerceAtLeast(0) * format.height.coerceAtLeast(0),
                bitrate = format.bitrate.coerceAtLeast(0),
            )
        }
    }
    if (items.isEmpty()) return null
    val wanted = items.filter { item ->
        item.hdr == preferHdr && (item.withinCaps || (preferHdr && displayHdr && item.hdr))
    }
    val pool = wanted.ifEmpty { items.filter { it.withinCaps }.ifEmpty { items } }
    val best = pool.maxWith(compareBy(Item::withinCaps, Item::pixels, Item::bitrate))
    val indices = pool.filter { it.group == best.group }.map { it.index }.sorted()
    return VideoPick(best.group, indices)
}

@OptIn(UnstableApi::class)
private fun ExoPlayer.preferVideoRange(preferHdr: Boolean, displayHdr: Boolean) {
    val picked = currentTracks.pickVideo(preferHdr, displayHdr) ?: return
    val supported = (0 until picked.group.length).filter { picked.group.isTrackSupported(it, true) }
    val otherVideo = currentTracks.groups.any { group ->
        group !== picked.group &&
            group.type == C.TRACK_TYPE_VIDEO &&
            (0 until group.length).any { group.isTrackSupported(it, true) }
    }
    val desired = if (otherVideo || picked.indices.toSet() != supported.toSet()) picked.indices else emptyList()
    val videoGroups = currentTracks.groups
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .map { it.mediaTrackGroup }
        .toSet()
    val videoOverrides = trackSelectionParameters.overrides.filterKeys { it in videoGroups }
    val same = if (desired.isEmpty()) {
        videoOverrides.isEmpty()
    } else {
        videoOverrides.size == 1 &&
            videoOverrides[picked.group.mediaTrackGroup]?.trackIndices?.sorted() == desired
    }
    if (same) return
    val builder = trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
    if (desired.isNotEmpty()) {
        builder.setOverrideForType(TrackSelectionOverride(picked.group.mediaTrackGroup, desired))
    }
    trackSelectionParameters = builder.build()
}

private fun Context.hostActivity(): ComponentActivity {
    var current = this
    while (current is ContextWrapper) {
        if (current is ComponentActivity) return current
        current = current.baseContext
    }
    error("no activity")
}

private fun View.hostWindow(activity: Activity): Window {
    var node = parent
    while (node != null) {
        if (node is DialogWindowProvider) return node.window
        node = node.parent
    }
    return activity.window
}

private fun Activity.enterPip() {
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .build()
    runCatching { enterPictureInPictureMode(params) }
}

@Composable
private fun TopBar(
    title: String,
    logoUrl: String?,
    showLogo: Boolean,
    episode: WatchEpisode?,
    backFocus: FocusRequester? = null,
    lockFocus: FocusRequester? = null,
    pipFocus: FocusRequester? = null,
    settingsFocus: FocusRequester? = null,
    backLit: Boolean = false,
    lockLit: Boolean = false,
    pipLit: Boolean = false,
    settingsLit: Boolean = false,
    onBack: () -> Unit,
    onLock: () -> Unit,
    onPip: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .playerTarget(backFocus)
                .padLit(backLit)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack,
                )
                .tvRing(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ShellIcons.back,
                contentDescription = stringResource(R.string.player_exit),
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            TitleMark(title = title, logoUrl = logoUrl, showLogo = showLogo)
            if (episode != null) {
                Text(
                    text = stringResource(R.string.player_episode, episode.season, episode.episode),
                    color = Color.White.copy(alpha = 0.87f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PlayerGlyph(R.drawable.ic_player_unlock, stringResource(R.string.player_lock), Modifier.size(44.dp), onLock, lockFocus, lockLit)
        PlayerGlyph(R.drawable.ic_player_pip, stringResource(R.string.player_pip), Modifier.size(44.dp), onPip, pipFocus, pipLit)
        PlayerGlyph(R.drawable.ic_player_settings, stringResource(R.string.player_settings), Modifier.size(44.dp), onSettings, settingsFocus, settingsLit)
    }
}

@Composable
private fun CenterControls(
    haze: HazeState,
    playing: Boolean,
    hasEpisodes: Boolean,
    playFocus: FocusRequester,
    rewindFocus: FocusRequester? = null,
    prevFocus: FocusRequester? = null,
    nextFocus: FocusRequester? = null,
    forwardFocus: FocusRequester? = null,
    rewindLit: Boolean = false,
    prevLit: Boolean = false,
    playLit: Boolean = false,
    nextLit: Boolean = false,
    forwardLit: Boolean = false,
    onRewind: () -> Unit,
    onPrevious: () -> Unit,
    onPlay: () -> Unit,
    onNext: () -> Unit,
    onForward: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        SeekButton(rewind = true, onClick = onRewind, focus = rewindFocus, lit = rewindLit)
        if (hasEpisodes) {
            BareControl(
                modifier = Modifier.padding(start = 8.dp).size(48.dp),
                focus = prevFocus,
                lit = prevLit,
                onClick = onPrevious,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_prev),
                    contentDescription = stringResource(R.string.player_episode_prev),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        GlassCircle(
            haze = haze,
            modifier = Modifier.padding(horizontal = 14.dp).size(70.dp),
            focus = playFocus,
            lit = playLit,
            onClick = onPlay,
        ) {
            if (playing) {
                Icon(
                    imageVector = Pause,
                    contentDescription = stringResource(R.string.player_play_pause),
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.player_play_pause),
                    tint = Color.White,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        if (hasEpisodes) {
            BareControl(
                modifier = Modifier.padding(end = 8.dp).size(48.dp),
                focus = nextFocus,
                lit = nextLit,
                onClick = onNext,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_next),
                    contentDescription = stringResource(R.string.player_episode_next),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        SeekButton(rewind = false, onClick = onForward, focus = forwardFocus, lit = forwardLit)
    }
}

private val Pause: ImageVector = ImageVector.Builder(
    name = "Pause",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(8f, 19f)
        curveTo(9.1f, 19f, 10f, 18.1f, 10f, 17f)
        verticalLineTo(7f)
        curveTo(10f, 5.9f, 9.1f, 5f, 8f, 5f)
        reflectiveCurveTo(6f, 5.9f, 6f, 7f)
        verticalLineTo(17f)
        curveTo(6f, 18.1f, 6.9f, 19f, 8f, 19f)
        close()
        moveTo(16f, 5f)
        curveTo(14.9f, 5f, 14f, 5.9f, 14f, 7f)
        verticalLineTo(17f)
        curveTo(14f, 18.1f, 14.9f, 19f, 16f, 19f)
        reflectiveCurveTo(18f, 18.1f, 18f, 17f)
        verticalLineTo(7f)
        curveTo(18f, 5.9f, 17.1f, 5f, 16f, 5f)
        close()
    }
}.build()

@Composable
private fun GlassCircle(
    haze: HazeState,
    modifier: Modifier,
    focus: FocusRequester? = null,
    lit: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val glass = if (LocalTelevision.current) {
        Modifier.background(Color.White.copy(alpha = if (lit) 0.22f else 0.14f))
    } else {
        Modifier.hazeEffect(
            state = haze,
            style = HazeDefaults.style(
                backgroundColor = Color.White.copy(alpha = 0.14f),
                tint = HazeTint(Color.White.copy(alpha = 0.24f)),
                blurRadius = 24.dp,
                noiseFactor = 0.16f,
            ),
        )
    }
    Box(
        modifier
            .clip(CircleShape)
            .then(glass)
            .background(if (lit) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .border(0.6.dp, Color.White.copy(alpha = if (lit) 0.9f else 0.42f), CircleShape)
            .playerTarget(focus)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .tvRing(),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun BareControl(
    modifier: Modifier,
    focus: FocusRequester? = null,
    lit: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(CircleShape)
            .playerTarget(focus)
            .padLit(lit)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .tvRing(),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SeekButton(rewind: Boolean, onClick: () -> Unit, focus: FocusRequester? = null, lit: Boolean = false) {
    BareControl(modifier = Modifier.size(54.dp), focus = focus, lit = lit, onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_player_seek),
            contentDescription = stringResource(if (rewind) R.string.player_rewind else R.string.player_forward),
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer { if (rewind) rotationY = 180f },
        )
        Text(
            text = "10",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun TitleMark(title: String, logoUrl: String?, showLogo: Boolean) {
    var failed by remember(logoUrl) { mutableStateOf(logoUrl.isNullOrBlank()) }
    if (showLogo && !failed) {
        AsyncImage(
            model = logoUrl,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onError = { failed = true },
            modifier = Modifier.height(18.dp).widthIn(max = 112.dp),
        )
    } else {
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BottomBar(
    position: Long,
    duration: Long,
    hasEpisodes: Boolean,
    caption: TrackCaption,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onQuality: () -> Unit,
    onAudio: () -> Unit,
    onEpisodes: () -> Unit,
    onSubtitles: () -> Unit,
    qualityFocus: FocusRequester? = null,
    audioFocus: FocusRequester? = null,
    episodesFocus: FocusRequester? = null,
    subsFocus: FocusRequester? = null,
    qualityLit: Boolean = false,
    audioLit: Boolean = false,
    episodesLit: Boolean = false,
    subsLit: Boolean = false,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeText(position)
            SeekBar(
                position = position,
                duration = duration,
                onScrub = onScrub,
                onScrubFinished = onScrubFinished,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            TimeText(duration)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Action(
                R.drawable.ic_player_quality,
                caption.quality ?: stringResource(R.string.player_quality_auto),
                onQuality,
                qualityFocus,
                qualityLit,
            )
            Action(
                R.drawable.ic_player_audio,
                caption.audio ?: stringResource(R.string.player_audio),
                onAudio,
                audioFocus,
                audioLit,
            )
            if (hasEpisodes) {
                Action(
                    R.drawable.ic_player_episodes,
                    stringResource(R.string.player_episodes),
                    onEpisodes,
                    episodesFocus,
                    episodesLit,
                )
            }
            Action(
                R.drawable.ic_player_subs,
                caption.subtitles ?: stringResource(R.string.player_subtitles),
                onSubtitles,
                subsFocus,
                subsLit,
            )
        }
    }
}

@Composable
private fun Action(
    icon: Int,
    label: String,
    onClick: () -> Unit,
    focus: FocusRequester? = null,
    lit: Boolean = false,
) {
    Row(
        modifier = Modifier
            .widthIn(max = 148.dp)
            .clip(RoundedCornerShape(12.dp))
            .playerTarget(focus)
            .padLit(lit, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .tvRing()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painter = painterResource(icon), contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun SeekBar(
    position: Long,
    duration: Long,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier
            .height(28.dp)
            .pointerInput(duration) {
                if (duration <= 0L) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun at(x: Float): Long {
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        return (x / width * duration).toLong().coerceIn(0L, duration)
                    }
                    onScrub(at(down.position.x))
                    drag(down.id) { change ->
                        onScrub(at(change.position.x))
                        change.consume()
                    }
                    onScrubFinished()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumb = 14.dp
        val travel = (maxWidth - thumb).coerceAtLeast(0.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.35f)),
        )
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White),
        )
        Box(
            Modifier
                .offset(x = travel * fraction)
                .size(thumb)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
private fun TimeText(ms: Long) {
    Text(text = formatPlayerTime(ms), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

private enum class Pad {
    Back, Lock, Pip, Settings,
    Rewind, Prev, Play, Next, Forward,
    Quality, Audio, Episodes, Subs,
}

private fun Modifier.playerTarget(focus: FocusRequester?): Modifier =
    if (focus == null) this else this.focusRequester(focus)

private fun Modifier.padLit(on: Boolean, shape: Shape = CircleShape): Modifier =
    background(if (on) Color.White.copy(alpha = 0.16f) else Color.Transparent, shape)

@Composable
private fun PlayerGlyph(
    icon: Int,
    description: String,
    modifier: Modifier,
    onClick: () -> Unit,
    focus: FocusRequester? = null,
    lit: Boolean = false,
) {
    Box(
        modifier
            .clip(CircleShape)
            .playerTarget(focus)
            .padLit(lit)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .tvRing(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painter = painterResource(icon), contentDescription = description, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

private fun WatchStream.sameSource(other: WatchStream): Boolean {
    val left = listOfNotNull(url, alternateUrl)
    val right = listOfNotNull(other.url, other.alternateUrl)
    return left.any { it in right }
}

private class BarsCrop {
    var crop: FrameCrop? = null
}

private fun View.resetPictureScale() {
    scaleX = 1f
    scaleY = 1f
    translationX = 0f
    translationY = 0f
}

@OptIn(UnstableApi::class)
private fun PlayerView.applyBars(crop: FrameCrop?) {
    post {
        val surface = videoSurfaceView ?: return@post
        (surface.parent as? ViewGroup)?.clipChildren = true
        clipChildren = true
        if (crop == null || width <= 0 || height <= 0 || surface.width <= 0 || surface.height <= 0) {
            surface.resetPictureScale()
            return@post
        }
        val contentW = crop.activeWidth.toFloat() / crop.width * surface.width
        val contentH = crop.activeHeight.toFloat() / crop.height * surface.height
        if (contentW <= 0f || contentH <= 0f) {
            surface.resetPictureScale()
            return@post
        }
        val scale = maxOf(width / contentW, height / contentH).coerceAtLeast(1f)
        val centerX = (crop.activeX + crop.activeWidth / 2f) / crop.width * surface.width
        val centerY = (crop.activeY + crop.activeHeight / 2f) / crop.height * surface.height
        surface.pivotX = width / 2f
        surface.pivotY = height / 2f
        surface.scaleX = scale
        surface.scaleY = scale
        surface.translationX = width / 2f - (surface.left + centerX)
        surface.translationY = height / 2f - (surface.top + centerY)
    }
}

private fun formatPlayerTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

@OptIn(UnstableApi::class)
private fun WatchStream.toMediaItem(): MediaItem {
    val mime = if (kind == WatchKind.Hls) MimeTypes.APPLICATION_M3U8 else MimeTypes.APPLICATION_MPD
    val subtitles = subtitles.map { sub ->
        MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(sub.url))
            .setMimeType(MimeTypes.TEXT_VTT)
            .setLabel(sub.name)
            .setLanguage("ru")
            .build()
    }
    return MediaItem.Builder()
        .setUri(url)
        .setMimeType(mime)
        .setSubtitleConfigurations(subtitles)
        .build()
}
