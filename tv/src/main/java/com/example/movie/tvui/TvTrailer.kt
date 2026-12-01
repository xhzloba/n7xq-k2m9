package com.example.movie.tvui

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.net.Uri
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.example.movie.data.player.LIFT_USER_AGENT
import com.example.movie.presentation.palette.PosterWash
import kotlin.math.hypot
import kotlin.math.max

/**
 * Трейлер на SurfaceView: кадры идут мимо Compose.
 * Раньше TextureView каждый кадр инвалидировал окно и пересобирал hardware-слой
 * с четырьмя DST_IN на размер панели. Эмулятор это вытягивает, телевизор — нет.
 * Кромка — статичная вуаль цвета фона, в кадр видео она не входит.
 */
@Composable
internal fun TvFadedTrailer(
    url: String,
    audio: String?,
    referer: String?,
    wash: PosterWash,
    modifier: Modifier = Modifier,
    onReady: () -> Unit,
    onFailed: () -> Unit,
) {
    val failed by rememberUpdatedState(onFailed)
    val ready by rememberUpdatedState(onReady)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            trailerHost(
                context = context,
                url = url,
                audio = audio,
                referer = referer,
                onReady = { ready() },
                onFailed = { failed() },
            )
        },
        update = { host ->
            val scrim = host.getChildAt(1) as? TrailerScrim ?: return@AndroidView
            scrim.setWash(wash)
            scrim.syncWindow()
        },
        onRelease = { host -> host.releaseTrailer() },
    )
}

private fun trailerHost(
    context: android.content.Context,
    url: String,
    audio: String?,
    referer: String?,
    onReady: () -> Unit,
    onFailed: () -> Unit,
): FrameLayout {
    val host = FrameLayout(context)
    host.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    host.isFocusable = false
    val surface = SurfaceView(context).apply {
        isFocusable = false
        holder.setFormat(PixelFormat.OPAQUE)
    }
    val scrim = TrailerScrim(context)
    val progress = ProgressBar(context).apply {
        isIndeterminate = true
        indeterminateTintList = ColorStateList.valueOf(android.graphics.Color.WHITE)
        isFocusable = false
    }
    val fill = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
    )
    val spinner = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    host.addView(surface, fill)
    host.addView(scrim, FrameLayout.LayoutParams(fill))
    host.addView(progress, FrameLayout.LayoutParams(spinner, spinner, Gravity.CENTER))
    if (url.isBlank()) {
        host.post { onFailed() }
        return host
    }
    val http = DefaultHttpDataSource.Factory()
        .setUserAgent(LIFT_USER_AGENT)
        .setDefaultRequestProperties(trailerHeaders(referer))
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(12_000)
        .setReadTimeoutMs(15_000)
    val video = context.trailerPlayer(http, picture = true)
    val soundtrack = if (audio.isNullOrBlank()) null else context.trailerPlayer(http, picture = false)
    val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        scrim.syncWindow()
    }
    host.addOnLayoutChangeListener(layout)
    val slot = TrailerSlot(video, soundtrack, surface, layout)
    host.tag = slot
    video.addListener(object : Player.Listener {
        override fun onRenderedFirstFrame() {
            if (slot.closed || slot.readySent) return
            slot.readySent = true
            progress.visibility = View.GONE
            soundtrack?.play()
            onReady()
        }

        override fun onPlayerError(error: PlaybackException) {
            if (slot.closed || slot.failedSent) return
            slot.failedSent = true
            onFailed()
        }
    })
    soundtrack?.addListener(object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            if (slot.closed) return
            soundtrack.playWhenReady = false
        }
    })
    val opened = runCatching {
        video.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        video.setVideoSurfaceHolder(surface.holder)
        video.setMediaItem(MediaItem.fromUri(url))
        video.prepare()
        video.play()
        if (soundtrack != null && audio != null) {
            soundtrack.setMediaItem(MediaItem.fromUri(audio))
            soundtrack.playWhenReady = false
            soundtrack.prepare()
        }
    }
    if (opened.isFailure) {
        slot.failedSent = true
        host.releaseTrailer()
        host.post { onFailed() }
    }
    return host
}

private fun FrameLayout.releaseTrailer() {
    val slot = tag as? TrailerSlot ?: return
    slot.closed = true
    tag = null
    removeOnLayoutChangeListener(slot.layout)
    runCatching { slot.video.clearVideoSurfaceHolder(slot.surface.holder) }
    runCatching { slot.video.release() }
    runCatching { slot.soundtrack?.release() }
    (getChildAt(1) as? TrailerScrim)?.release()
}

private class TrailerSlot(
    val video: ExoPlayer,
    val soundtrack: ExoPlayer?,
    val surface: SurfaceView,
    val layout: View.OnLayoutChangeListener,
) {
    var closed = false
    var readySent = false
    var failedSent = false
}

private fun android.content.Context.trailerPlayer(
    http: DefaultHttpDataSource.Factory,
    picture: Boolean,
): ExoPlayer {
    val selector = DefaultTrackSelector(this).apply {
        parameters = buildUponParameters()
            .setMaxVideoSize(1280, 720)
            .setExceedRendererCapabilitiesIfNecessary(true)
            .setExceedVideoConstraintsIfNecessary(true)
            .clearViewportSizeConstraints()
            .setTunnelingEnabled(false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !picture)
            .build()
    }
    val renderers = DefaultRenderersFactory(this).apply {
        setEnableDecoderFallback(true)
        forceDisableMediaCodecAsynchronousQueueing()
        setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
    }
    val load = DefaultLoadControl.Builder()
        .setBufferDurationsMs(20_000, 50_000, 2_000, 4_000)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()
    return ExoPlayer.Builder(this, renderers)
        .setTrackSelector(selector)
        .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
        .setLoadControl(load)
        .build()
        .apply {
            videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                picture,
            )
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
        }
}

private fun trailerHeaders(referer: String?): Map<String, String> {
    val origin = referer?.let(Uri::parse) ?: return emptyMap()
    if (origin.host == null) return emptyMap()
    return mapOf("Referer" to "${origin.scheme}://${origin.host}/")
}

private class TrailerScrim(context: android.content.Context) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()
    private var bitmap: Bitmap? = null
    private var pixels: IntArray? = null
    private var originX = 0
    private var originY = 0
    private var screenW = 0
    private var screenH = 0
    private var topLeft = Color(0xFF101014).toArgb()
    private var topRight = topLeft
    private var bottomRight = topLeft
    private var bottomLeft = topLeft

    init {
        isFocusable = false
        setWillNotDraw(false)
    }

    fun setWash(wash: PosterWash) {
        val nextLeft = wash.topLeft.toArgb()
        val nextRight = wash.topRight.toArgb()
        val nextBottomRight = wash.bottomRight.toArgb()
        val nextBottomLeft = wash.bottomLeft.toArgb()
        if (nextLeft.coarse() == topLeft.coarse() &&
            nextRight.coarse() == topRight.coarse() &&
            nextBottomRight.coarse() == bottomRight.coarse() &&
            nextBottomLeft.coarse() == bottomLeft.coarse()
        ) {
            return
        }
        topLeft = nextLeft
        topRight = nextRight
        bottomRight = nextBottomRight
        bottomLeft = nextBottomLeft
        dropFrame()
        invalidate()
    }

    fun syncWindow() {
        if (!isAttachedToWindow) return
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val metrics = resources.displayMetrics
        if (loc[0] == originX && loc[1] == originY && metrics.widthPixels == screenW && metrics.heightPixels == screenH) {
            return
        }
        originX = loc[0]
        originY = loc[1]
        screenW = metrics.widthPixels
        screenH = metrics.heightPixels
        dropFrame()
        invalidate()
    }

    fun release() = dropFrame()

    private fun dropFrame() {
        val frame = bitmap ?: return
        bitmap = null
        if (!frame.isRecycled) frame.recycle()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        dropFrame()
        syncWindow()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val viewW = width
        val viewH = height
        if (viewW <= 0 || viewH <= 0 || screenW <= 0 || screenH <= 0) return
        val frame = mask(viewW, viewH)
        dst.set(0f, 0f, viewW.toFloat(), viewH.toFloat())
        canvas.drawBitmap(frame, null, dst, paint)
    }

    private fun mask(viewW: Int, viewH: Int): Bitmap {
        val bw = 480
        val bh = (bw.toFloat() * viewH / viewW).toInt().coerceIn(1, 480)
        val cached = bitmap
        if (cached != null && !cached.isRecycled && cached.width == bw && cached.height == bh) return cached
        cached?.takeIf { !it.isRecycled }?.recycle()
        val frame = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val buffer = pixels?.takeIf { it.size == bw * bh } ?: IntArray(bw * bh).also { pixels = it }
        val colors = intArrayOf(topLeft, topRight, bottomRight, bottomLeft)
        val viewWf = viewW.toFloat()
        val viewHf = viewH.toFloat()
        val screenWf = screenW.toFloat()
        val screenHf = screenH.toFloat()
        var index = 0
        for (y in 0 until bh) {
            val vy = (y + 0.5f) / bh
            val sy = originY + vy * viewHf
            for (x in 0 until bw) {
                val vx = (x + 0.5f) / bw
                val sx = originX + vx * viewWf
                val keep = keepAlpha(vx, vy, viewWf, viewHf)
                val wash = washArgb(sx, sy, screenWf, screenHf, colors)
                val alpha = ((1f - keep) * 255f).toInt().coerceIn(0, 255)
                buffer[index++] = (alpha shl 24) or (wash and 0x00FFFFFF)
            }
        }
        frame.setPixels(buffer, 0, bw, 0, 0, bw, bh)
        bitmap = frame
        return frame
    }
}

private fun Int.coarse(): Int {
    val alpha = (this ushr 24) and 0xF8
    val red = (this ushr 16) and 0xF8
    val green = (this ushr 8) and 0xF8
    val blue = this and 0xF8
    return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
}

private fun keepAlpha(vx: Float, vy: Float, viewW: Float, viewH: Float): Float {
    val dx = (vx - 1f) * viewW
    val dy = vy * viewH
    val radial = hypot(dx.toDouble(), dy.toDouble()).toFloat() / (viewH * 0.78f)
    return (ramp(vx, LeftStops, LeftKeep) *
        ramp(vy, VerticalStops, VerticalKeep) *
        ramp(radial, RadialStops, RadialKeep) *
        ramp(vx, RightStops, RightKeep)).coerceIn(0f, 1f)
}

private fun ramp(t: Float, stops: FloatArray, values: FloatArray): Float {
    if (t <= stops[0]) return values[0]
    for (index in 1 until stops.size) {
        if (t <= stops[index]) {
            val span = stops[index] - stops[index - 1]
            val fraction = if (span <= 0f) 0f else (t - stops[index - 1]) / span
            return values[index - 1] + (values[index] - values[index - 1]) * fraction
        }
    }
    return values[values.lastIndex]
}

private fun washArgb(sx: Float, sy: Float, screenW: Float, screenH: Float, colors: IntArray): Int {
    val side = max(screenW, screenH)
    val preX = sx * side / screenW
    val preY = sy * side / screenH
    val reach = side * 0.9f
    var red = 0f
    var green = 0f
    var blue = 0f
    fun over(cx: Float, cy: Float, argb: Int) {
        val distance = hypot((preX - cx).toDouble(), (preY - cy).toDouble()).toFloat() / reach
        val src = when {
            distance >= 1f -> 0f
            distance <= 1f / 6f -> 1f
            else -> (1f - distance) / (5f / 6f)
        }
        if (src <= 0.001f) return
        val cover = src * ((argb ushr 24) and 0xFF) / 255f
        if (cover <= 0.001f) return
        val keep = 1f - cover
        red = ((argb shr 16) and 0xFF) / 255f * cover + red * keep
        green = ((argb shr 8) and 0xFF) / 255f * cover + green * keep
        blue = (argb and 0xFF) / 255f * cover + blue * keep
    }
    over(side, side, colors[2])
    over(0f, side, colors[3])
    over(side, 0f, colors[1])
    over(0f, 0f, colors[0])
    return (red * 255f).toInt().coerceIn(0, 255) shl 16 or
        ((green * 255f).toInt().coerceIn(0, 255) shl 8) or
        (blue * 255f).toInt().coerceIn(0, 255)
}

private val LeftStops = floatArrayOf(0f, 0.10f, 0.22f, 0.34f, 0.46f, 0.58f, 0.68f, 1f)
private val LeftKeep = floatArrayOf(0f, 0x0F / 255f, 0x33 / 255f, 0x6B / 255f, 0xAD / 255f, 0xE0 / 255f, 1f, 1f)
private val VerticalStops = floatArrayOf(0f, 0.44f, 0.66f, 0.86f, 1f)
private val VerticalKeep = floatArrayOf(1f, 1f, 0x66 / 255f, 0x14 / 255f, 0f)
private val RadialStops = floatArrayOf(0f, 0.16f, 0.38f, 0.58f, 1f)
private val RadialKeep = floatArrayOf(0f, 0x33 / 255f, 0x9E / 255f, 1f, 1f)
private val RightStops = floatArrayOf(0f, 0.74f, 0.86f, 0.94f, 1f)
private val RightKeep = floatArrayOf(1f, 1f, 0x80 / 255f, 0x29 / 255f, 0f)
