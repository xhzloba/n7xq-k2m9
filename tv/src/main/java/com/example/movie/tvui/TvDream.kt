package com.example.movie.tvui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.service.dreams.DreamService
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil.imageLoader
import coil.request.SuccessResult
import com.example.movie.MovieApplication
import com.example.movie.di.AppContainer
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.CatalogQuery
import com.example.movie.domain.model.Movie
import com.example.movie.domain.model.toMovie
import com.example.movie.presentation.palette.PosterWash
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.presentation.tv.LocalTelevision
import com.example.movie.ui.theme.MovieTheme
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Системная заставка: кадры фильмов на ultrablur, как герой главной. */
class TvDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            showScreen()
        } catch (error: Exception) {
            android.util.Log.w("TvDream", "dream failed", error)
            finish()
        }
    }

    private fun showScreen() {
        isInteractive = false
        isFullscreen = true
        val container = (application as MovieApplication).container
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@TvDreamService)
            setViewTreeSavedStateRegistryOwner(this@TvDreamService)
            setContent {
                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    LocalUserSettings provides container.userSettings,
                    LocalTelevision provides true,
                ) {
                    MovieTheme { TvDreamScreen(container) }
                }
            }
        }
        setContentView(view)
        window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

/**
 * Вкл/выкл заставки — состояние самого компонента: выключенная пропадает из системного списка заставок.
 * Где заставок приложений нет (часть Google TV, урезанные прошивки), переключатель ничего не трогает.
 */
internal object TvDreamSwitch {
    fun supported(): Boolean = runCatching {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("config_dreamsSupported", "bool", "android")
        id == 0 || res.getBoolean(id)
    }.getOrDefault(false)

    fun enabled(context: Context): Boolean = runCatching {
        context.packageManager.getComponentEnabledSetting(component(context)) !=
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }.getOrDefault(true)

    fun set(context: Context, on: Boolean): Boolean = runCatching {
        context.packageManager.setComponentEnabledSetting(
            component(context),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        true
    }.getOrDefault(false)

    private fun component(context: Context) = ComponentName(context, TvDreamService::class.java)
}

private const val DreamSlideMs = 20_000L
private const val DreamWashMs = 1_400
private const val DreamShelfSize = 30

private class DreamSlide(val movie: Movie, val facts: HeroFacts, val wash: PosterWash?)

/** Небольшой сдвиг текста и часов на каждом кадре, чтобы OLED не выжигало. */
private val DreamDrift = listOf(0 to 0, 14 to -10, -8 to -18, 10 to 8, -12 to 4)

@Composable
private fun TvDreamScreen(container: AppContainer) {
    val context = LocalContext.current
    val settings = container.userSettings.settings.value
    val fromFrame = settings.plexBackdrop
    val originalFrames = settings.tvOriginalFrames
    val motion = remember { TvWashMotion() }
    val facts = remember { mutableStateMapOf<String, HeroFacts>() }
    var current by remember { mutableStateOf<Movie?>(null) }
    var step by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        var queue = dreamSafe { dreamMovies(container) }.orEmpty()
        if (queue.isEmpty()) return@LaunchedEffect
        var index = 0
        var misses = 0
        var next: Deferred<DreamSlide?> = async { dreamSafe { prepareSlide(context, container, queue[0], fromFrame, originalFrames) } }
        while (isActive) {
            val slide = next.await()
            index++
            if (index >= queue.size) {
                queue = queue.shuffled()
                index = 0
            }
            val upcoming = queue[index]
            next = async { dreamSafe { prepareSlide(context, container, upcoming, fromFrame, originalFrames) } }
            if (slide == null) {
                misses++
                delay(if (misses >= queue.size) 30_000L else 300L)
                if (misses >= queue.size) misses = 0
                continue
            }
            misses = 0
            facts[slide.movie.id] = slide.facts
            current = slide.movie
            step++
            slide.wash?.let { wash -> launch { motion.glide(wash, DreamWashMs, EaseInOut) } }
            delay(DreamSlideMs)
        }
    }

    val pulse = rememberInfiniteTransition(label = "dream-zoom")
    val zoom = pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(32_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "dream-zoom-scale",
    )
    val drift = DreamDrift[step % DreamDrift.size]
    val driftX by animateDpAsState(drift.first.dp, tween(2_400, easing = EaseInOut), label = "dream-drift-x")
    val driftY by animateDpAsState(drift.second.dp, tween(2_400, easing = EaseInOut), label = "dream-drift-y")

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        TvWashFill(motion.current())
        val movie = current
        val frame = movie?.backdropUrl
        if (frame != null) {
            TvSoftFrame(
                url = frame,
                requestKey = originalFrames,
                requestOf = { tvFrameRequest(context, it, originalFrames) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(maxWidth * 0.62f)
                    .height(maxHeight * 0.72f)
                    .graphicsLayer {
                        scaleX = zoom.value
                        scaleY = zoom.value
                        transformOrigin = TransformOrigin(1f, 0f)
                    }
                    .cornerFade(),
            )
        }
        val textW = (maxWidth * 0.50f - TvRailInset).coerceIn(240.dp, 560.dp)
        TvHeroMeta(
            movie = movie,
            width = textW,
            facts = facts,
            overviewLines = 3,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(driftX, driftY)
                .padding(start = TvRailInset, bottom = 64.dp),
        )
        TvDreamClock(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(-driftX, driftY)
                .padding(end = 56.dp, bottom = 60.dp),
        )
    }
}

private val DreamTimeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val DreamDateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))

@Composable
private fun TvDreamClock(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val millis = System.currentTimeMillis()
            delay((60_000L - millis % 60_000L).coerceAtLeast(500L))
            now = LocalDateTime.now()
        }
    }
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            text = now.format(DreamTimeFormat),
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 44.sp,
            lineHeight = 48.sp,
            fontWeight = FontWeight.Light,
        )
        Text(
            text = now.format(DreamDateFormat),
            color = Color.White.copy(alpha = 0.64f),
            fontSize = 13.sp,
            lineHeight = 16.sp,
        )
    }
}

/** Заставка живёт в процессе приложения: её исключение уронило бы и сам Lumen. */
private suspend fun <T> dreamSafe(block: suspend () -> T): T? = try {
    block()
} catch (cancel: kotlinx.coroutines.CancellationException) {
    throw cancel
} catch (error: Exception) {
    android.util.Log.w("TvDream", "slide failed", error)
    null
}

/** Сначала своё (продолжить, избранное), потом популярное, всё вперемешку. */
private suspend fun dreamMovies(container: AppContainer): List<Movie> {
    val own = container.resume.items.value.map { it.asTvMovie() } +
        container.favorites.items.value.map { it.toMovie() }
    val shelves = listOf(CatalogQuery("popular"), CatalogQuery(sort = "watching")).flatMap { query ->
        container.getShelfMovies(query, limit = DreamShelfSize, background = true).getOrNull().orEmpty()
    }
    return (own.shuffled() + shelves.shuffled()).distinctBy { it.id }
}

/** Кадр, логотип и цвет готовятся заранее, чтобы слайд появился целиком. Цвет — тем же `extractTvWash`, что на главной. */
private suspend fun prepareSlide(
    context: Context,
    container: AppContainer,
    movie: Movie,
    fromFrame: Boolean,
    originalFrames: Boolean,
): DreamSlide? {
    val detail = container.getMovieDetail(movie.id, background = true).getOrNull()
    val frame = movie.backdropUrl?.takeIf { it.isNotBlank() }
        ?: detail?.backdrops?.firstOrNull { it.isNotBlank() }
        ?: return null
    val loaded = context.imageLoader.execute(tvFrameRequest(context, frame, originalFrames))
    if (loaded !is SuccessResult) return null
    val item = movie.copy(backdropUrl = frame)
    val facts = HeroFacts(
        runtime = detail?.runtimeMinutes,
        logo = detail?.logoUrl?.takeIf { it.isNotBlank() } ?: item.logoUrl,
        overview = detail?.overview?.takeIf { it.isNotBlank() } ?: item.overview,
    )
    val wash = item.extractTvWash(context, fromFrame)
    return DreamSlide(item, facts, wash)
}
