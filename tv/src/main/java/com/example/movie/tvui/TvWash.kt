package com.example.movie.tvui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.example.movie.presentation.detail.drawPlexWash
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.example.movie.domain.model.Movie
import com.example.movie.presentation.palette.PosterWash
import com.example.movie.presentation.palette.plexWash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class TvBackdrop {
    var wash by mutableStateOf(
        PosterWash(
            topLeft = Color(0xFF101014),
            topRight = Color(0xFF101014),
            bottomRight = Color(0xFF101014),
            bottomLeft = Color(0xFF101014),
        ),
    )

    /** Фильм, для которого `settled` уже посчитан. Анимация на экране может ещё не доехать. */
    var washFor: String? = null
    var settled: PosterWash? = null

    var posterMotion: TvWashMotion? = null

    /** Цвет постера в полном списке. Деталка стартует с него и доезжает до кадра. */
    val posterHold: PosterWash?
        get() = posterMotion?.let { Snapshot.withoutReadObservation { it.snapshot() } }

    /** Цвет, который деталка уже рисует. Следующий фильм в стеке стартует с него, не с главной. */
    var shown: PosterWash? = null
}

internal class TvWashMotion(
    start: PosterWash = PosterWash(
        topLeft = Color(0xFF101014),
        topRight = Color(0xFF101014),
        bottomRight = Color(0xFF101014),
        bottomLeft = Color(0xFF101014),
    ),
) {
    val topLeft = Animatable(start.topLeft)
    val topRight = Animatable(start.topRight)
    val bottomRight = Animatable(start.bottomRight)
    val bottomLeft = Animatable(start.bottomLeft)

    @Composable
    fun current(): PosterWash = PosterWash(
        topLeft = topLeft.value,
        topRight = topRight.value,
        bottomRight = bottomRight.value,
        bottomLeft = bottomLeft.value,
    )

    fun snapshot(): PosterWash = PosterWash(
        topLeft = topLeft.value,
        topRight = topRight.value,
        bottomRight = bottomRight.value,
        bottomLeft = bottomLeft.value,
    )

    suspend fun glide(wash: PosterWash, ms: Int = 680, easing: Easing = FastOutSlowInEasing) {
        val spec = tween<Color>(ms, easing = easing)
        coroutineScope {
            launch { topLeft.animateTo(wash.topLeft, spec) }
            launch { topRight.animateTo(wash.topRight, spec) }
            launch { bottomRight.animateTo(wash.bottomRight, spec) }
            launch { bottomLeft.animateTo(wash.bottomLeft, spec) }
        }
    }

    suspend fun snap(wash: PosterWash) {
        coroutineScope {
            launch { topLeft.snapTo(wash.topLeft) }
            launch { topRight.snapTo(wash.topRight) }
            launch { bottomRight.snapTo(wash.bottomRight) }
            launch { bottomLeft.snapTo(wash.bottomLeft) }
        }
    }

    fun holds(wash: PosterWash): Boolean =
        topLeft.value == wash.topLeft &&
            topRight.value == wash.topRight &&
            bottomRight.value == wash.bottomRight &&
            bottomLeft.value == wash.bottomLeft
}

private const val WashBufferWidth = 640

private val tmdbSize = Regex("/t/p/(?:original|w\\d+)/")

/** null оставляет адрес как пришёл. Главная передаёт w1280. */
private fun String.tmdbSized(size: String?): String {
    if (size == null) return this
    return replace(tmdbSize, "/t/p/$size/")
}

/** Тот же `drawPlexWash` в буфере 640px. Слой растягивается на экран, 4K кадр не считается. */
@Composable
internal fun TvWashFill(
    wash: PosterWash,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    intensity: Float = 1f,
    alphaOf: (() -> Float)? = null,
) {
    Box(
        modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val fullW = constraints.maxWidth
                val fullH = constraints.maxHeight
                if (fullW <= 0 || fullH <= 0) {
                    layout(0, 0) {}
                } else {
                    val bufferW = WashBufferWidth.coerceAtMost(fullW)
                    val bufferH = (bufferW.toFloat() * fullH / fullW).toInt().coerceIn(1, fullH)
                    val placeable = measurable.measure(Constraints.fixed(bufferW, bufferH))
                    layout(fullW, fullH) {
                        placeable.placeWithLayer(0, 0) {
                            scaleX = fullW / bufferW.toFloat()
                            scaleY = fullH / bufferH.toFloat()
                            transformOrigin = TransformOrigin(0f, 0f)
                            this.alpha = alphaOf?.invoke() ?: alpha
                            compositingStrategy = CompositingStrategy.Offscreen
                            clip = false
                        }
                    }
                }
            }
            .drawBehind { drawPlexWash(wash, 1f, intensity) },
    )
}

@Composable
internal fun TvMotionWash(motion: TvWashMotion, intensity: Float = 1f) {
    TvWashFill(motion.current(), intensity = intensity)
}

@Composable
internal fun TvBackdropWash(
    backdrop: TvBackdrop,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    TvWashFill(backdrop.wash, modifier, alphaOf = alpha)
}

internal fun Movie.washSource(fromBackdrop: Boolean): String? = if (fromBackdrop) {
    backdropUrl?.takeIf { it.isNotBlank() } ?: posterUrl?.takeIf { it.isNotBlank() }
} else {
    posterUrl?.takeIf { it.isNotBlank() } ?: backdropUrl?.takeIf { it.isNotBlank() }
}

/** UltraPlex тем же `plexWash`, что на мобилке. По кадру — backdrop, без него постер. Выключено — постер. */
internal suspend fun Movie.extractTvWash(context: Context, fromBackdrop: Boolean): PosterWash? {
    val url = washSource(fromBackdrop) ?: return null
    val asFrame = fromBackdrop && url == backdropUrl
    val primary = context.tvWashOf(url, frame = asFrame, tmdb = if (asFrame) "w1280" else null)
    if (primary != null) return primary
    val other = if (fromBackdrop) {
        posterUrl?.takeIf { it.isNotBlank() && it != url }
    } else {
        backdropUrl?.takeIf { it.isNotBlank() && it != url }
    } ?: return null
    return context.tvWashOf(other, frame = false)
}

internal suspend fun Context.tvWashOf(
    url: String,
    frame: Boolean,
    tmdb: String? = null,
): PosterWash? {
    val sample = if (frame) url.tmdbSized(tmdb) else url
    val result = imageLoader.execute(
        ImageRequest.Builder(this)
            .data(sample)
            .allowHardware(false)
            .size(if (frame) 480 else 160, if (frame) 270 else 240)
            .scale(Scale.FIT)
            .build(),
    )
    val source = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return null
    val bitmap = if (source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    } else {
        source
    }
    val wash = withContext(Dispatchers.Default) { bitmap.plexWash() }
    if (bitmap !== source) bitmap.recycle()
    return wash
}
