package com.example.movie.tvui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.example.movie.R
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.CastMember
import com.example.movie.domain.model.CatalogQuery
import com.example.movie.domain.model.ContentKind
import com.example.movie.domain.model.Movie
import com.example.movie.presentation.palette.PosterWash
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class PersonSort(@StringRes val label: Int) {
    Popular(R.string.tv_person_sort_popular),
    Rating(R.string.tv_person_sort_rating),
    Year(R.string.tv_person_sort_year),
}

internal enum class PersonShelf(@StringRes val title: Int) {
    Films(R.string.catalog_movies),
    Series(R.string.catalog_series),
}

/** Сортировка, ряд и место в ряду. Страница пересоздаётся при возврате из деталки фильма. */
internal class PersonSpot {
    var sort = PersonSort.Popular
    /** null — фокус на кнопке сортировки. */
    var shelf: PersonShelf? = PersonShelf.Films
    val index = HashMap<PersonShelf, Int>()
    var movies: List<Movie> = emptyList()
    var pages = 0
    var complete = false
}

private class PersonRail(val shelf: PersonShelf, val movies: List<Movie>)

private const val PersonPages = 20
private val PersonPhotoSize = 108.dp
private val PersonPosterH = 168.dp
private val PersonTitleH = 28.dp
private val PersonLazyH = PersonPosterH + 8.dp + 6.dp + 16.dp + 1.dp + 14.dp
private val PersonRowGap = 22.dp
private val PersonRowHeight = PersonTitleH + 10.dp + PersonLazyH + PersonRowGap
private val PersonWash = PosterWash(
    topLeft = Color(0xFF101014),
    topRight = Color(0xFF101014),
    bottomRight = Color(0xFF101014),
    bottomLeft = Color(0xFF101014),
)
private val BirthdayIn = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val BirthdayOut = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))

private fun Movie.isSeriesWork(): Boolean =
    kind == ContentKind.Series || type.contains("serial", ignoreCase = true)

private fun Movie.score(): Float = ratingKp?.takeIf { it > 0f } ?: ratingImdb ?: 0f

private fun KeyEvent.isOk(): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TvPersonPage(
    person: CastMember,
    menuFocused: Boolean,
    onReachMenu: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onClose: () -> Unit,
    backGuard: LongArray,
    spot: PersonSpot,
    backdrop: TvBackdrop,
    asDirector: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var movies by remember(person.id, asDirector) { mutableStateOf(spot.movies) }
    var loading by remember(person.id, asDirector) { mutableStateOf(!spot.complete) }
    var sort by remember(person.id, asDirector) { mutableStateOf(spot.sort) }
    var sorting by remember(person.id, asDirector) { mutableStateOf(false) }
    var active by remember(person.id, asDirector) { mutableStateOf(spot.shelf) }

    LaunchedEffect(person.id, asDirector) {
        if (spot.complete) return@LaunchedEffect
        val query = if (asDirector) {
            CatalogQuery(sort = "", director = person.name)
        } else {
            CatalogQuery(sort = "", cast = person.id)
        }
        val seen = LinkedHashMap<String, Movie>()
        spot.movies.forEach { seen[it.id] = it }
        while (spot.pages < PersonPages) {
            val batch = container.getShelfMovies.paged(query, page = spot.pages + 1).getOrNull() ?: break
            spot.pages++
            batch.movies.forEach { seen.putIfAbsent(it.id, it) }
            movies = seen.values.toList()
            spot.movies = movies
            if (!batch.hasMore || batch.movies.isEmpty()) {
                spot.complete = true
                break
            }
        }
        loading = false
    }

    val rails = remember(movies, sort) {
        val ordered = when (sort) {
            PersonSort.Popular -> movies
            PersonSort.Rating -> movies.sortedByDescending { it.score() }
            PersonSort.Year -> movies.sortedWith(
                compareByDescending<Movie> { it.year ?: 0 }.thenByDescending { it.score() },
            )
        }
        listOf(
            PersonRail(PersonShelf.Films, ordered.filterNot { it.isSeriesWork() }),
            PersonRail(PersonShelf.Series, ordered.filter { it.isSeriesWork() }),
        ).filter { it.movies.isNotEmpty() }
    }
    var railIndex by remember(person.id) {
        mutableIntStateOf(if (spot.shelf == PersonShelf.Series) 1 else 0)
    }
    val shift = remember(person.id) { Animatable(railIndex.toFloat()) }
    val slideIndex = if (rails.isEmpty()) 0 else railIndex.coerceIn(0, rails.lastIndex)
    LaunchedEffect(slideIndex, rails.isNotEmpty()) {
        if (rails.isEmpty()) return@LaunchedEffect
        val distance = kotlin.math.abs(shift.value - slideIndex.toFloat())
        if (distance < 0.01f) return@LaunchedEffect
        if (distance > 1.01f) {
            shift.snapTo(slideIndex.toFloat())
            return@LaunchedEffect
        }
        val ms = (distance * 260f).toInt().coerceIn(220, 300)
        shift.animateTo(slideIndex.toFloat(), tween(ms, easing = EaseInOut))
    }

    val settings by LocalUserSettings.current.settings.collectAsStateWithLifecycle()
    val fromFrame = settings.plexBackdrop
    val motion = remember(person.id) { TvWashMotion(backdrop.shown ?: PersonWash) }
    val washes = remember(person.id) { HashMap<String, PosterWash>() }
    var washOf by remember(person.id) { mutableStateOf<Movie?>(null) }
    var settled by remember(person.id) { mutableStateOf<Movie?>(null) }
    var settledShelf by remember(person.id) { mutableStateOf(active) }
    val liveRail = rails.firstOrNull { it.shelf == active } ?: rails.getOrNull(slideIndex)
    val livePick = liveRail?.let { rail ->
        if (rail.movies.isEmpty()) 0
        else (spot.index[rail.shelf] ?: 0).coerceIn(0, rail.movies.lastIndex)
    } ?: 0
    LaunchedEffect(washOf?.id, active) {
        val item = washOf ?: return@LaunchedEffect
        val shelf = active ?: settledShelf
        if (settled?.id == null) {
            settled = item
            settledShelf = shelf
            return@LaunchedEffect
        }
        if (settled?.id == item.id && settledShelf == shelf) return@LaunchedEffect
        delay(110)
        settled = item
        settledShelf = shelf
    }
    LaunchedEffect(washOf?.id, livePick, active, fromFrame) {
        val rail = liveRail ?: return@LaunchedEffect
        listOf(livePick - 1, livePick + 1, livePick + 2).mapNotNull { rail.movies.getOrNull(it) }
            .distinctBy { it.id }
            .forEach { item ->
                launch {
                    val url = item.washSource(fromFrame) ?: return@launch
                    val key = "${item.id}|$fromFrame|$url"
                    if (washes.containsKey(key)) return@launch
                    val wash = item.extractTvWash(context, fromFrame) ?: return@launch
                    if (washes.containsKey(key)) return@launch
                    washes[key] = wash
                }
            }
    }
    LaunchedEffect(washOf?.id, washOf?.backdropUrl, washOf?.posterUrl, fromFrame) {
        val item = washOf ?: return@LaunchedEffect
        val url = item.washSource(fromFrame) ?: return@LaunchedEffect
        val key = "${item.id}|$fromFrame|$url"
        val next = washes[key] ?: item.extractTvWash(context, fromFrame)?.also { washes[key] = it }
            ?: return@LaunchedEffect
        if (washOf?.id != item.id) return@LaunchedEffect
        backdrop.washFor = key
        backdrop.settled = next
        if (!motion.holds(next)) motion.glide(next, 760, EaseInOut)
    }
    fun leave() {
        backdrop.shown = motion.snapshot()
    }

    val sortFocus = remember(person.id) { FocusRequester() }
    val parked = remember(person.id) { booleanArrayOf(false) }
    val lists = remember(person.id, sort) {
        PersonShelf.entries.associateWith { shelf -> LazyListState(spot.index[shelf] ?: 0) }
    }
    val requesters = remember(person.id) {
        PersonShelf.entries.associateWith { HashMap<String, FocusRequester>() }
    }
    val allow = !menuFocused && !sorting

    fun requesterOf(shelf: PersonShelf, movie: Movie): FocusRequester =
        requesters.getValue(shelf).getOrPut(movie.id) { FocusRequester() }

    fun focusAt(shelf: PersonShelf, raw: Int) {
        val rail = rails.firstOrNull { it.shelf == shelf } ?: return
        val index = raw.coerceIn(0, rail.movies.lastIndex)
        val target = requesterOf(shelf, rail.movies[index])
        if (runCatching { target.requestFocus() }.getOrNull() == true) return
        scope.launch {
            lists.getValue(shelf).scrollToItem(index)
            repeat(10) {
                if (runCatching { target.requestFocus() }.getOrNull() == true) return@launch
                delay(24)
            }
        }
    }

    fun openShelf(rail: PersonRail) {
        val index = (spot.index[rail.shelf] ?: 0).coerceIn(0, rail.movies.lastIndex)
        val at = rails.indexOfFirst { it.shelf == rail.shelf }
        if (at >= 0) railIndex = at
        active = rail.shelf
        spot.shelf = rail.shelf
        washOf = rail.movies[index]
        focusAt(rail.shelf, index)
    }

    fun focusSort(parking: Boolean) {
        parked[0] = parking
        if (runCatching { sortFocus.requestFocus() }.getOrNull() == true) return
        scope.launch {
            repeat(10) {
                parked[0] = parking
                if (runCatching { sortFocus.requestFocus() }.getOrNull() == true) return@launch
                delay(40)
            }
        }
    }

    LaunchedEffect(person.id, rails.isEmpty(), menuFocused, sorting, sort) {
        if (menuFocused || sorting) return@LaunchedEffect
        val wanted = spot.shelf
        val rail = rails.firstOrNull { it.shelf == wanted } ?: rails.firstOrNull()
        if (wanted == null || rail == null) {
            focusSort(parking = rail == null && wanted != null)
            return@LaunchedEffect
        }
        delay(16)
        focusAt(rail.shelf, spot.index[rail.shelf] ?: 0)
    }

    BackHandler(enabled = !menuFocused) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - backGuard[0] < 400L) return@BackHandler
        backGuard[0] = now
        if (sorting) {
            sorting = false
        } else {
            leave()
            view.post { onClose() }
        }
    }

    val density = LocalDensity.current
    val posterW = PersonPosterH * 0.68f
    val posterPx = with(density) { posterW.roundToPx() } to with(density) { PersonPosterH.roundToPx() }

    val queued = washOf ?: liveRail?.movies?.getOrNull(livePick)
    LaunchedEffect(queued?.id) {
        val item = queued ?: return@LaunchedEffect
        if (washOf?.id != item.id) washOf = item
    }
    var frameFailed by remember(settled?.id) { mutableStateOf(false) }
    val heroBackdrop = settled?.backdropUrl?.takeIf { it.isNotBlank() }
    val heroPoster = settled?.posterUrl?.takeIf { it.isNotBlank() }
    val frameUrl = if (frameFailed) heroPoster else heroBackdrop ?: heroPoster
    val rowPx = with(density) { PersonRowHeight.toPx() }
    val lastStep = remember(person.id) { longArrayOf(0L) }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        PersonWashLayer(motion, backdrop)
        if (frameUrl != null) {
            TvSoftFrame(
                url = frameUrl,
                requestKey = settings.tvOriginalFrames,
                hold = settledShelf,
                carry = heroBackdrop != null && !frameFailed && frameUrl == heroBackdrop,
                cover = false,
                requestOf = { tvFrameRequest(context, it, settings.tvOriginalFrames) },
                onError = { if (heroBackdrop != null && it == heroBackdrop) frameFailed = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(0.62f)
                    .fillMaxHeight(0.72f)
                    .cornerFade(),
            )
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides StillPoster) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = 40.dp),
            ) {
                PersonHeader(person, Modifier.padding(start = TvRailInset, end = 48.dp))
                Spacer(Modifier.height(18.dp))
                PersonSortButton(
                    sort = sort,
                    focus = sortFocus,
                    allow = allow,
                    onFocus = {
                        if (!parked[0]) spot.shelf = null
                        parked[0] = false
                        active = null
                    },
                    onOpen = { sorting = true },
                    onDown = {
                        val rail = rails.getOrNull(slideIndex) ?: return@PersonSortButton
                        openShelf(rail)
                    },
                    onLeft = onReachMenu,
                    modifier = Modifier.padding(start = TvRailInset),
                )
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when {
                        rails.isEmpty() && loading -> {
                            val wanted = PersonRowHeight + PersonTitleH
                            val stageHeight = if (maxHeight < wanted) maxHeight else wanted
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(stageHeight)
                                    .clipToBounds(),
                            ) {
                                PersonRowSkeleton(posterW)
                            }
                        }
                        rails.isEmpty() -> Text(
                            text = stringResource(R.string.tv_person_empty),
                            color = CinemaMuted,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = TvRailInset, top = 22.dp),
                        )
                        else -> {
                            val wanted = PersonRowHeight + PersonTitleH
                            val stageHeight = if (maxHeight < wanted) maxHeight else wanted
                            val window = (slideIndex - 1)..(slideIndex + 1)
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(stageHeight)
                                    .clipToBounds()
                                    .onPreviewKeyEvent { event ->
                                        if (!allow) return@onPreviewKeyEvent false
                                        val vertical = event.key == Key.DirectionDown || event.key == Key.DirectionUp
                                        if (!vertical) return@onPreviewKeyEvent false
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        val native = event.nativeKeyEvent
                                        if (native.repeatCount > 0) {
                                            val now = android.os.SystemClock.uptimeMillis()
                                            if (now - lastStep[0] < 90L) return@onPreviewKeyEvent true
                                        }
                                        val from = slideIndex
                                        when (event.key) {
                                            Key.DirectionDown -> rails.getOrNull(from + 1)?.let { next ->
                                                lastStep[0] = android.os.SystemClock.uptimeMillis()
                                                openShelf(next)
                                            }
                                            Key.DirectionUp -> {
                                                lastStep[0] = android.os.SystemClock.uptimeMillis()
                                                val prev = rails.getOrNull(from - 1)
                                                if (prev == null) focusSort(parking = false) else openShelf(prev)
                                            }
                                        }
                                        true
                                    },
                            ) {
                                rails.forEachIndexed { index, rail ->
                                    if (index !in window) return@forEachIndexed
                                    key(rail.shelf) {
                                        PersonRow(
                                            rail = rail,
                                            state = lists.getValue(rail.shelf),
                                            posterPx = posterPx,
                                            allow = allow,
                                            requesterOf = { requesterOf(rail.shelf, it) },
                                            onFocus = { itemIndex, movie ->
                                                spot.shelf = rail.shelf
                                                spot.index[rail.shelf] = itemIndex
                                                active = rail.shelf
                                                railIndex = index
                                                washOf = movie
                                                scope.launch {
                                                    lists.getValue(rail.shelf).animateScrollToItem(itemIndex)
                                                }
                                            },
                                            onStep = { itemIndex ->
                                                if (itemIndex < 0) onReachMenu() else focusAt(rail.shelf, itemIndex)
                                            },
                                            onOpen = { movie ->
                                                leave()
                                                onOpenMovie(movie)
                                            },
                                            modifier = Modifier
                                                .zIndex(if (index == slideIndex) 1f else 0f)
                                                .offset {
                                                    IntOffset(0, ((index - shift.value) * rowPx).roundToInt())
                                                },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (sorting) {
            TvPersonSortPlate(
                current = sort,
                onPick = { picked ->
                    if (picked != sort) {
                        sort = picked
                        spot.sort = picked
                        spot.index.clear()
                        railIndex = 0
                    }
                    spot.shelf = null
                    sorting = false
                },
                onClose = { sorting = false },
            )
        }
    }
}

@Composable
private fun PersonWashLayer(motion: TvWashMotion, backdrop: TvBackdrop) {
    val wash = motion.current()
    SideEffect { backdrop.wash = wash }
    TvWashFill(wash)
}

@Composable
private fun PersonHeader(person: CastMember, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val meta = remember(person.birthday, person.birthPlace) {
        val born = runCatching { LocalDate.parse(person.birthday, BirthdayIn) }.getOrNull()
        buildList {
            if (born != null) {
                add(born.format(BirthdayOut))
                val age = Period.between(born, LocalDate.now()).years
                if (age in 1..120) add(context.resources.getQuantityString(R.plurals.tv_person_age, age, age))
            } else if (person.birthday.isNotBlank()) {
                add(person.birthday)
            }
            if (person.birthPlace.isNotBlank()) add(person.birthPlace)
        }.joinToString(" · ")
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        var failed by remember(person.photoUrl) { mutableStateOf(person.photoUrl.isNullOrBlank()) }
        Box(
            Modifier
                .size(PersonPhotoSize)
                .clip(CircleShape)
                .background(Color(0xFF2A2A2E)),
            contentAlignment = Alignment.Center,
        ) {
            if (!failed) {
                AsyncImage(
                    model = person.photoUrl,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = person.name.take(1).uppercase(),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.width(400.dp)) {
            Text(
                text = person.name,
                color = Color.White,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = meta,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PersonSortButton(
    sort: PersonSort,
    focus: FocusRequester,
    allow: Boolean,
    onFocus: () -> Unit,
    onOpen: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(percent = 50)
    Text(
        text = stringResource(R.string.tv_person_sort) + ": " + stringResource(sort.label),
        color = if (focused) Color.Black else Color.White,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { event ->
                val handled = event.isOk() ||
                    event.key == Key.DirectionDown ||
                    event.key == Key.DirectionLeft ||
                    event.key == Key.DirectionUp ||
                    event.key == Key.DirectionRight
                if (!handled) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                val native = event.nativeKeyEvent
                if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                when {
                    event.isOk() -> onOpen()
                    event.key == Key.DirectionDown -> onDown()
                    event.key == Key.DirectionLeft -> onLeft()
                }
                true
            }
            .focusProperties { canFocus = allow }
            .focusable()
            .clip(shape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun PersonRow(
    rail: PersonRail,
    state: LazyListState,
    posterPx: Pair<Int, Int>,
    allow: Boolean,
    requesterOf: (Movie) -> FocusRequester,
    onFocus: (Int, Movie) -> Unit,
    onStep: (Int) -> Unit,
    onOpen: (Movie) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val posterW = PersonPosterH * 0.68f
    Column(modifier.fillMaxWidth()) {
    Row(
        Modifier
            .padding(start = TvRailInset)
            .height(PersonTitleH),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(rail.shelf.title),
            color = Color.White,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = rail.movies.size.toString(),
            color = CinemaMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 1,
        )
    }
    Spacer(Modifier.height(10.dp))
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(start = TvRailInset, end = 48.dp, top = 8.dp),
        userScrollEnabled = false,
        modifier = Modifier
            .fillMaxWidth()
            .height(PersonLazyH),
    ) {
        itemsIndexed(rail.movies, key = { _, item -> item.id }) { index, item ->
            var focused by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(160), label = "person-poster")
            val cover = item.posterUrl?.takeIf { it.isNotBlank() }
            val request = remember(cover, posterPx) {
                cover?.let {
                    ImageRequest.Builder(context)
                        .data(it)
                        .size(posterPx.first, posterPx.second)
                        .scale(Scale.FILL)
                        .build()
                }
            }
            Column(
                modifier = Modifier
                    .width(posterW)
                    .focusRequester(requesterOf(item))
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onFocus(index, item)
                    }
                    .onPreviewKeyEvent { event ->
                        val handled = event.isOk() ||
                            event.key == Key.DirectionLeft ||
                            event.key == Key.DirectionRight
                        if (!handled) return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val native = event.nativeKeyEvent
                        if (event.isOk() && (native.repeatCount > 0 || native.isLongPress)) {
                            return@onPreviewKeyEvent true
                        }
                        when (event.key) {
                            Key.DirectionLeft -> onStep(index - 1)
                            Key.DirectionRight -> if (index < rail.movies.lastIndex) onStep(index + 1)
                            else -> onOpen(item)
                        }
                        true
                    }
                    .focusProperties {
                        canFocus = allow
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    }
                    .focusable(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(PersonPosterH)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .border(2.dp, if (focused) Color.White else Color.Transparent, PosterShape)
                        .clip(PosterShape)
                        .background(Color(0xFF2A2A2E)),
                ) {
                    if (request != null) {
                        AsyncImage(
                            model = request,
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
                item.year?.takeIf { it > 0 }?.let { year ->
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
    Spacer(Modifier.height(PersonRowGap))
    }
}

@Composable
private fun PersonRowSkeleton(posterW: androidx.compose.ui.unit.Dp) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .padding(start = TvRailInset)
                .height(PersonTitleH),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .width(120.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.10f)),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .padding(start = TvRailInset, top = 8.dp)
                .height(PersonPosterH),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            repeat(8) {
                Box(
                    Modifier
                        .width(posterW)
                        .height(PersonPosterH)
                        .clip(PosterShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                )
            }
        }
        Spacer(Modifier.height(PersonRowGap))
    }
}

@Composable
private fun TvPersonSortPlate(
    current: PersonSort,
    onPick: (PersonSort) -> Unit,
    onClose: () -> Unit,
) {
    TvPlateOpen()
    val options = PersonSort.entries
    val requesters = remember { options.associateWith { FocusRequester() } }
    LaunchedEffect(Unit) {
        val first = requesters.getValue(current)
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
                .width(320.dp)
                .border(1.dp, Color.White.copy(alpha = 0.16f), PosterShape)
                .clip(PosterShape)
                .background(Color(0xFF0C0C0C))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.tv_person_sort),
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            options.forEachIndexed { index, option ->
                var focused by remember { mutableStateOf(false) }
                val chosen = option == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(requesters.getValue(option))
                        .onFocusChanged { focused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            val back = event.key == Key.DirectionLeft ||
                                event.key == Key.Back ||
                                event.key == Key.Escape
                            if (!back && !event.isOk()) return@onPreviewKeyEvent false
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                            val native = event.nativeKeyEvent
                            if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                            if (back) onClose() else onPick(option)
                            true
                        }
                        .focusProperties {
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                            up = options.getOrNull(index - 1)?.let(requesters::getValue) ?: FocusRequester.Cancel
                            down = options.getOrNull(index + 1)?.let(requesters::getValue) ?: FocusRequester.Cancel
                        }
                        .focusable()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (focused) Color.White else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(option.label),
                        color = if (focused) Color.Black else Color.White,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    if (chosen) {
                        Text(
                            text = "✓",
                            color = if (focused) Color.Black else Color.White,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
