package com.example.movie.tvui

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale
import com.example.movie.R
import com.example.movie.presentation.home.ShelfOverlapSkips
import com.example.movie.presentation.home.ShelfPages
import com.example.movie.di.AppContainer
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.Movie
import com.example.movie.presentation.palette.PosterWash
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.presentation.shell.ShellIcons
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val GridColumns = 6

/** Заготовка фона полного списка: чёрный, близкий сероватый отлив из левого верхнего угла. */
private val ShelfWash = PosterWash(
    topLeft = Color.White.copy(alpha = 0.16f),
    topRight = Color.White.copy(alpha = 0.045f),
    bottomRight = Color.White.copy(alpha = 0.02f),
    bottomLeft = Color.White.copy(alpha = 0.035f),
)
private const val LoadAhead = 36
private const val TitleLead = 1
private val TitleTop = 36.dp
private val TitleBlock = 28.dp
private val TitleSpacer = 2.dp
private val GridGap = 4.dp
private val RowGap = 22.dp
private val CellCaption = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/**
 * Вверх и вниз — одна пружина до стабильной точки.
 * Раньше вниз цель обнулялась, как только кадр влезал в экран:
 * доскролл обрывался, под годом оставалась пустая полоса.
 * На первом ряду якорь держит заголовок, без мгновенного scrollToItem.
 */
private class FlushEdge : BringIntoViewSpec {
    var anchor = 0f
    var row = -1
    private var held = -1

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // Сосед в том же ряду имеет тот же верх, но новый фокус снова
        // просит доскролл и список прыгает на несколько dp.
        if (row == held) return 0f
        val delta = if (anchor > 0f) {
            offset - anchor
        } else {
            // Вверх и вниз сажают постер в одну точку: предыдущий ряд
            // обрезан сверху, следующий снизу. Раньше вверх прижимал верх постера к краю.
            val trailing = offset + size
            val floor = containerSize - containerSize * 0.36f
            trailing - floor
        }
        return if (kotlin.math.abs(delta) < 2f) {
            held = row
            0f
        } else {
            delta
        }
    }

    fun stay() {
        held = row
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvAllPage(
    rail: TvRail,
    menuFocused: Boolean,
    returning: Int,
    targetOf: () -> Int,
    onPosterTarget: (Int) -> Unit,
    onOpen: (Movie) -> Unit,
    onReachMenu: () -> Unit,
    onClose: () -> Unit,
    backGuard: LongArray,
    hold: Boolean = false,
    backdrop: TvBackdrop,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val model: TvShelfListViewModel = viewModel(
        key = rail.id,
        factory = TvShelfListViewModel.Factory(container, rail),
    )
    val movies = model.movies
    val posterTarget = targetOf()
    val movieCount by rememberUpdatedState(movies.size)
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val step = remember { arrayOfNulls<Job>(1) }
    val edge = remember { FlushEdge() }
    val titleLead = with(LocalDensity.current) {
        (TitleTop + TitleBlock + TitleSpacer + GridGap).toPx()
    }
    val requesters = remember(rail.id) { ArrayList<FocusRequester>() }
    if (requesters.size < movies.size) {
        repeat(movies.size - requesters.size) { requesters += FocusRequester() }
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val gapsW = with(density) { (TvRailInset + 48.dp + 26.dp * (GridColumns - 1)).toPx() }
    val coverW = ((screenW - gapsW) / GridColumns).toInt().coerceAtLeast(1)
    val coverH = (coverW / 0.68f).toInt().coerceAtLeast(1)
    val settings by LocalUserSettings.current.settings.collectAsStateWithLifecycle()
    val blur = settings.tvAllUltraBlur
    val motion = remember { TvWashMotion(ShelfWash) }
    val washes = remember { HashMap<String, PosterWash>() }
    DisposableEffect(Unit) {
        onDispose { backdrop.posterMotion = null }
    }
    SideEffect {
        backdrop.posterMotion = if (blur) motion else null
    }
    LaunchedEffect(blur, posterTarget, movies.getOrNull(posterTarget)?.id) {
        if (!blur) return@LaunchedEffect
        val item = movies.getOrNull(posterTarget) ?: return@LaunchedEffect
        val url = item.posterUrl?.takeIf { it.isNotBlank() }
            ?: item.backdropUrl?.takeIf { it.isNotBlank() }
            ?: return@LaunchedEffect
        val next = washes[url] ?: item.extractTvWash(context, false)?.also { washes[url] = it }
            ?: return@LaunchedEffect
        motion.glide(next, 760, EaseInOut)
    }
    LaunchedEffect(movies.size) {
        val tail = movies.takeLast(LoadAhead)
        val loader = context.imageLoader
        for (movie in tail) {
            val url = movie.posterUrl?.takeIf { it.isNotBlank() } ?: continue
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(url)
                    .size(coverW, coverH)
                    .scale(Scale.FILL)
                    .build(),
            )
        }
    }
    var seenLast by remember { mutableIntStateOf(Int.MIN_VALUE) }
    LaunchedEffect(grid, movies.size, model.loading, model.end) {
        if (model.loading || model.end) return@LaunchedEffect
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                val moved = seenLast != Int.MIN_VALUE && last != seenLast
                seenLast = last
                if (last >= movies.size + TitleLead - LoadAhead) model.loadMore(force = moved)
            }
    }
    val paused = rememberUpdatedState(hold)
    val held = remember { booleanArrayOf(false) }
    val park = remember { intArrayOf(0, 0) }
    LaunchedEffect(hold, movies.size) {
        if (hold && !held[0]) {
            park[0] = grid.firstVisibleItemIndex
            park[1] = grid.firstVisibleItemScrollOffset
        }
        val leaving = held[0] && !hold
        held[0] = hold
        if (!leaving || movies.isEmpty() || menuFocused) return@LaunchedEffect
        val index = posterTarget.coerceIn(0, movies.lastIndex)
        grid.scrollToItem(park[0], park[1])
        edge.anchor = if (index < GridColumns) titleLead else 0f
        edge.row = index / GridColumns
        edge.stay()
        repeat(8) {
            val target = requesters.getOrNull(index) ?: return@LaunchedEffect
            if (runCatching { target.requestFocus() }.getOrNull() != false) return@LaunchedEffect
            delay(40)
        }
    }
    LaunchedEffect(movies.isNotEmpty(), menuFocused) {
        if (menuFocused || paused.value || movies.isEmpty()) return@LaunchedEffect
        edge.anchor = titleLead
        edge.row = 0
        repeat(24) {
            if (paused.value) return@LaunchedEffect
            val target = requesters.getOrNull(0)
            if (target != null && runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    LaunchedEffect(returning) {
        if (menuFocused) return@LaunchedEffect
        delay(48)
        if (menuFocused || paused.value) return@LaunchedEffect
        val index = posterTarget.coerceIn(0, (movies.size - 1).coerceAtLeast(0))
        edge.anchor = if (index < GridColumns) titleLead else 0f
        edge.row = index / GridColumns
        edge.stay()
        repeat(8) {
            if (paused.value) return@LaunchedEffect
            val target = requesters.getOrNull(index) ?: return@repeat
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(40)
        }
    }

    Box(modifier) {
    if (blur) {
        TvMotionWash(motion)
    } else {
        TvWashFill(ShelfWash, intensity = 0.7f)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides edge) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(GridColumns),
        state = grid,
        contentPadding = PaddingValues(start = TvRailInset, end = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalArrangement = Arrangement.spacedBy(GridGap),
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (hold) return@onPreviewKeyEvent false
                if (event.key != Key.Back && event.key != Key.Escape) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - backGuard[0] < 400L) return@onPreviewKeyEvent true
                backGuard[0] = now
                onClose()
                true
            },
    ) {
        item(key = "title", span = { GridItemSpan(GridColumns) }) {
            Column(Modifier.padding(top = TitleTop)) {
                Text(
                    text = stringResource(rail.titleRes),
                    color = Color.White,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.height(TitleBlock),
                )
                Spacer(Modifier.height(TitleSpacer))
            }
        }
        itemsIndexed(movies, key = { _, movie -> movie.id }) { index, movie ->
                val column = index % GridColumns
                val row = index / GridColumns
                TvAllCell(
                    movie = movie,
                    coverW = coverW,
                    coverH = coverH,
                    focus = requesters[index],
                    allow = !menuFocused && !hold,
                    topInset = if (row > 0) RowGap - GridGap else 0.dp,
                    edgeLeft = column == 0,
                    edgeRight = column == GridColumns - 1 || index == movies.lastIndex,
                    onOpen = { onOpen(movie) },
                    onVertical = { delta ->
                        val target = index + delta
                        if (target in 0 until movieCount) {
                            edge.anchor = if (target < GridColumns) titleLead else 0f
                            edge.row = target / GridColumns
                            val req = requesters[target]
                            step[0]?.cancel()
                            step[0] = scope.launch {
                                if (req.requestFocus()) return@launch
                                val item = if (target < GridColumns) 0 else target + TitleLead
                                grid.animateScrollToItem(item)
                                repeat(8) {
                                    if (req.requestFocus()) return@launch
                                    delay(32)
                                }
                            }
                        }
                    },
                    onFocus = {
                        edge.anchor = if (index < GridColumns) titleLead else 0f
                        edge.row = index / GridColumns
                        onPosterTarget(index)
                    },
                    onLeftEdge = {
                        onPosterTarget(index)
                        onReachMenu()
                    },
                )
        }
    }
    }
    }
}

@Composable
private fun TvAllCell(
    movie: Movie,
    coverW: Int,
    coverH: Int,
    focus: FocusRequester,
    allow: Boolean,
    topInset: Dp,
    edgeLeft: Boolean,
    edgeRight: Boolean,
    onOpen: () -> Unit,
    onFocus: () -> Unit,
    onLeftEdge: () -> Unit,
    onVertical: (Int) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(160),
        label = "poster",
    )
    val cover = movie.posterUrl?.takeIf { it.isNotBlank() }
    var missing by remember(movie.id, cover) { mutableStateOf(cover == null) }
    val context = LocalContext.current
    val coverRequest = remember(cover, coverW, coverH) {
        ImageRequest.Builder(context)
            .data(cover)
            .size(coverW, coverH)
            .scale(Scale.FILL)
            .build()
    }
    Column(Modifier.fillMaxWidth().padding(top = topInset)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .focusRequester(focus)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                }
                .onPreviewKeyEvent { event ->
                    if (!focused) return@onPreviewKeyEvent false
                    val down = event.type == KeyEventType.KeyDown
                    val native = event.nativeKeyEvent
                    when (event.key) {
                        Key.DirectionLeft -> {
                            if (!edgeLeft) return@onPreviewKeyEvent false
                            if (!down || native.repeatCount > 0 || native.isLongPress) {
                                return@onPreviewKeyEvent true
                            }
                            onLeftEdge()
                            true
                        }
                        Key.DirectionUp -> {
                            if (!down || native.isLongPress) return@onPreviewKeyEvent true
                            onVertical(-GridColumns)
                            true
                        }
                        Key.DirectionDown -> {
                            if (!down || native.isLongPress) return@onPreviewKeyEvent true
                            onVertical(GridColumns)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (!down || native.repeatCount > 0 || native.isLongPress) {
                                return@onPreviewKeyEvent true
                            }
                            onOpen()
                            true
                        }
                        else -> false
                    }
                }
                .focusProperties {
                    canFocus = allow
                    if (edgeLeft) left = FocusRequester.Cancel
                    if (edgeRight) right = FocusRequester.Cancel
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                }
                .focusable()
                .border(
                    width = 2.dp,
                    color = if (focused) Color.White else Color.Transparent,
                    shape = PosterShape,
                )
                .clip(PosterShape)
                .background(Color(0xFF2A2A2E))
                .clickable(onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            if (!missing) {
                AsyncImage(
                    model = coverRequest,
                    contentDescription = stringResource(R.string.poster_content_description, movie.title),
                    contentScale = ContentScale.Crop,
                    onError = { missing = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (missing) {
                Icon(
                    imageVector = ShellIcons.trailers,
                    contentDescription = stringResource(R.string.poster_content_description, movie.title),
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        val caption = CellCaption
        Text(
            text = movie.title,
            color = Color.White,
            fontSize = 13.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            style = caption,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        )
        if (movie.year != null && movie.year > 0) {
            Text(
                text = movie.year.toString(),
                color = CinemaMuted,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                style = caption,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 1.dp),
            )
        }
    }
}

internal class TvShelfListViewModel(
    private val container: AppContainer,
    private val rail: TvRail,
) : ViewModel() {
    private val pages = ShelfPages()
    var movies by mutableStateOf(rail.movies)
        private set
    var loading by mutableStateOf(false)
        private set
    var end by mutableStateOf(rail.query == null)
        private set
    private var queued = false
    private var failed = false

    init {
        if (rail.query != null && rail.movies.isNotEmpty()) {
            pages.remember(rail.movies)
        }
        loadMore()
    }

    fun loadMore(force: Boolean = false) {
        val query = rail.query ?: return
        if (end) return
        if (failed && !force) return
        if (loading) {
            queued = true
            return
        }
        failed = false
        queued = false
        loading = true
        viewModelScope.launch {
            try {
                var skips = 0
                while (true) {
                    var stop = true
                    val page = pages.page + 1
                    container.getShelfMovies.paged(query, page)
                        .onSuccess { batch ->
                            val take = pages.advance(batch.movies, hasMore = batch.hasMore, paged = true)
                            when {
                                take.again && skips + 1 >= ShelfOverlapSkips -> {
                                    skips++
                                    end = true
                                }
                                take.again -> {
                                    skips++
                                    stop = false
                                }
                                else -> {
                                    movies = movies + take.fresh
                                    end = take.end
                                }
                            }
                        }
                        .onFailure {
                            failed = true
                            stop = true
                        }
                    if (stop) break
                }
            } finally {
                loading = false
                if (queued && !end && !failed) {
                    queued = false
                    loadMore()
                } else {
                    queued = false
                }
            }
        }
    }

    class Factory(
        private val container: AppContainer,
        private val rail: TvRail,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TvShelfListViewModel(container, rail) as T
    }
}
