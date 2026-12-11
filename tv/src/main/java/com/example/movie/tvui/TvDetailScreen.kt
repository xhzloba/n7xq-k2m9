package com.example.movie.tvui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.movie.R
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.CastMember
import com.example.movie.domain.model.ContentKind
import com.example.movie.domain.model.FranchiseTrailer
import com.example.movie.domain.model.Movie
import com.example.movie.domain.model.MovieDetail
import com.example.movie.domain.model.WatchCheck
import com.example.movie.domain.model.resumeClock
import com.example.movie.domain.model.toSaved
import com.example.movie.presentation.common.BookmarkOutline
import com.example.movie.presentation.shell.ShellIcons
import com.example.movie.presentation.common.ImdbScore
import com.example.movie.presentation.common.KpScore
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class DetailSpot {
    var section: Int = 0
    var index: Int = 0
    val place = HashMap<Int, Int>()
    val jump = HashMap<Int, (Int) -> Unit>()
}

private class DetailPin(var top: Boolean, var freeze: Boolean = false)

private val CastPhoto = 128.dp
private val PosterH = 176.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvDetailColumn(
    movie: Movie,
    width: Dp,
    visible: Boolean,
    menuFocused: Boolean,
    onOpenMovie: (Movie) -> Unit,
    onReachMenu: () -> Unit,
    onClose: () -> Unit,
    backGuard: LongArray,
    spot: DetailSpot,
    onOpenPerson: (CastMember) -> Unit = {},
    onOpenDirector: (CastMember) -> Unit = {},
    live: Boolean = true,
    onLoaded: (MovieDetail) -> Unit,
    onMiss: () -> Unit = {},
    trailerOn: Boolean = false,
    onPlayTrailer: (FranchiseTrailer) -> Unit = {},
    onStopTrailer: () -> Unit = {},
    header: @Composable (Modifier, MovieDetail?, TvWatchAction, List<TvRoundAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val scroll = rememberScrollState()
    val scrollMarks = remember { HashMap<String, Int>() }
    val pin = remember { DetailPin(spot.section == 0) }
    val pinnedMovie = remember { arrayOf<String?>(null) }
    val detailCache = remember { HashMap<String, MovieDetail>() }
    SideEffect {
        val previous = pinnedMovie[0]
        if (previous == movie.id) return@SideEffect
        if (previous != null) scrollMarks[previous] = scroll.value
        pinnedMovie[0] = movie.id
        pin.top = spot.section == 0
        pin.freeze = spot.section != 0
    }
    LaunchedEffect(movie.id) {
        if (spot.section == 0) {
            pin.freeze = false
            scroll.scrollTo(0)
            return@LaunchedEffect
        }
        pin.freeze = true
        val marked = scrollMarks[movie.id] ?: return@LaunchedEffect
        for (attempt in 0 until 40) {
            if (!pin.freeze) return@LaunchedEffect
            val max = scroll.maxValue
            if (max > 0) {
                val target = marked.coerceAtMost(max)
                if (scroll.value != target) scroll.scrollTo(target)
                if (max >= marked && scroll.value == target) return@LaunchedEffect
            }
            delay(40)
        }
    }
    var detail by remember(movie.id) { mutableStateOf(detailCache[movie.id]) }
    LaunchedEffect(movie.id) {
        val loaded = container.getMovieDetail(movie.id).getOrNull()
        if (loaded == null) {
            onMiss()
            return@LaunchedEffect
        }
        detailCache[movie.id] = loaded
        detail = loaded
        onLoaded(loaded)
        val check = container.watchCheck(
            movie.id,
            loaded.title.ifBlank { movie.title },
            loaded.year ?: movie.year,
        )
        val franchise = (check as? WatchCheck.Ready)?.franchise ?: return@LaunchedEffect
        val full = loaded.copy(franchise = franchise)
        detailCache[movie.id] = full
        detail = full
    }
    val loaded = detail
    val cast = loaded?.cast.orEmpty()
    val similar = loaded?.similar.orEmpty()
    val sequels = loaded?.sequels.orEmpty()
    val overview = loaded?.overview?.takeIf { it.isNotBlank() } ?: movie.overview
    val director = (loaded?.director?.takeIf { it.isNotBlank() } ?: movie.director)
        .substringBefore(',')
        .trim()
    val watch = remember { FocusRequester() }
    val favorite = remember { FocusRequester() }
    val trailer = remember { FocusRequester() }
    val seen = remember { FocusRequester() }
    val torrent = remember { FocusRequester() }
    val overviewLead = remember { FocusRequester() }
    val directorFocus = remember { FocusRequester() }
    val castLead = remember { FocusRequester() }
    val similarLead = remember { FocusRequester() }
    val sequelLead = remember { FocusRequester() }
    val context = LocalContext.current
    fun favoriteNotice(added: Boolean) {
        val text = context.getString(if (added) R.string.notice_tv_saved else R.string.notice_tv_removed)
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
    fun watchedNotice(added: Boolean) {
        val series = movie.kind == ContentKind.Series ||
            movie.type.equals("serial", true) ||
            movie.type.equals("series", true) ||
            movie.type.equals("tv", true)
        val text = context.getString(
            when {
                added && series -> R.string.notice_watched_series
                added -> R.string.notice_watched_movie
                series -> R.string.notice_watched_series_off
                else -> R.string.notice_watched_movie_off
            },
        )
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
    val savedIds by container.favorites.ids.collectAsStateWithLifecycle()
    val resumeItems by container.resume.items.collectAsStateWithLifecycle()
    val continued = resumeItems.firstOrNull { it.id == movie.id }?.let { item ->
        TvWatchResume(item.positionMs, item.season, item.episode)
    }
    val watchedIds by container.watched.ids.collectAsStateWithLifecycle()
    val clips = loaded?.franchise?.trailers.orEmpty()
    var reading by remember(movie.id) { mutableStateOf(false) }
    var torrents by remember(movie.id) { mutableStateOf(false) }
    var picking by remember(movie.id) { mutableStateOf(false) }
    var online by remember(movie.id) { mutableStateOf(false) }
    var action by remember(movie.id) { mutableIntStateOf(0) }
    var section by remember(movie.id) { mutableIntStateOf(spot.section) }
    val scope = rememberCoroutineScope()
    fun dockOf(index: Int): FocusRequester = when (index) {
        1 -> favorite
        2 -> trailer
        3 -> seen
        4 -> torrent
        else -> watch
    }
    fun dockOn(index: Int): Boolean = index != 2 || clips.isNotEmpty()
    fun dockStep(index: Int, step: Int): FocusRequester? {
        val order = listOf(1, 2, 3, 4).filter(::dockOn)
        val at = order.indexOf(index)
        if (at < 0) return null
        return order.getOrNull(at + step)?.let(::dockOf)
    }
    fun playClip(item: FranchiseTrailer) {
        picking = false
        onPlayTrailer(item)
    }
    fun dockModifier(index: Int): Modifier {
        val enabled = dockOn(index)
        return Modifier
            .focusRequester(dockOf(index))
            .onFocusChanged {
                if (!it.isFocused || pin.freeze) return@onFocusChanged
                action = index
                section = 0
                spot.section = 0
                pin.top = true
                scope.launch { scroll.animateScrollTo(0) }
            }
            .focusProperties {
                canFocus = live && enabled
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
                left = dockStep(index, -1) ?: watch
                right = dockStep(index, 1) ?: FocusRequester.Cancel
            }
    }
    var lastStep by remember { mutableLongStateOf(0L) }
    val stops = buildList {
        add(0 to watch)
        if (overview.isNotBlank()) add(1 to overviewLead)
        if (director.isNotBlank()) add(6 to directorFocus)
        if (cast.isNotEmpty()) add(2 to castLead)
        if (similar.isNotEmpty()) add(4 to similarLead)
        if (sequels.isNotEmpty()) add(5 to sequelLead)
    }
    val view = LocalView.current
    val keep = with(LocalDensity.current) { 48.dp.toPx() }
    val edge = remember(keep) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (pin.top || pin.freeze) return 0f
                val trailing = offset + size
                if (offset >= 0f && trailing <= containerSize) return 0f
                val floor = containerSize - keep
                return trailing - floor
            }
        }
    }
    BackHandler(enabled = visible && !menuFocused) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - backGuard[0] < 400L) return@BackHandler
        backGuard[0] = now
        when {
            online -> view.post {
                runCatching { watch.requestFocus() }
                online = false
            }
            torrents -> view.post {
                runCatching { torrent.requestFocus() }
                torrents = false
            }
            picking -> view.post {
                runCatching { trailer.requestFocus() }
                picking = false
            }
            reading -> view.post { reading = false }
            trailerOn -> view.post { onStopTrailer() }
            else -> view.post { onClose() }
        }
    }
    LaunchedEffect(movie.id, visible, detail, cast.size, similar.size, sequels.size) {
        if (!visible || menuFocused || torrents || picking || online) return@LaunchedEffect
        val place = spot.section
        val rowReady = when (place) {
            2 -> cast.isNotEmpty()
            4 -> similar.isNotEmpty()
            5 -> sequels.isNotEmpty()
            else -> false
        }
        if (rowReady) {
            if (!pin.freeze) return@LaunchedEffect
            val lead = when (place) {
                2 -> castLead
                4 -> similarLead
                5 -> sequelLead
                else -> return@LaunchedEffect
            }
            repeat(40) {
                if (!pin.freeze) return@LaunchedEffect
                if (runCatching { lead.requestFocus() }.getOrNull() == true) {
                    section = place
                    return@LaunchedEffect
                }
                delay(50)
            }
            return@LaunchedEffect
        }
        if (detail == null && place != 0 && place != 1) return@LaunchedEffect
        // Догрузка карточки не возвращает фокус на «Смотреть», если уже ушли на иконку.
        if (place == 0 && action != 0) return@LaunchedEffect
        val target = when {
            place == 6 && director.isNotBlank() -> directorFocus
            place == 1 && overview.isNotBlank() -> overviewLead
            else -> watch
        }
        val wantTop = target === watch
        pin.top = wantTop
        var landed = false
        repeat(8) {
            if (menuFocused) return@LaunchedEffect
            if (place == 0 && action != 0) return@LaunchedEffect
            val moved = runCatching { target.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) {
                landed = true
                return@LaunchedEffect
            }
            delay(40)
        }
        if (!landed && wantTop) pin.top = false
    }
    var rails by remember(movie.id) { mutableStateOf(true) }
    var wasPlaying by remember(movie.id) { mutableStateOf(false) }
    LaunchedEffect(live) {
        if (!live) {
            rails = false
            wasPlaying = true
            return@LaunchedEffect
        }
        if (!wasPlaying) return@LaunchedEffect
        wasPlaying = false
        pin.top = true
        section = 0
        spot.section = 0
        scroll.scrollTo(0)
        for (attempt in 0 until 8) {
            if (runCatching { watch.requestFocus() }.getOrNull() == true) break
            delay(32)
        }
        rails = true
        delay(48)
        if (section == 0 && pin.top && !torrents && !picking && !online) {
            runCatching { dockOf(action).requestFocus() }
        }
    }
    var wasReading by remember(movie.id) { mutableStateOf(false) }
    LaunchedEffect(reading) {
        val closing = wasReading && !reading
        wasReading = reading
        if (!closing) return@LaunchedEffect
        repeat(8) {
            val moved = runCatching { overviewLead.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(32)
        }
    }
    var wasOnline by remember(movie.id) { mutableStateOf(false) }
    LaunchedEffect(online) {
        val closing = wasOnline && !online
        wasOnline = online
        if (!closing) return@LaunchedEffect
        repeat(8) {
            val moved = runCatching { watch.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(32)
        }
    }
    var wasTorrents by remember(movie.id) { mutableStateOf(false) }
    LaunchedEffect(torrents) {
        val closing = wasTorrents && !torrents
        wasTorrents = torrents
        if (!closing) return@LaunchedEffect
        repeat(8) {
            val moved = runCatching { torrent.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(32)
        }
    }
    Box(modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides edge) {
    Column(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (!live) return@onPreviewKeyEvent false
                if (event.key == Key.Back || event.key == Key.Escape) {
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - backGuard[0] < 400L) return@onPreviewKeyEvent true
                    backGuard[0] = now
                    when {
                        online -> view.post {
                            runCatching { watch.requestFocus() }
                            online = false
                        }
                        torrents -> view.post {
                            runCatching { torrent.requestFocus() }
                            torrents = false
                        }
                        picking -> view.post {
                            runCatching { trailer.requestFocus() }
                            picking = false
                        }
                        reading -> view.post { reading = false }
                        trailerOn -> view.post { onStopTrailer() }
                        else -> view.post { onClose() }
                    }
                    return@onPreviewKeyEvent true
                }
                if ((online || torrents || picking) && event.key == Key.DirectionLeft) {
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    val native = event.nativeKeyEvent
                    if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                    val lead = when {
                        online -> watch
                        picking -> trailer
                        else -> torrent
                    }
                    view.post {
                        runCatching { lead.requestFocus() }
                        online = false
                        torrents = false
                        picking = false
                    }
                    return@onPreviewKeyEvent true
                }
                if (online || torrents || picking) return@onPreviewKeyEvent true
                if (reading) return@onPreviewKeyEvent false
                val vertical = event.key == Key.DirectionDown || event.key == Key.DirectionUp
                val open = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                if (open && section == 1 && overview.isNotBlank()) {
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    val native = event.nativeKeyEvent
                    if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                    reading = true
                    return@onPreviewKeyEvent true
                }
                if (!vertical) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                val native = event.nativeKeyEvent
                val now = android.os.SystemClock.uptimeMillis()
                if (native.repeatCount > 0 && now - lastStep < 160L) return@onPreviewKeyEvent true
                lastStep = now
                val index = stops.indexOfFirst { it.first == section }.let { if (it < 0) 0 else it }
                val step = if (event.key == Key.DirectionDown) 1 else -1
                val next = stops.getOrNull(index + step) ?: return@onPreviewKeyEvent true
                pin.freeze = false
                if (next.first == 0 || (next.first == 1 && step < 0)) {
                    pin.top = true
                    val lead = if (next.first != 0) overviewLead else dockOf(if (dockOn(action)) action else 0)
                    scope.launch {
                        scroll.animateScrollTo(0)
                        val landed = runCatching { lead.requestFocus() }.getOrNull() == true
                        if (landed) section = next.first else pin.top = false
                    }
                    return@onPreviewKeyEvent true
                }
                pin.top = false
                if (next.first == 2 || next.first == 4 || next.first == 5) {
                    val saved = spot.place[next.first] ?: 0
                    spot.index = saved
                    spot.jump[next.first]?.invoke(saved)
                    section = next.first
                    spot.section = next.first
                    return@onPreviewKeyEvent true
                }
                val moved = runCatching { next.second.requestFocus() }
                if (moved.isSuccess && moved.getOrNull() != false) section = next.first
                true
            }
            .verticalScroll(scroll)
            .padding(top = 52.dp, bottom = 72.dp),
    ) {
        Box(Modifier.padding(start = TvRailInset)) {
        header(
            Modifier
                .focusRequester(watch)
                .onPreviewKeyEvent { event ->
                    if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    val native = event.nativeKeyEvent
                    if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                    onReachMenu()
                    true
                }
                .onFocusChanged {
                    if (!it.isFocused || pin.freeze) return@onFocusChanged
                    action = 0
                    section = 0
                    spot.section = 0
                    pin.top = true
                    scope.launch { scroll.animateScrollTo(0) }
                }
                .focusProperties {
                    canFocus = live
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                    left = FocusRequester.Cancel
                    right = listOf(1, 2, 3, 4).firstOrNull(::dockOn)?.let(::dockOf)
                        ?: FocusRequester.Cancel
                },
            loaded,
            TvWatchAction(
                open = online,
                wide = section != 0 || action == 0,
                resume = continued,
                onOpen = {
                    onStopTrailer()
                    torrents = false
                    picking = false
                    online = true
                },
            ),
            listOf(
                TvRoundAction(
                    label = stringResource(R.string.nav_saved),
                    on = movie.id in savedIds,
                    enabled = true,
                    focus = dockModifier(1),
                    mark = TvRoundMark.Save,
                    onClick = {
                        val adding = movie.id !in container.favorites.ids.value
                        if (adding) {
                            val still = movie.backdropUrl?.takeIf { it.isNotBlank() }
                                ?: loaded?.backdrops?.firstOrNull { it.isNotBlank() }
                            container.favorites.toggle(movie.toSaved().copy(backdropUrl = still))
                            container.watched.remove(movie.id)
                            favoriteNotice(true)
                        } else {
                            container.favorites.remove(movie.id)
                            favoriteNotice(false)
                        }
                    },
                ),
                TvRoundAction(
                    label = stringResource(R.string.franchise_trailers),
                    on = trailerOn,
                    enabled = clips.isNotEmpty(),
                    focus = dockModifier(2),
                    mark = TvRoundMark.Trailer,
                    onClick = {
                        when (clips.size) {
                            0 -> Unit
                            1 -> playClip(clips.first())
                            else -> {
                                online = false
                                torrents = false
                                picking = true
                            }
                        }
                    },
                ),
                TvRoundAction(
                    label = stringResource(R.string.section_watched),
                    on = movie.id in watchedIds,
                    enabled = true,
                    focus = dockModifier(3),
                    mark = TvRoundMark.Seen,
                    onClick = {
                        val adding = movie.id !in container.watched.ids.value
                        if (adding) {
                            val still = movie.backdropUrl?.takeIf { it.isNotBlank() }
                                ?: loaded?.backdrops?.firstOrNull { it.isNotBlank() }
                            container.watched.add(movie.toSaved().copy(backdropUrl = still))
                            container.favorites.remove(movie.id)
                            container.resume.resetProgress(movie.id)
                            watchedNotice(true)
                        } else {
                            container.watched.remove(movie.id)
                            watchedNotice(false)
                        }
                    },
                ),
                TvRoundAction(
                    label = stringResource(R.string.tv_torrents),
                    on = torrents,
                    enabled = true,
                    focus = dockModifier(4),
                    mark = TvRoundMark.Magnet,
                    onClick = {
                        onStopTrailer()
                        online = false
                        picking = false
                        torrents = true
                    },
                ),
            ),
        )
        }
        if (overview.isNotBlank() || director.isNotBlank()) {
            Spacer(Modifier.height(22.dp))
            TvOverviewBlock(
                text = overview,
                director = director,
                width = width,
                lead = overviewLead,
                directorFocus = directorFocus,
                live = live,
                onOpen = { reading = true },
                onOpenDirector = {
                    val person = cast.personNamed(director)
                        ?: CastMember(id = director, name = director, photoUrl = null)
                    onOpenDirector(person)
                },
                onReachMenu = onReachMenu,
                onSection = {
                    section = 1
                    spot.section = 1
                },
                onDirector = {
                    section = 6
                    spot.section = 6
                },
            )
        }
        if (cast.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            TvPeopleRow(
                title = stringResource(R.string.section_cast),
                people = cast,
                up = FocusRequester.Cancel,
                down = FocusRequester.Cancel,
                lead = castLead,
                live = live && rails,
                pinned = { pin.top },
                grab = spot.section == 2,
                start = spot.index,
                arm = { spot.jump[2] = it },
                onReachMenu = onReachMenu,
                onSection = { index ->
                    section = 2
                    spot.section = 2
                    spot.index = index
                    spot.place[2] = index
                },
                onOpen = onOpenPerson,
            )
        }
        if (similar.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            TvDetailRail(
                title = stringResource(R.string.section_similar),
                movies = similar,
                up = FocusRequester.Cancel,
                down = FocusRequester.Cancel,
                lead = similarLead,
                live = live && rails,
                pinned = { pin.top },
                grab = spot.section == 4,
                start = spot.index,
                arm = { spot.jump[4] = it },
                onSection = { index ->
                    section = 4
                    spot.section = 4
                    spot.index = index
                    spot.place[4] = index
                },
                onOpen = onOpenMovie,
                onReachMenu = onReachMenu,
            )
        }
        if (sequels.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            TvDetailRail(
                title = stringResource(R.string.section_sequels),
                movies = sequels,
                up = FocusRequester.Cancel,
                down = FocusRequester.Cancel,
                lead = sequelLead,
                live = live && rails,
                pinned = { pin.top },
                grab = spot.section == 5,
                start = spot.index,
                arm = { spot.jump[5] = it },
                onSection = { index ->
                    section = 5
                    spot.section = 5
                    spot.index = index
                    spot.place[5] = index
                },
                onOpen = onOpenMovie,
                onReachMenu = onReachMenu,
            )
        }
    }
    }
        if (reading && overview.isNotBlank()) {
            TvOverviewPlate(overview) { reading = false }
        }
        if (visible && picking && clips.isNotEmpty()) {
            TvTrailerPlate(
                items = clips,
                onPick = ::playClip,
                onClose = {
                    runCatching { trailer.requestFocus() }
                    picking = false
                },
            )
        }
        if (visible && torrents) {
            TvTorrentsPlate(movie.id, movie.title) {
                runCatching { torrent.requestFocus() }
                torrents = false
            }
        }
        if (visible && online) {
            TvWatchPlate(
                movieId = movie.id,
                title = movie.title,
                year = movie.year,
                logoUrl = loaded?.logoUrl?.takeIf { it.isNotBlank() } ?: movie.logoUrl,
                posterUrl = movie.posterUrl,
                backdropUrl = loaded?.backdrops?.firstOrNull { it.isNotBlank() }
                    ?: movie.backdropUrl,
                type = movie.type,
            ) {
                runCatching { watch.requestFocus() }
                online = false
            }
        }
    }
}

@Composable
internal fun TvScoreRow(imdb: Float?, kp: Float?) {
    if (imdb == null && kp == null) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (imdb != null) {
            ImdbScore(
                score = imdb,
                color = Color.White.copy(alpha = 0.92f),
                iconHeight = 12.dp,
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
            )
        }
        if (kp != null) {
            KpScore(
                score = kp,
                color = Color.White.copy(alpha = 0.92f),
                iconSize = 12.dp,
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
            )
        }
        if (imdb != null && kp != null) {
            TvScoreBlend(((imdb + kp) * 5f).roundToInt().coerceIn(0, 100))
        }
    }
}

@Composable
private fun TvScoreBlend(percent: Int) {
    val high = percent >= 60
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(if (high) R.drawable.ic_rating_high else R.drawable.ic_rating_low),
            contentDescription = null,
            modifier = Modifier
                .height(13.dp)
                .aspectRatio(if (high) 42f / 48f else 52f / 48f),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$percent%",
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Normal,
        )
    }
}

internal enum class TvRoundMark { Save, Trailer, Seen, Magnet }

private val SavedGold = Color(0xFFE0A24A)

internal class TvRoundAction(
    val label: String,
    val on: Boolean,
    val enabled: Boolean,
    val focus: Modifier,
    val mark: TvRoundMark,
    val onClick: () -> Unit,
)

private val WatchMark: ImageVector = ImageVector.Builder(
    name = "WatchMark",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(4f, 3f)
        lineTo(21f, 12f)
        lineTo(4f, 21f)
        close()
    }
}.build()

@Composable
internal fun TvWatchButton(
    modifier: Modifier = Modifier,
    wide: Boolean = true,
    resume: TvWatchResume? = null,
    onClick: () -> Unit = {},
) {
    val label = if (resume == null) {
        stringResource(R.string.watch_now)
    } else {
        val clock = resumeClock(resume.positionMs)
        val season = resume.season
        val episode = resume.episode
        if (season != null && episode != null) {
            stringResource(R.string.watch_resume) + " · $season×$episode · " + clock
        } else {
            stringResource(R.string.watch_resume) + " · " + clock
        }
    }
    val shape = RoundedCornerShape(percent = 50)
    val ink = if (wide) Color.Black else Color.White
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
    Row(
        modifier
            .height(26.dp)
            .shadow(if (wide) 16.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(if (wide) Color.White else Color.White.copy(alpha = 0.14f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .then(if (wide) Modifier.padding(horizontal = 12.dp) else Modifier.width(26.dp)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (resume == null) WatchMark else ShellIcons.history,
            contentDescription = label,
            tint = ink,
            modifier = Modifier.size(if (resume == null) 18.dp else 16.dp),
        )
        if (wide) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = ink,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
    }
}

@Composable
internal fun TvRoundButton(
    action: TvRoundAction,
) {
    var focused by remember { mutableStateOf(false) }
    val savedOn = action.mark == TvRoundMark.Save && action.on
    val seenOn = action.mark == TvRoundMark.Seen && action.on
    val ink = when {
        !action.enabled -> Color.White.copy(alpha = 0.28f)
        focused -> Color.Black
        savedOn -> SavedGold
        seenOn -> TvTelegramCheck
        else -> Color.White
    }
    val shape = RoundedCornerShape(percent = 50)
    val glyph = Modifier.size(14.dp)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
    Row(
        action.focus
            .height(26.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(
                when {
                    !action.enabled -> Color.White.copy(alpha = 0.06f)
                    focused -> Color.White
                    savedOn -> SavedGold.copy(alpha = 0.22f)
                    seenOn -> TvTelegramCheck.copy(alpha = 0.22f)
                    action.on -> Color.White.copy(alpha = 0.24f)
                    else -> Color.White.copy(alpha = 0.14f)
                },
            )
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                enabled = action.enabled,
                onClick = action.onClick,
            )
            .then(if (focused) Modifier.padding(horizontal = 10.dp) else Modifier.width(26.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when (action.mark) {
            TvRoundMark.Save -> Icon(
                imageVector = if (action.on) ShellIcons.saved else BookmarkOutline,
                contentDescription = action.label,
                tint = ink,
                modifier = glyph,
            )
            TvRoundMark.Trailer -> Icon(
                imageVector = ShellIcons.trailers,
                contentDescription = action.label,
                tint = ink,
                modifier = glyph,
            )
            TvRoundMark.Seen -> Icon(
                imageVector = if (action.on) TvTelegramChecks else Icons.Filled.Check,
                contentDescription = action.label,
                tint = if (action.on) TvTelegramCheck else ink,
                modifier = if (action.on) Modifier.size(16.dp) else glyph,
            )
            TvRoundMark.Magnet -> Icon(
                painter = painterResource(R.drawable.ic_action_magnet),
                contentDescription = action.label,
                tint = ink,
                modifier = glyph,
            )
        }
        if (focused) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = action.label,
                color = ink,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
    }
}

@Composable
private fun TvTrailerPlate(
    items: List<FranchiseTrailer>,
    onPick: (FranchiseTrailer) -> Unit,
    onClose: () -> Unit,
) {
    TvPlateOpen()
    val requesters = remember(items) { List(items.size) { FocusRequester() } }
    LaunchedEffect(items) {
        val first = requesters.firstOrNull() ?: return@LaunchedEffect
        repeat(8) {
            if (runCatching { first.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            delay(32)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = 28.dp, end = 28.dp, bottom = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            Modifier
                .width(360.dp)
                .border(1.dp, Color.White.copy(alpha = 0.16f), PosterShape)
                .clip(PosterShape)
                .background(Color(0xFF0C0C0C))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.franchise_trailers),
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            items.forEachIndexed { index, item ->
                var focused by remember(item.url) { mutableStateOf(false) }
                val label = item.name.ifBlank { stringResource(R.string.franchise_trailers) }
                Text(
                    text = label,
                    color = if (focused) Color.Black else Color.White,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(requesters[index])
                        .onFocusChanged { focused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            val back = event.key == Key.DirectionLeft ||
                                event.key == Key.Back ||
                                event.key == Key.Escape
                            val ok = event.key == Key.DirectionCenter ||
                                event.key == Key.Enter ||
                                event.key == Key.NumPadEnter
                            if (!back && !ok) return@onPreviewKeyEvent false
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                            val native = event.nativeKeyEvent
                            if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                            if (back) onClose() else onPick(item)
                            true
                        }
                        .focusProperties {
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                            up = requesters.getOrNull(index - 1) ?: FocusRequester.Cancel
                            down = requesters.getOrNull(index + 1) ?: FocusRequester.Cancel
                        }
                        .focusable()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (focused) Color.White else Color.Transparent)
                        .clickable(
                            interactionSource = remember(item.url) {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            },
                            indication = null,
                            onClick = { onPick(item) },
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvPeopleRow(
    title: String,
    people: List<CastMember>,
    up: FocusRequester,
    down: FocusRequester,
    lead: FocusRequester,
    live: Boolean,
    pinned: () -> Boolean,
    grab: Boolean,
    start: Int,
    arm: ((Int) -> Unit) -> Unit,
    onReachMenu: () -> Unit,
    onSection: (Int) -> Unit,
    onOpen: (CastMember) -> Unit,
) {
    val identity = people.firstOrNull()?.let { it.id to it.name }
    val listState = remember(identity) { LazyListState() }
    val scope = rememberCoroutineScope()
    val peers = remember(identity) { List((people.size - 1).coerceAtLeast(0)) { FocusRequester() } }
    val requester: (Int) -> FocusRequester = { index -> if (index == 0) lead else peers[index - 1] }
    var focusedIndex by remember(identity) { mutableIntStateOf(start.coerceIn(0, (people.size - 1).coerceAtLeast(0))) }
    var rowFocused by remember(identity) { mutableStateOf(false) }
    var riding by remember(identity) { mutableStateOf(false) }
    SideEffect {
        arm { raw ->
            if (!live || people.isEmpty()) return@arm
            val index = raw.coerceIn(0, people.lastIndex)
            focusedIndex = index
            val target = requester(index)
            val moved = runCatching { target.requestFocus() }.getOrNull() == true
            if (moved) return@arm
            scope.launch {
                listState.scrollToItem(index)
                repeat(12) {
                    if (runCatching { target.requestFocus() }.getOrNull() == true) return@launch
                    delay(24)
                }
            }
        }
    }
    LaunchedEffect(grab, people.size, live) {
        if (!live || !grab || people.isEmpty()) return@LaunchedEffect
        val index = start.coerceIn(0, people.lastIndex)
        focusedIndex = index
        repeat(8) {
            val target = requester(index)
            if (runCatching { target.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            listState.scrollToItem(index)
            delay(32)
        }
    }
    LaunchedEffect(focusedIndex, rowFocused, live) {
        if (!live || pinned() || !rowFocused || people.isEmpty()) {
            riding = false
            return@LaunchedEffect
        }
        val enter = !riding
        riding = true
        val parked = listState.firstVisibleItemIndex == focusedIndex &&
            listState.firstVisibleItemScrollOffset == 0
        if (enter && parked) return@LaunchedEffect
        listState.animateScrollToItem(focusedIndex.coerceIn(0, people.lastIndex))
    }
    SectionTitle(title, Modifier.padding(start = TvRailInset))
    Spacer(Modifier.height(12.dp))
    CompositionLocalProvider(LocalBringIntoViewSpec provides StillPoster) {
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(start = TvRailInset, end = 48.dp, top = 8.dp, bottom = 8.dp),
        userScrollEnabled = false,
        modifier = Modifier
            .fillMaxWidth()
            .height(CastPhoto + 8.dp + 32.dp + 16.dp)
            .onFocusChanged { rowFocused = it.hasFocus },
    ) {
        itemsIndexed(people, key = { _, person -> person.id to person.name }) { index, person ->
            var focused by remember { mutableStateOf(false) }
            Column(
                modifier = Modifier
                    .width(CastPhoto)
                    .onPreviewKeyEvent { if (!pinned()) false else it.type == KeyEventType.KeyDown }
                    .focusRequester(requester(index))
                    .rowMove(index, people.lastIndex, requester, listState, onReachMenu)
                    .onFocusChanged {
                        focused = it.isFocused && !pinned()
                        if (!it.isFocused || pinned()) return@onFocusChanged
                        onSection(index)
                        focusedIndex = index
                    }
                    .onPreviewKeyEvent { event ->
                        val open = event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter
                        if (!open) return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val native = event.nativeKeyEvent
                        if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                        onOpen(person)
                        true
                    }
                    .focusProperties {
                        canFocus = live
                        this.up = up
                        this.down = down
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    }
                    .focusable(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PersonPhoto(person.photoUrl, person.name, focused)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = person.name,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.height(32.dp),
                )
            }
        }
    }
    }
}

@Composable
private fun PersonPhoto(url: String?, name: String, focused: Boolean) {
    var failed by remember(url) { mutableStateOf(url.isNullOrBlank()) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(160), label = "cast")
    Box(
        modifier = Modifier
            .size(CastPhoto)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(2.dp, if (focused) Color.White else Color.Transparent, CircleShape)
            .padding(if (focused) 0.dp else 2.dp)
            .clip(CircleShape)
            .background(Color(0xFF2A2A2E)),
        contentAlignment = Alignment.Center,
    ) {
        if (!failed) {
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = name.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvDetailRail(
    title: String,
    movies: List<Movie>,
    up: FocusRequester,
    down: FocusRequester,
    lead: FocusRequester,
    live: Boolean,
    pinned: () -> Boolean,
    grab: Boolean,
    start: Int,
    arm: ((Int) -> Unit) -> Unit,
    onOpen: (Movie) -> Unit,
    onReachMenu: () -> Unit,
    onSection: (Int) -> Unit,
) {
    val identity = movies.firstOrNull()?.id
    val listState = remember(identity) { LazyListState() }
    val scope = rememberCoroutineScope()
    val peers = remember(identity) { List((movies.size - 1).coerceAtLeast(0)) { FocusRequester() } }
    val requester: (Int) -> FocusRequester = { index -> if (index == 0) lead else peers[index - 1] }
    var focusedIndex by remember(identity) { mutableIntStateOf(start.coerceIn(0, (movies.size - 1).coerceAtLeast(0))) }
    var rowFocused by remember(identity) { mutableStateOf(false) }
    var riding by remember(identity) { mutableStateOf(false) }
    SideEffect {
        arm { raw ->
            if (!live || movies.isEmpty()) return@arm
            val index = raw.coerceIn(0, movies.lastIndex)
            focusedIndex = index
            val target = requester(index)
            val moved = runCatching { target.requestFocus() }.getOrNull() == true
            if (moved) return@arm
            scope.launch {
                listState.scrollToItem(index)
                repeat(12) {
                    if (runCatching { target.requestFocus() }.getOrNull() == true) return@launch
                    delay(24)
                }
            }
        }
    }
    LaunchedEffect(grab, movies.size, live) {
        if (!live || !grab || movies.isEmpty()) return@LaunchedEffect
        val index = start.coerceIn(0, movies.lastIndex)
        focusedIndex = index
        repeat(8) {
            val target = requester(index)
            if (runCatching { target.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            listState.scrollToItem(index)
            delay(32)
        }
    }
    LaunchedEffect(focusedIndex, rowFocused, live) {
        if (!live || pinned() || !rowFocused || movies.isEmpty()) {
            riding = false
            return@LaunchedEffect
        }
        val enter = !riding
        riding = true
        val parked = listState.firstVisibleItemIndex == focusedIndex &&
            listState.firstVisibleItemScrollOffset == 0
        if (enter && parked) return@LaunchedEffect
        listState.animateScrollToItem(focusedIndex.coerceIn(0, movies.lastIndex))
    }
    SectionTitle(title, Modifier.padding(start = TvRailInset))
    Spacer(Modifier.height(12.dp))
    val posterW = PosterH * 0.68f
    CompositionLocalProvider(LocalBringIntoViewSpec provides StillPoster) {
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(start = TvRailInset, end = 48.dp, top = 8.dp),
        userScrollEnabled = false,
        modifier = Modifier
            .fillMaxWidth()
            .height(PosterH + 8.dp + 6.dp + 16.dp + 1.dp + 14.dp)
            .onFocusChanged { rowFocused = it.hasFocus },
    ) {
        itemsIndexed(movies, key = { index, item -> "${item.id}#$index" }) { index, item ->
            var focused by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(160), label = "poster")
            Column(
                modifier = Modifier
                    .width(posterW)
                    .onPreviewKeyEvent { if (!pinned()) false else it.type == KeyEventType.KeyDown }
                    .focusRequester(requester(index))
                    .rowMove(index, movies.lastIndex, requester, listState, onReachMenu)
                    .onFocusChanged {
                        focused = it.isFocused && !pinned()
                        if (!it.isFocused || pinned()) return@onFocusChanged
                        onSection(index)
                        focusedIndex = index
                    }
                    .onPreviewKeyEvent { event ->
                        val open = event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter
                        if (!open) return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val native = event.nativeKeyEvent
                        if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                        onOpen(item)
                        true
                    }
                    .focusProperties {
                        canFocus = live
                        this.up = up
                        this.down = down
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    }
                    .focusable(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(PosterH)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .border(2.dp, if (focused) Color.White else Color.Transparent, PosterShape)
                        .clip(PosterShape)
                        .background(Color(0xFF2A2A2E)),
                ) {
                    val cover = item.posterUrl?.takeIf { it.isNotBlank() }
                    if (cover != null) {
                        AsyncImage(
                            model = cover,
                            contentDescription = stringResource(R.string.poster_content_description, item.title),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
                item.year?.let { year ->
                    Text(
                        text = year.toString(),
                        color = CinemaMuted,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 1.dp),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier,
    )
}

private fun List<CastMember>.personNamed(name: String): CastMember? {
    val key = name.personKey()
    if (key.isEmpty()) return null
    return firstOrNull { it.name.personKey() == key }
}

private fun String.personKey(): String = lowercase().replace(Regex("\\s+"), " ").trim()

@Composable
private fun TvOverviewBlock(
    text: String,
    director: String,
    width: Dp,
    lead: FocusRequester,
    directorFocus: FocusRequester,
    live: Boolean,
    onOpen: () -> Unit,
    onOpenDirector: () -> Unit,
    onReachMenu: () -> Unit,
    onSection: () -> Unit,
    onDirector: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = TvRailInset).width(width)) {
        if (text.isNotBlank()) {
            Text(
                text = text,
                color = Color.White.copy(alpha = 0.84f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .focusRequester(lead)
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onSection()
                    }
                    .onPreviewKeyEvent { event ->
                        val open = event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter
                        val left = event.key == Key.DirectionLeft
                        if (!open && !left) return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val native = event.nativeKeyEvent
                        if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                        if (left) onReachMenu() else onOpen()
                        true
                    }
                    .focusProperties {
                        canFocus = live
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                        left = FocusRequester.Cancel
                    }
                    .focusable()
                    .border(
                        width = 2.dp,
                        color = if (focused) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .padding(vertical = 2.dp),
            )
        }
        if (director.isNotBlank()) {
            var directorFocused by remember { mutableStateOf(false) }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.detail_director, director),
                color = if (directorFocused) Color.White else Color(0xFFA1A1A6),
                fontSize = 13.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .focusRequester(directorFocus)
                    .onFocusChanged {
                        directorFocused = it.isFocused
                        if (it.isFocused) onDirector()
                    }
                    .onPreviewKeyEvent { event ->
                        val open = event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter
                        val left = event.key == Key.DirectionLeft
                        if (!open && !left) return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val native = event.nativeKeyEvent
                        if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                        if (left) onReachMenu() else onOpenDirector()
                        true
                    }
                    .focusProperties {
                        canFocus = live
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                        left = FocusRequester.Cancel
                    }
                    .focusable()
                    .border(
                        width = 2.dp,
                        color = if (directorFocused) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .padding(vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun TvOverviewPlate(text: String, onClose: () -> Unit) {
    TvPlateOpen()
    val focus = remember { FocusRequester() }
    val view = LocalView.current
    LaunchedEffect(Unit) {
        repeat(8) {
            val moved = runCatching { focus.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(40)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = 28.dp, end = 28.dp, bottom = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            Modifier
                .width(272.dp)
                .fillMaxHeight()
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    val native = event.nativeKeyEvent
                    if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                    view.post { onClose() }
                    true
                }
                .focusProperties {
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                }
                .focusable()
                .border(1.dp, Color.White.copy(alpha = 0.16f), PosterShape)
                .clip(PosterShape)
                .background(Color(0xFF0C0C0C))
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(R.string.tv_overview),
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = text,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun Modifier.rowMove(
    index: Int,
    last: Int,
    requester: (Int) -> FocusRequester,
    listState: LazyListState,
    onMenu: () -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    return onPreviewKeyEvent { event ->
        val left = event.key == Key.DirectionLeft
        val right = event.key == Key.DirectionRight
        if (!left && !right) return@onPreviewKeyEvent false
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
        val next = index + if (left) -1 else 1
        if (next !in 0..last) {
            if (left) onMenu()
            return@onPreviewKeyEvent true
        }
        val target = requester(next)
        val moved = runCatching { target.requestFocus() }
        if (moved.isFailure || moved.getOrNull() == false) {
            scope.launch {
                listState.animateScrollToItem(next)
                repeat(8) {
                    val again = runCatching { target.requestFocus() }
                    if (again.isSuccess && again.getOrNull() != false) return@launch
                    delay(16)
                }
            }
        }
        true
    }
}

