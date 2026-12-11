package com.example.movie.tvui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Scale
import com.example.movie.R
import com.example.movie.data.player.TrailerSources
import com.example.movie.data.player.fetchTrailerSources
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.FranchiseTrailer
import com.example.movie.domain.model.Movie
import com.example.movie.presentation.shell.ShellIcons
import com.example.movie.presentation.palette.PosterWash
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private val RailRest = TvRailInset
private val TitleHeight = 28.dp
private val LogoHeight = 58.dp
private val LogoMaxWidth = 280.dp
private val RowGap = 14.dp

/** Фокус сам ленту не тянет. Место активного постера задаёт тот же scroll, что и при листании. */
internal object StillPoster : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
private val MetaInk = Color.White.copy(alpha = 0.92f)

@Composable
internal fun TvHomeScreen(
    rails: List<TvRail>,
    activeId: String,
    onActiveId: (String) -> Unit,
    picks: MutableMap<String, Int>,
    reset: Int,
    visible: Boolean,
    posterTarget: TvPosterTarget,
    menuFocus: FocusRequester,
    menuFocused: Boolean,
    onBrowsing: (Boolean) -> Unit,
    onReachMenu: () -> Unit,
    onRetry: () -> Unit,
    onSeeAll: (TvRail) -> Unit,
    onOpenMovie: (Movie) -> Unit = {},
    hold: Boolean = false,
    backdrop: TvBackdrop,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    LaunchedEffect(rails) {
        if (rails.none { it.id == activeId } && rails.isNotEmpty()) onActiveId(rails.first().id)
    }
    var seenReset by remember { mutableIntStateOf(reset) }
    LaunchedEffect(reset) {
        if (reset == seenReset) return@LaunchedEffect
        seenReset = reset
        rails.firstOrNull()?.let { onActiveId(it.id) }
        picks.clear()
    }
    val activeIndex = rails.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
    val activeRail = rails.getOrNull(activeIndex)
    val pick = activeRail?.let { rail ->
        (picks[rail.id] ?: 0).coerceIn(0, (rail.movies.size - 1).coerceAtLeast(0))
    } ?: 0
    val movie = activeRail?.movies?.getOrNull(pick)
    val railEmpty = activeRail?.ready == true && activeRail.movies.isEmpty()
    var held by remember { mutableStateOf<Movie?>(null) }
    if (railEmpty) {
        if (held != null) held = null
    } else if (movie != null && movie != held) {
        held = movie
    }
    SideEffect {
        if (visible && !hold) onBrowsing(pick > 0 && activeRail?.movies?.isNotEmpty() == true)
    }
    val shown = if (railEmpty) null else movie ?: held
    var settled by remember { mutableStateOf(shown) }
    var settledRail by remember { mutableStateOf(activeRail?.id) }
    var settledNeighbors by remember { mutableStateOf<List<Movie>>(emptyList()) }
    LaunchedEffect(pick, shown?.id, activeRail?.id) {
        if (shown == null) {
            settled = null
            settledRail = activeRail?.id
            settledNeighbors = emptyList()
            return@LaunchedEffect
        }
        if (settled?.id == null) {
            settled = shown
            settledRail = activeRail?.id
            settledNeighbors = listOfNotNull(
                activeRail?.movies?.getOrNull(pick + 1),
                activeRail?.movies?.getOrNull(pick - 1),
            )
            return@LaunchedEffect
        }
        if (settled?.id == shown?.id && settledRail == activeRail?.id) return@LaunchedEffect
        delay(110)
        settled = shown
        settledRail = activeRail?.id
        settledNeighbors = listOfNotNull(
            activeRail?.movies?.getOrNull(pick + 1),
            activeRail?.movies?.getOrNull(pick - 1),
        )
    }
    val heroFacts = remember { mutableStateMapOf<String, HeroFacts>() }
    TvHeroPrefetch(
        movie = settled,
        neighbors = settledNeighbors,
        facts = heroFacts,
    )

    val settings by LocalUserSettings.current.settings.collectAsStateWithLifecycle()
    val fromFrame = settings.plexBackdrop
    val originalFrames = settings.tvOriginalFrames
    val motion = remember { TvWashMotion() }
    val cache = remember { HashMap<String, PosterWashCache>() }
    LaunchedEffect(visible, shown?.id, pick, activeRail?.id, fromFrame) {
        if (!visible) return@LaunchedEffect
        val rail = activeRail ?: return@LaunchedEffect
        listOf(pick - 1, pick + 1, pick + 2).mapNotNull { rail.movies.getOrNull(it) }
            .distinctBy { it.id }
            .forEach { item ->
                launch {
                    val url = item.washSource(fromFrame) ?: return@launch
                    val key = "${item.id}|$fromFrame|$url"
                    if (cache[key]?.url == url) return@launch
                    val wash = item.extractTvWash(context, fromFrame) ?: return@launch
                    if (cache[key]?.url == url) return@launch
                    cache[key] = PosterWashCache(url, wash)
                }
            }
    }
    LaunchedEffect(visible, shown?.id, shown?.backdropUrl, shown?.posterUrl, fromFrame) {
        if (!visible) return@LaunchedEffect
        val item = shown ?: return@LaunchedEffect
        val url = item.washSource(fromFrame) ?: return@LaunchedEffect
        val key = "${item.id}|$fromFrame|$url"
        val ready = cache[key]?.takeIf { it.url == url }?.wash
        val next = ready ?: item.extractTvWash(context, fromFrame)?.also { wash ->
            cache[key] = PosterWashCache(url, wash)
        } ?: return@LaunchedEffect
        if (shown?.id != item.id) return@LaunchedEffect
        backdrop.washFor = key
        backdrop.settled = next
        if (!motion.holds(next)) motion.glide(next, 760, EaseInOut)
    }

    val heroBackdrop = settled?.backdropUrl?.takeIf { it.isNotBlank() }
    val heroPoster = settled?.posterUrl?.takeIf { it.isNotBlank() }
    var heroFailed by remember(settled?.id) { mutableStateOf(false) }
    val frameUrl = if (heroFailed) heroPoster else heroBackdrop ?: heroPoster

    var lastRailStep by remember { mutableLongStateOf(0L) }
    val shift = remember { Animatable(activeIndex.toFloat()) }
    var shiftTarget by remember { mutableIntStateOf(activeIndex) }
    val indexJump = kotlin.math.abs(activeIndex - shiftTarget)
    SideEffect { shiftTarget = activeIndex }
    LaunchedEffect(activeIndex) {
        if (indexJump > 1) {
            shift.snapTo(activeIndex.toFloat())
            return@LaunchedEffect
        }
        val distance = kotlin.math.abs(shift.value - activeIndex)
        if (distance < 0.01f) return@LaunchedEffect
        val ms = (distance * 260f).toInt().coerceIn(220, 300)
        shift.animateTo(activeIndex.toFloat(), tween(ms, easing = EaseInOut))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(if (visible) Modifier else Modifier.graphicsLayer { alpha = 0f })
            .onPreviewKeyEvent { event ->
                if (!visible || hold) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                if (event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                val vertical = event.key == Key.DirectionDown || event.key == Key.DirectionUp
                if (vertical && native.repeatCount > 0) {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastRailStep < 90L) return@onPreviewKeyEvent true
                }
                when (event.key) {
                    Key.DirectionDown -> {
                        val next = rails.getOrNull(activeIndex + 1) ?: return@onPreviewKeyEvent true
                        lastRailStep = android.os.SystemClock.uptimeMillis()
                        onActiveId(next.id)
                        true
                    }
                    Key.DirectionUp -> {
                        val prev = rails.getOrNull(activeIndex - 1) ?: return@onPreviewKeyEvent true
                        lastRailStep = android.os.SystemClock.uptimeMillis()
                        onActiveId(prev.id)
                        true
                    }
                    else -> false
                }
            },
    ) {
        TvWashLayer(motion, backdrop, visible)
        val backdropW = maxWidth * 0.62f
        val backdropH = maxHeight * 0.72f
        if (frameUrl != null) {
            TvSoftFrame(
                url = frameUrl,
                requestKey = originalFrames,
                hold = settledRail,
                carry = heroBackdrop != null && !heroFailed && frameUrl == heroBackdrop,
                cover = false,
                requestOf = { tvFrameRequest(context, it, originalFrames) },
                onError = { if (heroBackdrop != null && it == heroBackdrop) heroFailed = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(backdropW)
                    .height(backdropH)
                    .cornerFade(),
            )
        }
        val textW = (maxWidth * 0.50f - TvRailInset).coerceIn(240.dp, 560.dp)
        CompositionLocalProvider(LocalBonePulse provides visible) {
            TvHeroMeta(
                movie = settled,
                width = textW,
                facts = heroFacts,
                largeMeta = true,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = TvRailInset, top = 52.dp),
            )
        }
        val posterH = (maxHeight * 0.32f).coerceIn(136.dp, 216.dp)
        val rowHeight = posterH + 50.dp + RowGap
        val stageHeight = rowHeight + TitleHeight + 6.dp + posterH * 0.16f - 26.dp
        val density = LocalDensity.current
        val rowPx = with(density) { rowHeight.toPx() }
        val window = (activeIndex - 1)..(activeIndex + 1)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(stageHeight)
                .clipToBounds(),
        ) {
            rails.forEachIndexed { index, rail ->
                if (index !in window) return@forEachIndexed
                key(rail.id) {
                    TvRailRow(
                        rail = rail,
                        active = index == activeIndex,
                        pick = (picks[rail.id] ?: 0).coerceIn(0, (rail.movies.lastIndex).coerceAtLeast(0)),
                        posterHeight = posterH,
                        menuFocus = menuFocus,
                        menuFocused = menuFocused,
                        visible = visible,
                        inset = TvRailInset,
                        posterTarget = posterTarget,
                        onReachMenu = onReachMenu,
                        onSeeAll = { onSeeAll(rail) },
                        hold = hold,
                        onOpen = onOpenMovie,
                        onPick = { picks[rail.id] = it },
                        onRetry = onRetry,
                        modifier = Modifier
                            .zIndex(if (index == activeIndex) 1f else 0f)
                            .offsetY { ((index - shift.value) * rowPx).roundToInt() },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvWashLayer(motion: TvWashMotion, backdrop: TvBackdrop, visible: Boolean) {
    val wash = motion.current()
    SideEffect {
        if (visible) backdrop.wash = wash
    }
    TvWashFill(wash)
}

private const val TvAutoFrameMs = 10_000L

private fun String.stillFile(): String =
    substringBefore('?').substringAfterLast('/').substringBeforeLast('.')

private val tmdbFrameSize = Regex("/t/p/(?:original|w\\d+)/")

private fun String.frameSize(original: Boolean): String =
    replace(tmdbFrameSize, if (original) "/t/p/original/" else "/t/p/w1280/")

internal fun tvFrameRequest(
    context: android.content.Context,
    url: String,
    original: Boolean,
): ImageRequest {
    val full = url.frameSize(original)
    val key = MemoryCache.Key(full)
    val width: Int
    val height: Int
    if (original) {
        val metrics = context.resources.displayMetrics
        width = (metrics.widthPixels * 0.62f).toInt().coerceAtLeast(1)
        height = (metrics.heightPixels * 0.72f).toInt().coerceAtLeast(1)
    } else {
        width = 1280
        height = 720
    }
    return ImageRequest.Builder(context)
        .data(full)
        .size(width, height)
        .scale(Scale.FILL)
        .memoryCacheKey(key)
        .placeholderMemoryCacheKey(key)
        .crossfade(false)
        .build()
}

@Composable
internal fun TvSoftFrame(
    url: String,
    requestKey: Any?,
    requestOf: (String) -> ImageRequest,
    hold: Any? = null,
    carry: Boolean = true,
    cover: Boolean = true,
    cached: Boolean = false,
    modifier: Modifier = Modifier,
    onSuccess: (String) -> Unit = {},
    onError: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val cachedUrl = remember(hold) {
        if (!cached) return@remember null
        val key = requestOf(url).memoryCacheKey ?: return@remember null
        if (context.imageLoader.memoryCache?.get(key) != null) url else null
    }
    var under by remember(hold) { mutableStateOf(cachedUrl) }
    var underCarry by remember(hold) { mutableStateOf(true) }
    var incoming by remember(hold) { mutableStateOf<String?>(null) }
    var armed by remember(hold) { mutableStateOf<String?>(null) }
    val currentUrl by rememberUpdatedState(url)
    val carryNow by rememberUpdatedState(carry)
    val alpha = remember(hold) { Animatable(0f) }
    LaunchedEffect(incoming) {
        val next = incoming ?: return@LaunchedEffect
        alpha.snapTo(0f)
        armed = next
        alpha.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        if (incoming != next || currentUrl != next) {
            if (armed == next) armed = null
            return@LaunchedEffect
        }
        under = next
        underCarry = carryNow
        armed = null
        incoming = null
    }
    val baseUrl = under?.takeIf { it != url && underCarry && cover }
    val baseModel = remember(baseUrl, requestKey) { baseUrl?.let(requestOf) }
    val topModel = remember(url, requestKey) { requestOf(url) }
    Box(modifier) {
        if (baseModel != null) {
            AsyncImage(
                model = baseModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AsyncImage(
            model = topModel,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.CenterEnd,
            onSuccess = {
                onSuccess(url)
                if (under != url && incoming != url) incoming = url
            },
            onError = { onError(url) },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = when {
                        under == url -> 1f
                        armed == url -> alpha.value
                        else -> 0f
                    }
                },
        )
    }
}

private class PosterWashCache(
    val url: String?,
    val wash: com.example.movie.presentation.palette.PosterWash,
)

internal fun Modifier.cornerFade(): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithContent {
    drawContent()
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.10f to Color.Black.copy(alpha = 0.06f),
            0.22f to Color.Black.copy(alpha = 0.20f),
            0.34f to Color.Black.copy(alpha = 0.42f),
            0.46f to Color.Black.copy(alpha = 0.68f),
            0.58f to Color.Black.copy(alpha = 0.88f),
            0.68f to Color.Black,
            1f to Color.Black,
        ),
        blendMode = BlendMode.DstIn,
    )
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Black,
            0.44f to Color.Black,
            0.66f to Color.Black.copy(alpha = 0.4f),
            0.86f to Color.Black.copy(alpha = 0.08f),
            1f to Color.Transparent,
        ),
        blendMode = BlendMode.DstIn,
    )
    drawRect(
        brush = Brush.radialGradient(
            0f to Color.Transparent,
            0.16f to Color.Black.copy(alpha = 0.2f),
            0.38f to Color.Black.copy(alpha = 0.62f),
            0.58f to Color.Black,
            1f to Color.Black,
            center = Offset(size.width, 0f),
            radius = size.height * 0.78f,
        ),
        blendMode = BlendMode.DstIn,
    )
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Black,
            0.74f to Color.Black,
            0.86f to Color.Black.copy(alpha = 0.5f),
            0.94f to Color.Black.copy(alpha = 0.16f),
            1f to Color.Transparent,
        ),
        blendMode = BlendMode.DstIn,
    )
}

private fun Modifier.offsetY(y: () -> Int): Modifier = offset { IntOffset(0, y()) }

internal data class HeroFacts(
    val runtime: Int?,
    val logo: String?,
    val overview: String,
)

@Composable
private fun TvHeroPrefetch(
    movie: Movie?,
    neighbors: List<Movie>,
    facts: MutableMap<String, HeroFacts>,
) {
    val container = LocalAppContainer.current
    val inflight = remember { mutableSetOf<String>() }
    LaunchedEffect(movie?.id, neighbors.firstOrNull()?.id, neighbors.getOrNull(1)?.id) {
        val focused = movie ?: return@LaunchedEffect
        val queue = listOf(focused) + neighbors
        queue.distinctBy { it.id }.forEach { item ->
            if (facts.containsKey(item.id) || !inflight.add(item.id)) return@forEach
            launch {
                try {
                    val detail = container.getMovieDetail(
                        item.id,
                        background = item.id != focused.id,
                    ).getOrNull()
                    facts[item.id] = HeroFacts(
                        runtime = detail?.runtimeMinutes,
                        logo = detail?.logoUrl?.takeIf { it.isNotBlank() } ?: item.logoUrl,
                        overview = detail?.overview?.takeIf { it.isNotBlank() } ?: item.overview,
                    )
                } finally {
                    inflight.remove(item.id)
                }
            }
        }
    }
}

@Composable
internal fun TvHeroMeta(
    movie: Movie?,
    width: Dp,
    facts: Map<String, HeroFacts>,
    overviewLines: Int = 2,
    overviewMax: Int = overviewLines,
    animate: Boolean = true,
    showOverview: Boolean = true,
    logoHeight: Dp = LogoHeight,
    logoMax: Dp = LogoMaxWidth,
    logoShadow: Boolean = false,
    genreLimit: Int = 2,
    largeMeta: Boolean = false,
    tail: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Box(modifier.widthIn(max = width)) {
        if (!animate) {
            if (movie != null) {
                TvHeroBody(movie, width, facts[movie.id], overviewLines, overviewMax, showOverview, logoHeight, logoMax, logoShadow, genreLimit, largeMeta, tail)
            }
        } else {
            AnimatedContent(
                targetState = movie,
                contentKey = { it?.id },
                contentAlignment = Alignment.TopStart,
                transitionSpec = {
                    (fadeIn(tween(200)) togetherWith fadeOut(tween(140)))
                        .using(SizeTransform(clip = false) { _, _ -> snap() })
                },
                label = "hero",
            ) { item ->
                if (item != null) {
                    TvHeroBody(item, width, facts[item.id], overviewLines, overviewMax, showOverview, logoHeight, logoMax, logoShadow, genreLimit, largeMeta, tail)
                } else {
                    TvHeroSkeleton(width, overviewLines, largeMeta)
                }
            }
        }
    }
}

@Composable
private fun TvHeroBody(
    movie: Movie,
    width: Dp,
    facts: HeroFacts?,
    overviewLines: Int,
    overviewMax: Int,
    showOverview: Boolean,
    logoHeight: Dp,
    logoMax: Dp,
    logoShadow: Boolean,
    genreLimit: Int,
    largeMeta: Boolean,
    tail: @Composable () -> Unit,
) {
    val ageSize = 10.sp
    val ageLine = 12.sp
    val metaSize = if (largeMeta) 13.sp else 11.sp
    val metaLine = if (largeMeta) 17.sp else 14.sp
    val overviewSize = 12.sp
    val overviewLine = 16.sp
    val metaRow = if (largeMeta) 20.dp else 18.dp
    val logo = facts?.logo ?: movie.logoUrl
    val overview = facts?.overview?.takeIf { it.isNotBlank() } ?: movie.overview
    val waiting = facts == null
    val bone = if (waiting) pulsingBone() else 0.12f
    val runtime = facts?.runtime
    var logoFailed by remember(movie.id, logo) { mutableStateOf(logo.isNullOrBlank()) }
    Column(Modifier.width(width)) {
        when {
            logo.isNullOrBlank() && waiting -> Box(Modifier.height(logoHeight)) {
                Bone(Modifier.width(200.dp).height(34.dp), bone)
            }
            logoFailed -> TvTitleFallback(movie.title)
            else -> TvLogo(
                title = movie.title,
                logoUrl = logo,
                width = width,
                height = logoHeight,
                maxWidth = logoMax,
                shadow = logoShadow,
                onFailed = { logoFailed = true },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.heightIn(min = metaRow),
            horizontalArrangement = Arrangement.spacedBy(if (largeMeta) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (movie.age != null) {
                Text(
                    text = stringResource(R.string.age_badge, movie.age),
                    color = Color.White,
                    fontSize = ageSize,
                    lineHeight = ageLine,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .border(1.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 0.dp),
                )
            } else if (waiting) {
                Bone(Modifier.width(28.dp).height(14.dp), bone)
            }
            if (movie.year != null) {
                Text(movie.year.toString(), color = MetaInk, fontSize = metaSize, lineHeight = metaLine)
            } else if (waiting) {
                Bone(Modifier.width(if (largeMeta) 48.dp else 36.dp).height(if (largeMeta) 16.dp else 12.dp), bone)
            }
            when {
                runtime != null -> Text(
                    runtime.asRuntime(),
                    color = MetaInk,
                    fontSize = metaSize,
                    lineHeight = metaLine,
                )
                waiting -> Bone(Modifier.width(if (largeMeta) 64.dp else 48.dp).height(if (largeMeta) 16.dp else 12.dp), bone)
            }
            if (movie.genres.isNotBlank()) {
                Text(
                    text = movie.genres.twoGenres(genreLimit),
                    color = MetaInk,
                    fontSize = metaSize,
                    lineHeight = metaLine,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            } else if (waiting) {
                Bone(Modifier.width(if (largeMeta) 160.dp else 120.dp).height(if (largeMeta) 16.dp else 12.dp), bone)
            }
        }
        tail()
        if (!showOverview) return@Column
        Spacer(Modifier.height(10.dp))
        if (overview.isBlank() && waiting) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(overviewLines) { line ->
                    val fraction = when (line) {
                        0 -> 1f
                        overviewLines - 1 -> 0.66f
                        else -> 0.92f
                    }
                    Bone(Modifier.fillMaxWidth(fraction).height(10.dp), bone)
                }
            }
        } else {
            Text(
                text = overview.ifBlank { " " },
                color = Color.White.copy(alpha = if (overview.isBlank()) 0f else 0.84f),
                fontSize = overviewSize,
                lineHeight = overviewLine,
                fontWeight = FontWeight.Normal,
                minLines = overviewLines,
                maxLines = overviewMax,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Скрытые экраны (alpha 0) держат скелетон в композиции. Бесконечная пульсация там будит рендер всего окна. */
private val LocalBonePulse = compositionLocalOf { true }

@Composable
private fun TvHeroSkeleton(width: Dp, overviewLines: Int, largeMeta: Boolean = false) {
    val bone = if (LocalBonePulse.current) {
        val pulse = rememberInfiniteTransition(label = "hero-empty")
        pulse.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.18f,
            animationSpec = infiniteRepeatable(tween(680), RepeatMode.Reverse),
            label = "hero-empty-alpha",
        ).value
    } else {
        0.08f
    }
    Column(Modifier.width(width)) {
        Box(Modifier.height(LogoHeight), contentAlignment = Alignment.CenterStart) {
            Bone(Modifier.width(200.dp).height(34.dp), bone)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.height(if (largeMeta) 20.dp else 18.dp),
            horizontalArrangement = Arrangement.spacedBy(if (largeMeta) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Bone(Modifier.width(28.dp).height(14.dp), bone)
            Bone(Modifier.width(if (largeMeta) 48.dp else 36.dp).height(if (largeMeta) 16.dp else 12.dp), bone)
            Bone(Modifier.width(if (largeMeta) 64.dp else 48.dp).height(if (largeMeta) 16.dp else 12.dp), bone)
            Bone(Modifier.width(if (largeMeta) 160.dp else 120.dp).height(if (largeMeta) 16.dp else 12.dp), bone)
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(overviewLines) { line ->
                val fraction = when (line) {
                    0 -> 1f
                    overviewLines - 1 -> 0.66f
                    else -> 0.92f
                }
                Bone(Modifier.fillMaxWidth(fraction).height(10.dp), bone)
            }
        }
    }
}

@Composable
private fun pulsingBone(): Float {
    if (!LocalBonePulse.current) return 0.08f
    val pulse = rememberInfiniteTransition(label = "hero-bone")
    val bone by pulse.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.18f,
        animationSpec = infiniteRepeatable(tween(680), RepeatMode.Reverse),
        label = "hero-bone-alpha",
    )
    return bone
}

@Composable
private fun Bone(modifier: Modifier, alpha: Float) {
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White.copy(alpha = alpha)),
    )
}

@Composable
private fun TvTitleFallback(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun TvLogo(
    title: String,
    logoUrl: String?,
    width: Dp,
    height: Dp,
    maxWidth: Dp,
    shadow: Boolean = false,
    onFailed: () -> Unit,
) {
    var ready by remember(logoUrl) { mutableStateOf(false) }
    val bone = if (ready) 0f else pulsingBone()
    Box(
        modifier = Modifier
            .height(height)
            .widthIn(max = width.coerceAtMost(maxWidth))
            .fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (!ready) Bone(Modifier.width(200.dp).height(34.dp), bone)
        if (shadow && ready && Build.VERSION.SDK_INT >= 31) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(logoUrl)
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                colorFilter = ColorFilter.tint(Color.Black),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 0.55f
                        translationX = 3f
                        translationY = 7f
                        renderEffect = android.graphics.RenderEffect
                            .createBlurEffect(10f, 10f, android.graphics.Shader.TileMode.DECAL)
                            .asComposeRenderEffect()
                    },
            )
        }
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(logoUrl)
                .crossfade(false)
                .build(),
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onSuccess = { ready = true },
            onError = { onFailed() },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (ready) 1f else 0f },
        )
    }
}


private fun String.twoGenres(limit: Int = 2): String = split(',', '·', '•', '/')
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .take(limit)
    .joinToString(", ")

private fun Int.asRuntime(): String {
    val hours = this / 60
    val minutes = this % 60
    return when {
        hours > 0 && minutes > 0 -> "%dч %dм".format(hours, minutes)
        hours > 0 -> "%dч".format(hours)
        else -> "%dм".format(minutes)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvRailRow(
    rail: TvRail,
    active: Boolean,
    pick: Int,
    posterHeight: Dp,
    menuFocus: FocusRequester,
    menuFocused: Boolean,
    inset: Dp = RailRest,
    visible: Boolean,
    upFocus: FocusRequester? = null,
    posterTarget: TvPosterTarget,
    onReachMenu: () -> Unit,
    onSeeAll: () -> Unit,
    hold: Boolean = false,
    onOpen: (Movie) -> Unit,
    onPick: (Int) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val movies = rail.movies
    val count = if (movies.isEmpty()) 0 else movies.size
    val listState = rememberLazyListState()
    val requesters = remember(rail.id, count) { List(count) { FocusRequester() } }
    val emptyFocus = remember(rail.id) { FocusRequester() }
    val seeAll = remember(rail.id) { FocusRequester() }
    val selected = pick.coerceIn(0, (count - 1).coerceAtLeast(0))
    val pinned = remember(rail.id) { intArrayOf(-1) }
    if (active && visible) {
        val target = if (count == 0) emptyFocus else requesters[selected]
        posterTarget.poster = target
        posterTarget.requester = target
    }
    LaunchedEffect(active, rail.id, count, menuFocused, visible, hold) {
        if (!active || !visible || menuFocused || hold) return@LaunchedEffect
        val index = if (pinned[0] >= 0) {
            pinned[0].coerceIn(0, (count - 1).coerceAtLeast(0))
        } else {
            selected
        }
        val requester = if (count == 0) emptyFocus else requesters[index]
        repeat(8) {
            val moved = runCatching { requester.requestFocus() }
            val value = moved.getOrNull()
            if (moved.isSuccess && value != false) {
                if (pinned[0] >= 0) {
                    pinned[0] = -1
                    if (index != selected) onPick(index)
                }
                return@LaunchedEffect
            }
            delay(40)
        }
    }
    val scope = rememberCoroutineScope()
    fun focusPoster(index: Int) {
        if (index !in requesters.indices) return
        val target = requesters[index]
        if (runCatching { target.requestFocus() }.getOrNull() == true) return
        scope.launch {
            listState.scrollToItem(index)
            repeat(8) {
                if (runCatching { target.requestFocus() }.getOrNull() == true) return@launch
                delay(16)
            }
        }
    }
    var wasActive by remember(rail.id) { mutableStateOf(false) }
    var heldRow by remember(rail.id) { mutableStateOf(false) }
    LaunchedEffect(active, selected, count, hold) {
        if (hold) {
            heldRow = true
            return@LaunchedEffect
        }
        if (!active || count == 0) {
            wasActive = false
            heldRow = false
            return@LaunchedEffect
        }
        val enter = !wasActive
        val back = heldRow
        wasActive = true
        heldRow = false
        if (!enter && !back) return@LaunchedEffect
        val parked = listState.firstVisibleItemIndex == selected &&
            listState.firstVisibleItemScrollOffset == 0
        if (parked) return@LaunchedEffect
        if (back) {
            listState.scrollToItem(selected)
        } else {
            listState.animateScrollToItem(selected)
        }
    }
    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(rail.titleRes),
            color = Color.White,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier
                .padding(start = inset)
                .height(TitleHeight),
        )
        Spacer(Modifier.height(2.dp))
        if (count == 0) {
            val message = when {
                !rail.ready -> ""
                rail.failed -> stringResource(R.string.popular_load_error)
                else -> stringResource(R.string.catalog_empty)
            }
            var emptyFocused by remember(rail.id) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .height(posterHeight + 16.dp)
                    .fillMaxWidth()
                    .focusRequester(emptyFocus)
                    .onFocusChanged { emptyFocused = it.isFocused }
                    .focusProperties {
                        canFocus = visible && (active || emptyFocused)
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                        if (upFocus != null) up = upFocus
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (rail.failed) onRetry() },
                    ),
            ) {
                if (rail.ready) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(start = inset, end = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(message, color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = inset, top = 4.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        repeat(6) {
                            Box(
                                Modifier
                                    .width(posterHeight * 0.68f)
                                    .height(posterHeight)
                                    .clip(PosterShape)
                                    .background(Color.White.copy(alpha = 0.08f)),
                            )
                        }
                    }
                }
            }
        } else {
            val posterW = posterHeight * 0.68f
            val context = LocalContext.current
            val posterPxW = with(LocalDensity.current) { posterW.roundToPx() }
            val posterPxH = with(LocalDensity.current) { posterHeight.roundToPx() }
            val heldPick by rememberUpdatedState(selected)
            CompositionLocalProvider(LocalBringIntoViewSpec provides StillPoster) {
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = inset,
                    end = 48.dp,
                    top = 4.dp,
                    bottom = 8.dp,
                ),
                userScrollEnabled = false,
                modifier = Modifier.height(posterHeight + 16.dp),
            ) {
                itemsIndexed(movies, key = { index, item -> "${item.id}#$index" }) { index, item ->
                    val interaction = remember { MutableInteractionSource() }
                    var focused by remember { mutableStateOf(false) }
                    val lifted = focused || (hold && active && (index == heldPick || index == pinned[0]))
                    val scale by animateFloatAsState(
                        targetValue = if (lifted) 1.06f else 1f,
                        animationSpec = tween(if (hold) 0 else 160),
                        label = "poster",
                    )
                    Box(
                        modifier = Modifier
                            .width(posterW)
                            .height(posterHeight)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .focusRequester(requesters[index])
                            .onFocusChanged {
                                focused = it.isFocused
                                if (!it.isFocused || !active || hold) return@onFocusChanged
                                val kept = pinned[0]
                                if (kept >= 0 && index != kept) return@onFocusChanged
                                onPick(index)
                                if (!wasActive || heldRow) return@onFocusChanged
                                scope.launch { listState.animateScrollToItem(index) }
                            }
                            .onPreviewKeyEvent { event ->
                                if (!focused) return@onPreviewKeyEvent false
                                val native = event.nativeKeyEvent
                                when (event.key) {
                                    Key.DirectionLeft -> {
                                        if (index != 0) {
                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                                            focusPoster(index - 1)
                                            return@onPreviewKeyEvent true
                                        }
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                                        if (native.repeatCount > 0 || native.isLongPress) {
                                            return@onPreviewKeyEvent true
                                        }
                                        onReachMenu()
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        if (index >= movies.lastIndex) return@onPreviewKeyEvent false
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                                        focusPoster(index + 1)
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                                        if (native.repeatCount > 0 || native.isLongPress) {
                                            return@onPreviewKeyEvent true
                                        }
                                        if (active && !hold) {
                                            pinned[0] = index
                                            onOpen(item)
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .focusProperties {
                                val kept = pinned[0]
                                canFocus = visible && !hold && (active || focused) && (kept < 0 || index == kept)
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                                if (upFocus != null) up = upFocus
                                if (index == 0) left = FocusRequester.Cancel
                                if (index == movies.lastIndex) right = seeAll
                            }
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = {
                                    if (active && !hold) {
                                        pinned[0] = index
                                        onOpen(item)
                                    }
                                },
                            )
                            .border(
                                width = 2.dp,
                                color = if (lifted) Color.White else Color.Transparent,
                                shape = PosterShape,
                            )
                            .clip(PosterShape)
                            .background(Color(0xFF2A2A2E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val cover = item.posterUrl?.takeIf { it.isNotBlank() }
                        var missing by remember(item.id, cover) { mutableStateOf(cover == null) }
                        if (!missing) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(cover)
                                    .size(posterPxW, posterPxH)
                                    .crossfade(false)
                                    .build(),
                                contentDescription = stringResource(R.string.poster_content_description, item.title),
                                contentScale = ContentScale.Crop,
                                onError = { missing = true },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (missing) {
                            Icon(
                                imageVector = ShellIcons.trailers,
                                contentDescription = stringResource(R.string.poster_content_description, item.title),
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        val fraction = rail.progress[item.id]
                        if (fraction != null && fraction > 0f) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            )
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                    .height(3.dp)
                                    .background(Color.White),
                            )
                        }
                    }
                }
                item(key = "see-all") {
                    TvSeeAll(
                        height = posterHeight,
                        focus = seeAll,
                        allow = visible && active && !hold,
                        left = requesters[movies.lastIndex],
                        onOpen = onSeeAll,
                    )
                }
            }
            }
        }
        Spacer(Modifier.height(RowGap))
    }
}

@Composable
private fun TvSeeAll(
    height: Dp,
    focus: FocusRequester,
    allow: Boolean,
    left: FocusRequester,
    onOpen: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier.height(height),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = stringResource(R.string.rail_see_all),
            color = Color.White,
            fontSize = 17.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (!focused) return@onPreviewKeyEvent false
                    val open = event.key == Key.DirectionRight ||
                        event.key == Key.DirectionCenter ||
                        event.key == Key.Enter ||
                        event.key == Key.NumPadEnter
                    if (!open) return@onPreviewKeyEvent false
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    val native = event.nativeKeyEvent
                    if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                    onOpen()
                    true
                }
                .focusProperties {
                    canFocus = allow
                    this.left = left
                    right = FocusRequester.Cancel
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                }
                .focusable()
                .border(
                    width = 2.dp,
                    color = if (focused) Color.White else Color.Transparent,
                    shape = shape,
                )
                .clip(shape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                )
                .padding(horizontal = 28.dp, vertical = 14.dp),
        )
    }
}

@Composable
internal fun TvDetailPage(
    movie: Movie,
    visible: Boolean,
    menuFocused: Boolean,
    onOpenMovie: (Movie) -> Unit,
    onReachMenu: () -> Unit,
    seedWash: Boolean,
    posterFirst: Boolean = false,
    backdrop: TvBackdrop,
    onWatching: (Boolean) -> Unit = {},
    onOpenPerson: (com.example.movie.domain.model.CastMember) -> Unit = {},
    onOpenDirector: (com.example.movie.domain.model.CastMember) -> Unit = {},
    onClose: () -> Unit,
    backGuard: LongArray,
    spot: DetailSpot,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings by LocalUserSettings.current.settings.collectAsStateWithLifecycle()
    val fromFrame = settings.plexBackdrop
    val originalFrames = settings.tvOriginalFrames
    val motion = remember(movie.id) {
        val leaving = backdrop.shown
        val held = if (posterFirst) backdrop.posterHold else null
        when {
            leaving != null -> TvWashMotion(leaving)
            held != null -> TvWashMotion(held)
            seedWash && !posterFirst -> TvWashMotion(backdrop.wash)
            else -> TvWashMotion()
        }
    }
    DisposableEffect(Unit) { onDispose { onWatching(false) } }
    val facts = remember { mutableStateMapOf<String, HeroFacts>() }
    var detailBackdrop by remember(movie.id) { mutableStateOf<String?>(null) }
    var loadedStills by remember(movie.id) { mutableStateOf<List<String>>(emptyList()) }
    var frame by remember(movie.id) { mutableIntStateOf(0) }
    var spun by remember(movie.id) { mutableStateOf(false) }
    val shownStills = remember(movie.id) { mutableStateMapOf<String, Boolean>() }
    val washAhead = remember(movie.id) { HashMap<String, Deferred<PosterWash?>>() }
    val washScope = rememberCoroutineScope()
    fun queueFrameWash(url: String): Deferred<PosterWash?> {
        val key = "${movie.id}|$fromFrame|$url"
        washAhead[key]?.let { return it }
        val held = if (backdrop.washFor == key) backdrop.settled else null
        if (held != null) {
            val ready = CompletableDeferred(held)
            washAhead[key] = ready
            return ready
        }
        val job = washScope.async {
            val wash = context.tvWashOf(url, frame = true)
            if (wash == null) washAhead.remove(key)
            wash
        }
        washAhead[key] = job
        return job
    }
    val autoFrames = settings.tvAutoFrames
    var trailerPage by remember(movie.id) { mutableStateOf<String?>(null) }
    var trailerMedia by remember(movie.id) { mutableStateOf<TrailerSources?>(null) }
    var trailerReady by remember(movie.id) { mutableStateOf(false) }
    val frames = remember(movie.backdropUrl, loadedStills) {
        val head = movie.backdropUrl?.takeIf { it.isNotBlank() }
        (listOfNotNull(head) + loadedStills)
            .filter { it.isNotBlank() }
            .distinctBy { it.stillFile() }
    }
    LaunchedEffect(trailerPage) {
        val page = trailerPage
        trailerMedia = null
        trailerReady = false
        if (page == null) return@LaunchedEffect
        val direct = withContext(Dispatchers.IO) {
            runCatching { fetchTrailerSources(page) }.getOrNull()
        }
        if (trailerPage != page) return@LaunchedEffect
        if (direct == null || direct.video.isBlank()) {
            Toast.makeText(context, context.getString(R.string.tv_watch_error), Toast.LENGTH_SHORT).show()
            trailerPage = null
            return@LaunchedEffect
        }
        trailerMedia = direct
    }
    LaunchedEffect(visible) {
        if (visible) return@LaunchedEffect
        trailerPage = null
        trailerMedia = null
        trailerReady = false
    }
    LaunchedEffect(movie.id, frames, fromFrame, autoFrames) {
        if (!autoFrames || !fromFrame || frames.size < 2) return@LaunchedEffect
        for (index in 1 until frames.size) {
            if (!isActive) return@LaunchedEffect
            queueFrameWash(frames[index]).await()
        }
    }
    LaunchedEffect(visible, autoFrames, frames, frame, trailerPage, originalFrames) {
        if (!visible || !autoFrames || trailerPage != null || frames.size < 2) return@LaunchedEffect
        val current = frames.getOrNull(frame) ?: return@LaunchedEffect
        if (shownStills[current] == null) {
            snapshotFlow { shownStills[current] }.first { it != null }
        }
        val next = (frame + 1) % frames.size
        if (shownStills[current] != true) {
            delay(1_000)
            frame = next
            return@LaunchedEffect
        }
        val nextUrl = frames[next]
        queueFrameWash(nextUrl)
        val preload = launch {
            runCatching { context.imageLoader.execute(tvFrameRequest(context, nextUrl, originalFrames)) }
        }
        delay(TvAutoFrameMs)
        withTimeoutOrNull(1_500) { preload.join() }
        spun = true
        frame = next
    }
    LaunchedEffect(spun, frame, frames, fromFrame, autoFrames) {
        if (!spun || !autoFrames || !fromFrame) return@LaunchedEffect
        val url = frames.getOrNull(frame) ?: return@LaunchedEffect
        val key = "${movie.id}|$fromFrame|$url"
        val next = queueFrameWash(url).await() ?: return@LaunchedEffect
        if (!spun || !autoFrames) return@LaunchedEffect
        backdrop.washFor = key
        backdrop.settled = next
        if (!motion.holds(next)) motion.glide(next)
    }
    LaunchedEffect(autoFrames) {
        if (autoFrames || !spun) return@LaunchedEffect
        frame = 0
        spun = false
        if (!fromFrame) return@LaunchedEffect
        val url = frames.firstOrNull() ?: return@LaunchedEffect
        val key = "${movie.id}|$fromFrame|$url"
        val next = if (backdrop.washFor == key) {
            backdrop.settled
        } else {
            context.tvWashOf(url, frame = true)?.also { wash ->
                backdrop.washFor = key
                backdrop.settled = wash
            }
        } ?: return@LaunchedEffect
        motion.glide(next)
    }
    var posterApplied by remember(movie.id) { mutableStateOf(false) }
    val shown = remember(movie, detailBackdrop) {
        val own = movie.backdropUrl?.takeIf { it.isNotBlank() }
        val still = own ?: detailBackdrop?.takeIf { it.isNotBlank() }
        if (still == null || still == movie.backdropUrl) movie else movie.copy(backdropUrl = still)
    }
    LaunchedEffect(posterFirst, movie.id, movie.posterUrl, movie.backdropUrl, fromFrame) {
        if (!posterFirst) return@LaunchedEffect
        val poster = movie.posterUrl?.takeIf { it.isNotBlank() }
        val frame = if (fromFrame) {
            movie.backdropUrl?.takeIf { it.isNotBlank() && it != poster }
        } else {
            null
        }
        coroutineScope {
            val posterWash = async {
                if (posterApplied || poster == null || backdrop.posterHold != null) {
                    null
                } else {
                    context.tvWashOf(poster, frame = false)
                }
            }
            val frameWash = async {
                val url = frame ?: return@async null
                val key = "${movie.id}|$fromFrame|$url"
                if (backdrop.washFor == key) {
                    backdrop.settled
                } else {
                    context.tvWashOf(url, frame = true)?.also { wash ->
                        backdrop.washFor = key
                        backdrop.settled = wash
                    }
                }
            }
            posterWash.await()?.let { wash ->
                motion.snap(wash)
                posterApplied = true
            }
            frameWash.await()?.let { wash -> motion.glide(wash) }
        }
    }
    LaunchedEffect(posterFirst, movie.id, detailBackdrop, fromFrame) {
        if (!posterFirst || !fromFrame) return@LaunchedEffect
        val poster = movie.posterUrl?.takeIf { it.isNotBlank() }
        val catalog = movie.backdropUrl?.takeIf { it.isNotBlank() && it != poster }
        if (catalog != null) return@LaunchedEffect
        val frame = detailBackdrop?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val key = "${movie.id}|$fromFrame|$frame"
        val next = (if (backdrop.washFor == key) backdrop.settled else null)
            ?: context.tvWashOf(frame, frame = true)?.also { wash ->
                backdrop.washFor = key
                backdrop.settled = wash
            }
            ?: return@LaunchedEffect
        motion.glide(next)
    }
    LaunchedEffect(movie.id, movie.backdropUrl, movie.posterUrl, fromFrame, detailBackdrop) {
        if (posterFirst) return@LaunchedEffect
        val poster = movie.posterUrl?.takeIf { it.isNotBlank() }
        val catalog = movie.backdropUrl?.takeIf { it.isNotBlank() && it != poster }
        val detailFrame = detailBackdrop?.takeIf { it.isNotBlank() }
        // Постер уже на карточке. Кадр деталки приходит позже и не должен держать прошлый фильм.
        val card = if (fromFrame) catalog ?: poster else poster ?: movie.backdropUrl?.takeIf { it.isNotBlank() }
        val frameUrl = if (
            fromFrame &&
            detailFrame != null &&
            (card == null || detailFrame.stillFile() != card.stillFile())
        ) {
            detailFrame
        } else {
            null
        }
        if (card == null && frameUrl == null) return@LaunchedEffect
        suspend fun resolve(url: String, asFrame: Boolean): PosterWash? {
            val key = "${movie.id}|$fromFrame|$url"
            if (backdrop.washFor == key) return backdrop.settled
            val previous = backdrop.washFor
                ?.takeIf { it.startsWith("${movie.id}|$fromFrame|") }
                ?.substringAfterLast('|')
            if (asFrame && previous != null && previous.stillFile() == url.stillFile()) {
                return backdrop.settled
            }
            return context.tvWashOf(url, frame = asFrame)
        }
        fun commit(url: String, wash: PosterWash) {
            backdrop.washFor = "${movie.id}|$fromFrame|$url"
            backdrop.settled = wash
        }
        val frameDeferred = frameUrl?.let { url -> async { resolve(url, true) } }
        if (frameUrl != null && card != null) {
            val pending = frameDeferred ?: return@LaunchedEffect
            val cardWatch = launch {
                val asFrame = card == catalog
                val wash = resolve(card, asFrame) ?: return@launch
                if (!isActive || pending.isCompleted) return@launch
                commit(card, wash)
                motion.glide(wash, 420)
            }
            val frameWash = pending.await()
            if (frameWash != null) {
                cardWatch.cancel()
                cardWatch.join()
                commit(frameUrl, frameWash)
                motion.glide(frameWash)
            } else {
                cardWatch.join()
            }
        } else {
            val url = frameUrl ?: card ?: return@LaunchedEffect
            val asFrame = frameUrl != null || (fromFrame && url != poster)
            val wash = frameDeferred?.await()
                ?: resolve(url, asFrame)
                ?: return@LaunchedEffect
            commit(url, wash)
            motion.glide(wash)
        }
    }
    val shownIndex = if (autoFrames) {
        frame.coerceIn(0, (frames.size - 1).coerceAtLeast(0))
    } else {
        0
    }
    val frameUrl = frames.getOrNull(shownIndex)
        ?: shown.backdropUrl?.takeIf { it.isNotBlank() }
        ?: shown.posterUrl
    val painted = motion.current()
    SideEffect { backdrop.shown = painted }
    BoxWithConstraints(modifier.fillMaxSize()) {
        TvWashFill(painted)
        val backdropW = maxWidth * 0.62f
        val backdropH = maxHeight * 0.72f
        val textW = (maxWidth * 0.50f - TvRailInset).coerceIn(240.dp, 560.dp)
        val still = frameUrl?.takeIf { it.isNotBlank() }
        if (still != null && !trailerReady) {
            TvSoftFrame(
                url = still,
                requestKey = originalFrames,
                hold = movie.id,
                cached = true,
                requestOf = { tvFrameRequest(context, it, originalFrames) },
                onSuccess = { shownStills[it] = true },
                onError = { shownStills[it] = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(backdropW)
                    .height(backdropH)
                    .cornerFade(),
            )
        }
        if (trailerPage != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(backdropW)
                    .height(backdropH)
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                val media = trailerMedia
                if (media != null) {
                    key(trailerPage) {
                        TvFadedTrailer(
                            url = media.ladder ?: media.video,
                            audio = if (media.ladder == null) media.audio else null,
                            referer = trailerPage,
                            wash = motion.current(),
                            modifier = Modifier.fillMaxSize(),
                            onReady = { trailerReady = true },
                            onFailed = {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.tv_watch_error),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                trailerPage = null
                                trailerMedia = null
                                trailerReady = false
                            },
                        )
                    }
                }
                if (!trailerReady) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }
        TvDetailColumn(
            movie = movie,
            width = textW,
            visible = visible,
            menuFocused = menuFocused,
            onOpenMovie = onOpenMovie,
            onReachMenu = onReachMenu,
            onClose = onClose,
            backGuard = backGuard,
            spot = spot,
            onOpenPerson = onOpenPerson,
            onOpenDirector = onOpenDirector,
            trailerOn = trailerPage != null,
            onPlayTrailer = { clip: FranchiseTrailer ->
                if (trailerPage == clip.url) {
                    trailerPage = null
                    trailerMedia = null
                    trailerReady = false
                } else {
                    trailerReady = false
                    trailerMedia = null
                    trailerPage = clip.url
                }
            },
            onStopTrailer = {
                trailerPage = null
                trailerMedia = null
                trailerReady = false
            },
            onLoaded = { loaded ->
                loadedStills = loaded.backdrops.filter { it.isNotBlank() }
                detailBackdrop = loadedStills.firstOrNull()
                facts[movie.id] = HeroFacts(
                    runtime = loaded.runtimeMinutes,
                    logo = loaded.logoUrl?.takeIf { it.isNotBlank() } ?: movie.logoUrl,
                    overview = loaded.overview.ifBlank { movie.overview },
                )
            },
            header = { button, card, watch, rounds ->
                val imdb = card?.ratingImdb ?: movie.ratingImdb
                val kp = card?.ratingKp ?: movie.ratingKp
                TvHeroMeta(
                    movie = movie,
                    width = textW,
                    facts = facts,
                    animate = false,
                    showOverview = false,
                    logoHeight = LogoHeight,
                    logoMax = LogoMaxWidth,
                    logoShadow = true,
                    genreLimit = 3,
                    tail = {
                        if (imdb != null || kp != null) {
                            Spacer(Modifier.height(2.dp))
                            TvScoreRow(imdb, kp)
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvWatchButton(
                                button,
                                wide = watch.wide,
                                resume = watch.resume,
                                onClick = watch.onOpen,
                            )
                            rounds.forEach { round ->
                                TvRoundButton(round)
                            }
                        }
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
