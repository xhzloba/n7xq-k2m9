package com.example.movie.tvui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.example.movie.domain.model.CastMember
import com.example.movie.domain.model.Movie
import androidx.compose.runtime.key
import com.example.movie.domain.model.toMovie
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.movie.MovieApplication
import com.example.movie.di.LocalAppContainer
import com.example.movie.presentation.common.BookmarkFilled
import com.example.movie.presentation.palette.PosterWash
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.presentation.tv.LocalPlayerTurn
import com.example.movie.presentation.tv.LocalTelevision
import com.example.movie.presentation.tv.TelevisionProvider
import com.example.movie.ui.theme.MovieTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

internal class TvPosterTarget {
    var requester: FocusRequester? = null
    var poster: FocusRequester? = null
}

class TvActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 31) {
            splashScreen.setOnExitAnimationListener { view -> view.remove() }
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.hide(WindowInsetsCompat.Type.systemBars())
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContent {
            val container = (application as MovieApplication).container
            val overlays = remember { TvOverlays() }
            CompositionLocalProvider(
                LocalAppContainer provides container,
                LocalUserSettings provides container.userSettings,
            ) {
                TelevisionProvider {
                    CompositionLocalProvider(
                        LocalTelevision provides true,
                        LocalPlayerTurn provides false,
                        LocalTvOverlays provides overlays,
                    ) {
                    MovieTheme {
                        val model: TvHomeViewModel = viewModel(factory = TvHomeViewModel.factory(container))
                        val rails by model.rails.collectAsStateWithLifecycle()
                        val homeReady = rails.any { it.id == "popular" && it.ready }
                        var splash by rememberSaveable { mutableStateOf(true) }
                        Box(Modifier.fillMaxSize()) {
                            TvShell(model, covered = splash)
                            if (splash) {
                                TvSplashGate {
                                    TvSplash(ready = homeReady, onFinished = { splash = false })
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvShell(model: TvHomeViewModel, covered: Boolean = false) {
    val container = LocalAppContainer.current
    val catalogModel: TvCatalogViewModel = viewModel(factory = TvCatalogViewModel.factory(container))
    val rails by model.rails.collectAsStateWithLifecycle()
    val resume by container.resume.items.collectAsStateWithLifecycle()
    val homeRails = remember(rails, resume) {
        if (resume.isEmpty()) {
            rails
        } else {
            listOf(
                TvRail(
                    id = TvContinueRail,
                    titleRes = com.example.movie.R.string.section_continue,
                    movies = resume.map { it.asTvMovie() },
                    ready = true,
                    progress = resume.associate { it.id to it.fraction },
                ),
            ) + rails
        }
    }
    val catalogRails by catalogModel.rails.collectAsStateWithLifecycle()
    val saved by container.favorites.items.collectAsStateWithLifecycle()
    val savedRails = remember(saved) {
        listOf(
            TvRail(
                id = "saved",
                titleRes = com.example.movie.R.string.nav_saved,
                movies = saved.map { it.toMovie() },
                ready = true,
            ),
        )
    }
    val watched by container.watched.items.collectAsStateWithLifecycle()
    val watchedRails = remember(watched) {
        listOf(
            TvRail(
                id = "watched",
                titleRes = com.example.movie.R.string.section_watched,
                movies = watched.map { it.toMovie() },
                ready = true,
            ),
        )
    }
    var place by rememberSaveable { mutableStateOf(TvPlace.Home) }
    var under by rememberSaveable { mutableStateOf(TvPlace.Home) }
    var menuFocused by remember { mutableStateOf(false) }
    var browsing by remember { mutableStateOf(false) }
    val menuFocus = remember { List(TvSlotCount) { FocusRequester() } }
    val posterTarget = remember { TvPosterTarget() }
    var homeRail by remember {
        mutableStateOf(if (resume.isNotEmpty()) TvContinueRail else "popular")
    }
    val homePicks = remember { mutableStateMapOf<String, Int>() }
    var homeReset by remember { mutableIntStateOf(0) }
    val catalogRail = remember { mutableStateMapOf<String, String>() }
    val catalogPicks = remember { mutableStateMapOf<String, Int>() }
    val savedPicks = remember { mutableStateMapOf<String, Int>() }
    val watchedPicks = remember { mutableStateMapOf<String, Int>() }
    var catalogReset by remember { mutableIntStateOf(0) }
    var returning by remember { mutableIntStateOf(0) }
    var reach by remember { mutableIntStateOf(0) }
    var shelf by remember { mutableStateOf<TvRail?>(null) }
    var shelfIndex by remember { mutableIntStateOf(0) }
    var detailStack by remember { mutableStateOf(listOf<TvStackEntry>()) }
    val detailSpots = remember { HashMap<String, DetailSpot>() }
    val personSpots = remember { HashMap<String, PersonSpot>() }
    val stackTop = detailStack.lastOrNull()
    val detailMovie = (stackTop as? TvStackEntry.Film)?.movie
    val stacked = stackTop != null
    var watching by remember { mutableStateOf(false) }
    val backdrop = remember { TvBackdrop() }
    SideEffect {
        if (place != TvPlace.Settings) under = place
    }
    val shown = if (place == TvPlace.Settings) under else place
    val kind = shown.kind
    val context = LocalContext.current
    val exitHint = stringResource(com.example.movie.R.string.exit_press_again)
    val backGuard = remember { longArrayOf(0L) }
    val exitArmed = remember { longArrayOf(0L) }
    val showDetail: (Movie) -> Unit = { movie ->
        detailSpots.remove(movie.id)
        personSpots.clear()
        detailStack = listOf(TvStackEntry.Film(movie))
    }
    val pushDetail: (Movie) -> Unit = { movie ->
        val top = (detailStack.lastOrNull() as? TvStackEntry.Film)?.movie
        if (top?.id != movie.id) detailStack = detailStack + TvStackEntry.Film(movie)
    }
    val openCrew: (CastMember, Boolean) -> Unit = { person, director ->
        val top = detailStack.lastOrNull() as? TvStackEntry.Person
        if (top?.person?.id != person.id || top.director != director) {
            detailStack = detailStack + TvStackEntry.Person(person, director)
        }
    }
    val openPerson: (CastMember) -> Unit = { openCrew(it, false) }
    val openDirector: (CastMember) -> Unit = { openCrew(it, true) }
    val closeDetail = {
        backGuard[0] = SystemClock.elapsedRealtime()
        if (detailStack.size > 1) {
            detailStack = detailStack.dropLast(1)
        } else {
            detailStack = emptyList()
            returning++
        }
        Unit
    }
    val closeShelf = {
        backGuard[0] = SystemClock.elapsedRealtime()
        shelf = null
        detailStack = emptyList()
        returning++
        Unit
    }
    BackHandler {
        if (watching) return@BackHandler
        val now = SystemClock.elapsedRealtime()
        if (now - backGuard[0] < 400L) return@BackHandler
        backGuard[0] = now
        when {
            menuFocused -> Unit
            place == TvPlace.Settings -> {
                place = under
                reach++
            }
            stacked -> closeDetail()
            shelf != null -> closeShelf()
            now - exitArmed[0] < 2_000L -> {
                var host: android.content.Context = context
                while (host is android.content.ContextWrapper && host !is Activity) {
                    host = host.baseContext
                }
                (host as? Activity)?.finish()
            }
            else -> {
                exitArmed[0] = now
                Toast.makeText(context, exitHint, Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(kind) {
        if (kind != null) catalogModel.show(kind)
    }
    LaunchedEffect(place) {
        if (place != TvPlace.Home && place != TvPlace.Favorites && place != TvPlace.Watched && place.kind == null) {
            browsing = false
        }
    }
    LaunchedEffect(returning, place, rails, catalogRails, shelf) {
        if (returning == 0 || shelf != null) return@LaunchedEffect
        val ready = when {
            place == TvPlace.Home -> rails.isEmpty() || rails.any { it.ready || it.movies.isNotEmpty() }
            place == TvPlace.Favorites || place == TvPlace.Watched -> true
            kind != null -> catalogRails.any { it.id.startsWith("$kind:") && (it.ready || it.movies.isNotEmpty()) }
            else -> true
        }
        if (!ready) return@LaunchedEffect
        val token = returning
        repeat(12) {
            if (token != returning) return@LaunchedEffect
            val target = posterTarget.poster ?: posterTarget.requester
            val moved = runCatching { target?.requestFocus() }
            if (target != null && moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(40)
        }
    }
    val anchor = menuFocus[place.slot]
    val buried = if (shelf != null || stacked) Hidden else Modifier
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Black),
    ) {
        TvHomeScreen(
            rails = homeRails,
            activeId = homeRail,
            onActiveId = { homeRail = it },
            picks = homePicks,
            reset = homeReset,
            visible = shown == TvPlace.Home,
            posterTarget = posterTarget,
            menuFocus = anchor,
            menuFocused = menuFocused,
            onBrowsing = { browsing = it },
            onReachMenu = { reach++ },
            onRetry = model::reload,
            onSeeAll = {
                shelfIndex = 0
                shelf = it
            },
            onOpenMovie = showDetail,
            hold = covered || shelf != null || stacked || place == TvPlace.Settings,
            backdrop = backdrop,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (shown == TvPlace.Home) 1f else 0f)
                .then(buried),
        )
        TvHomeScreen(
            rails = catalogRails,
            activeId = catalogRail[kind].orEmpty(),
            onActiveId = { catalogRail[kind.orEmpty()] = it },
            picks = catalogPicks,
            reset = catalogReset,
            visible = kind != null,
            posterTarget = posterTarget,
            menuFocus = anchor,
            menuFocused = menuFocused,
            onBrowsing = { browsing = it },
            onReachMenu = { reach++ },
            onRetry = catalogModel::reload,
            onSeeAll = {
                shelfIndex = 0
                shelf = it
            },
            onOpenMovie = showDetail,
            hold = covered || shelf != null || stacked || place == TvPlace.Settings,
            backdrop = backdrop,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (kind != null) 1f else 0f)
                .then(buried),
        )
        val savedEmpty = saved.isEmpty()
        val watchedEmpty = watched.isEmpty()
        LaunchedEffect(place, savedEmpty, watchedEmpty, stacked, shelf) {
            val emptyLibrary = (place == TvPlace.Favorites && savedEmpty) ||
                (place == TvPlace.Watched && watchedEmpty)
            if (emptyLibrary && !stacked && shelf == null) browsing = false
        }
        TvHomeScreen(
            rails = savedRails,
            activeId = "saved",
            onActiveId = {},
            picks = savedPicks,
            reset = 0,
            visible = shown == TvPlace.Favorites && !savedEmpty,
            posterTarget = posterTarget,
            menuFocus = anchor,
            menuFocused = menuFocused,
            onBrowsing = { browsing = it },
            onReachMenu = { reach++ },
            onRetry = {},
            onSeeAll = {
                shelfIndex = 0
                shelf = it
            },
            onOpenMovie = showDetail,
            hold = covered || shelf != null || stacked || place == TvPlace.Settings,
            backdrop = backdrop,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (shown == TvPlace.Favorites) 1f else 0f)
                .then(buried),
        )
        TvHomeScreen(
            rails = watchedRails,
            activeId = "watched",
            onActiveId = {},
            picks = watchedPicks,
            reset = 0,
            visible = shown == TvPlace.Watched && !watchedEmpty,
            posterTarget = posterTarget,
            menuFocus = anchor,
            menuFocused = menuFocused,
            onBrowsing = { browsing = it },
            onReachMenu = { reach++ },
            onRetry = {},
            onSeeAll = {
                shelfIndex = 0
                shelf = it
            },
            onOpenMovie = showDetail,
            hold = covered || shelf != null || stacked || place == TvPlace.Settings,
            backdrop = backdrop,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (shown == TvPlace.Watched) 1f else 0f)
                .then(buried),
        )
        if (shown == TvPlace.Favorites && savedEmpty && !stacked && shelf == null) {
            TvSavedEmpty(
                title = stringResource(com.example.movie.R.string.nav_saved),
                hint = stringResource(com.example.movie.R.string.library_watch_empty),
                icon = BookmarkFilled,
                onReachMenu = { reach++ },
                posterTarget = posterTarget,
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f),
            )
        }
        if (shown == TvPlace.Watched && watchedEmpty && !stacked && shelf == null) {
            TvSavedEmpty(
                title = stringResource(com.example.movie.R.string.section_watched),
                hint = stringResource(com.example.movie.R.string.library_watched_empty),
                icon = TvTelegramChecks,
                onReachMenu = { reach++ },
                posterTarget = posterTarget,
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f),
            )
        }
        when (shown) {
            TvPlace.Search -> TvSearchScreen(
                menuFocus = anchor,
                posterTarget = posterTarget,
                menuFocused = menuFocused,
                hold = covered || stacked || place == TvPlace.Settings,
                onReachMenu = { reach++ },
                onOpenMovie = showDetail,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f)
                    .then(buried),
            )
            TvPlace.Kinopoisk -> TvPlainPage(
                title = stringResource(shown.label),
                onReachMenu = { reach++ },
                posterTarget = posterTarget,
                live = place != TvPlace.Settings,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f),
            )
            else -> Unit
        }
        if (place == TvPlace.Settings && !menuFocused && !covered) {
            TvSettingsScreen(
                menuFocused = menuFocused,
                posterTarget = posterTarget,
                onReachMenu = { reach++ },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(3f),
            )
        }
        shelf?.let { rail ->
            TvAllPage(
                rail = rail,
                menuFocused = menuFocused,
                returning = returning,
                targetOf = { shelfIndex },
                onPosterTarget = { shelfIndex = it },
                onOpen = showDetail,
                onReachMenu = { reach++ },
                onClose = closeShelf,
                backGuard = backGuard,
                hold = covered || stacked,
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(3f)
                    .then(if (stacked) Hidden else Modifier),
            )
        }
        TvSideMenu(
            current = place,
            compact = browsing && !menuFocused,
            reach = reach,
            focus = menuFocus,
            onOpen = { next ->
                shelf = null
                detailStack = emptyList()
                if (next != place) {
                    if (next.kind != null && next.kind != kind) catalogReset++
                    place = next
                }
                returning++
            },
            onDismiss = { returning++ },
            onMenuFocus = { menuFocused = it },
            backdrop = backdrop,
            savedFilled = saved.isNotEmpty(),
            watchedFilled = watched.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .zIndex(4f),
        )
        if (!stacked) {
            SideEffect { backdrop.shown = null }
        }
        detailMovie?.let { movie ->
            TvDetailPage(
                movie = movie,
                visible = true,
                menuFocused = menuFocused,
                onReachMenu = { reach++ },
                seedWash = shelf == null && place != TvPlace.Search,
                posterFirst = place == TvPlace.Search || shelf != null,
                backdrop = backdrop,
                onWatching = { watching = it },
                onOpenPerson = openPerson,
                onOpenDirector = openDirector,
                onClose = closeDetail,
                onOpenMovie = pushDetail,
                spot = detailSpots.getOrPut(movie.id) { DetailSpot() },
                backGuard = backGuard,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (watching) 6f else 3.5f),
            )
        }
        (stackTop as? TvStackEntry.Person)?.let { entry ->
            val person = entry.person
            key(person.id, entry.director, detailStack.size) {
                TvPersonPage(
                    person = person,
                    menuFocused = menuFocused,
                    onReachMenu = { reach++ },
                    onOpenMovie = pushDetail,
                    onClose = closeDetail,
                    backGuard = backGuard,
                    spot = personSpots.getOrPut(if (entry.director) "director:${person.name}" else person.id) { PersonSpot() },
                    backdrop = backdrop,
                    asDirector = entry.director,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(3.5f),
                )
            }
        }
        if (!watching) {
            TvCornerClock(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(5f)
                    .padding(top = 22.dp, end = 28.dp),
            )
        }
    }
}

private val Hidden = Modifier.graphicsLayer { alpha = 0f }

/** Стек поверх экранов: деталки фильмов и страницы актёров вперемешку. */
internal sealed interface TvStackEntry {
    data class Film(val movie: Movie) : TvStackEntry
    data class Person(val person: CastMember, val director: Boolean = false) : TvStackEntry
}

/** Панели справа (смотреть, торренты, трейлеры, описание) закрывают угол с часами. */
internal class TvOverlays {
    var plates by mutableIntStateOf(0)
}

internal val LocalTvOverlays = staticCompositionLocalOf { TvOverlays() }

@Composable
internal fun TvPlateOpen() {
    val overlays = LocalTvOverlays.current
    DisposableEffect(overlays) {
        overlays.plates++
        onDispose { overlays.plates-- }
    }
}

private val TvClockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val TvClockShape = RoundedCornerShape(percent = 50)

@Composable
private fun TvCornerClock(modifier: Modifier = Modifier) {
    val overlays = LocalTvOverlays.current
    var text by remember { mutableStateOf(LocalTime.now().format(TvClockFormat)) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            text = LocalTime.now().format(TvClockFormat)
            delay((1_000L - now % 1_000L).coerceAtLeast(200L))
        }
    }
    Text(
        text = text,
        color = ComposeColor.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .graphicsLayer { alpha = if (overlays.plates > 0) 0f else 1f }
            .focusProperties { canFocus = false }
            .background(ComposeColor.Black.copy(alpha = 0.46f), TvClockShape)
            .padding(horizontal = 11.dp, vertical = 4.dp),
    )
}

@Composable
private fun TvSplashGate(content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(8) {
            if (runCatching { focus.requestFocus() }.getOrNull() != false) return@LaunchedEffect
            delay(32)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(20f)
            .focusRequester(focus)
            .onPreviewKeyEvent { true }
            .onKeyEvent { true }
            .focusProperties {
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
            }
            .focusable(),
    ) {
        content()
    }
}

@Composable
private fun TvPlainPage(
    title: String,
    onReachMenu: () -> Unit,
    posterTarget: TvPosterTarget,
    live: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    SideEffect {
        if (!live) return@SideEffect
        posterTarget.requester = focus
        posterTarget.poster = focus
    }
    Box(
        modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft) {
                    return@onPreviewKeyEvent false
                }
                val native = event.nativeKeyEvent
                if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                onReachMenu()
                true
            }
            .focusProperties {
                canFocus = live
                left = FocusRequester.Cancel
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = ComposeColor.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun TvSavedEmpty(
    title: String,
    hint: String,
    icon: ImageVector,
    onReachMenu: () -> Unit,
    posterTarget: TvPosterTarget,
    backdrop: TvBackdrop,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val idle = remember {
        PosterWash(
            topLeft = ComposeColor(0xFF101014),
            topRight = ComposeColor(0xFF101014),
            bottomRight = ComposeColor(0xFF101014),
            bottomLeft = ComposeColor(0xFF101014),
        )
    }
    SideEffect {
        posterTarget.requester = focus
        posterTarget.poster = focus
        backdrop.wash = idle
    }
    LaunchedEffect(Unit) {
        repeat(8) {
            val moved = runCatching { focus.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(40)
        }
    }
    Box(
        modifier
            .background(ComposeColor.Black)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft) {
                    return@onPreviewKeyEvent false
                }
                val native = event.nativeKeyEvent
                if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                onReachMenu()
                true
            }
            .focusProperties {
                left = FocusRequester.Cancel
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(22.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 120.dp)
                .clip(shape)
                .background(ComposeColor.White.copy(alpha = 0.06f)),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ComposeColor.White.copy(alpha = 0.14f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 22.dp)
                    .size(92.dp),
            )
            Column(Modifier.padding(horizontal = 22.dp, vertical = 22.dp)) {
                Text(
                    text = title,
                    color = ComposeColor.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                )
                Text(
                    text = hint,
                    modifier = Modifier.padding(top = 8.dp, end = 108.dp),
                    color = CinemaMuted,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                )
            }
        }
    }
}
