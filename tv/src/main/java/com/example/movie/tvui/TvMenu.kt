package com.example.movie.tvui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.example.movie.R
import com.example.movie.presentation.common.BookmarkOutline
import com.example.movie.presentation.shell.ShellIcons
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.delay

internal enum class TvPlace(
    @StringRes val label: Int,
    val kind: String? = null,
    val icon: ImageVector? = null,
    @DrawableRes val mark: Int = 0,
    val color: Color = Color.White,
) {
    Home(R.string.nav_home, icon = ShellIcons.home, color = Color(0xFF3B6EF5)),
    Movie(R.string.catalog_movies, "movie"),
    Serial(R.string.catalog_series, "serial"),
    Cartoon(R.string.catalog_cartoons, "multfilm"),
    CartoonSeries(R.string.catalog_cartoon_series, "multserial"),
    Anime(R.string.catalog_anime, "anime"),
    Favorites(R.string.nav_saved),
    Watched(R.string.section_watched),
    Kinopoisk(R.string.nav_kinopoisk, mark = R.drawable.ic_nav_kinopoisk, color = Color(0xFFFF6600)),
    Search(R.string.nav_search, icon = ShellIcons.search, color = Color.White),
    Settings(R.string.nav_settings, icon = ShellIcons.settings, color = Color(0xFFD4920A)),
}

private enum class TvSlot(
    @StringRes val label: Int,
    val icon: ImageVector? = null,
    @DrawableRes val mark: Int = 0,
    val color: Color = Color.White,
    val place: TvPlace? = null,
) {
    Search(R.string.nav_search, icon = ShellIcons.search, color = Color.White, place = TvPlace.Search),
    Home(R.string.nav_home, icon = ShellIcons.home, color = Color(0xFF3B6EF5), place = TvPlace.Home),
    Movies(R.string.catalog_movies, icon = ShellIcons.trailers, color = Color(0xFFE25B4A), place = TvPlace.Movie),
    Series(R.string.catalog_series, icon = ShellIcons.series, color = Color(0xFF7B8CFF), place = TvPlace.Serial),
    Catalog(R.string.nav_catalog, icon = ShellIcons.catalog, color = Color(0xFF14A36A)),
    Favorites(R.string.nav_saved, icon = ShellIcons.saved, color = Color(0xFFE0A24A), place = TvPlace.Favorites),
    Watched(R.string.section_watched, icon = TvTelegramChecks, color = TvTelegramCheck, place = TvPlace.Watched),
    Settings(R.string.nav_settings, icon = ShellIcons.settings, color = Color(0xFFD4920A), place = TvPlace.Settings),
}

internal const val TvSlotCount = 8

internal val TvPlace.slot: Int
    get() = when (this) {
        TvPlace.Search -> 0
        TvPlace.Home, TvPlace.Kinopoisk -> 1
        TvPlace.Movie -> 2
        TvPlace.Serial -> 3
        TvPlace.Cartoon, TvPlace.CartoonSeries, TvPlace.Anime -> 4
        TvPlace.Favorites -> 5
        TvPlace.Watched -> 6
        TvPlace.Settings -> 7
    }

private enum class TvBand(@StringRes val title: Int, val slots: List<TvSlot>) {
    Search(R.string.nav_search, listOf(TvSlot.Search)),
    Home(R.string.nav_home, listOf(TvSlot.Home)),
    Library(R.string.menu_section_library, listOf(TvSlot.Movies, TvSlot.Series, TvSlot.Catalog)),
    Saved(R.string.nav_saved, listOf(TvSlot.Favorites, TvSlot.Watched)),
    More(R.string.menu_section_more, listOf(TvSlot.Settings)),
}

private val Kinds = listOf(
    TvPlace.Movie,
    TvPlace.Serial,
    TvPlace.Cartoon,
    TvPlace.CartoonSeries,
    TvPlace.Anime,
)

private val IdleInk = Color(0xFFC7C7CC)

/** Синий галочки «прочитано» в Telegram. */
internal val TvTelegramCheck = Color(0xFF2AABEE)

/** Две галочки, как «прочитано» в Telegram. */
internal val TvTelegramChecks: ImageVector = ImageVector.Builder(
    name = "telegramChecks",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    addPath(
        pathData = PathParser().parsePathString(
            "M18,7l-1.41,-1.41l-6.34,6.34l1.41,1.41z" +
                "M22.24,5.59L11.66,16.17L7.48,12l-1.41,1.41L11.66,19l12,-12z" +
                "M0.41,13.41L6,19l1.41,-1.41L1.83,12z",
        ).toNodes(),
        fill = SolidColor(Color.Black),
    )
}.build()
private val PillShape = RoundedCornerShape(percent = 50)
private val MenuPlate = Color(0xFF0C0C0C)
private val PlateEdge = Color.White.copy(alpha = 0.16f)
private val CardWidth = 208.dp
internal val TvPillStart = 16.dp
private val PillPad = 5.dp
private val PillWell = 26.dp
internal val TvRailInset = TvPillStart + PillPad * 2 + PillWell + TvPillStart

@Composable
internal fun TvSideMenu(
    current: TvPlace,
    compact: Boolean,
    reach: Int,
    focus: List<FocusRequester>,
    onOpen: (TvPlace) -> Unit,
    onDismiss: () -> Unit,
    onMenuFocus: (Boolean) -> Unit,
    backdrop: TvBackdrop,
    savedFilled: Boolean,
    watchedFilled: Boolean,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var catalogRow by remember { mutableStateOf(false) }
    var flyoutRow by remember { mutableStateOf(false) }
    val flyout = catalogRow || flyoutRow
    val density = LocalDensity.current
    val awayPx = with(density) { -(CardWidth + 320.dp).toPx() }
    val plateX = remember { Animatable(-4000f) }
    var plateSeen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            plateSeen = true
            if (plateX.value < awayPx) plateX.snapTo(awayPx)
            plateX.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        } else if (plateSeen) {
            plateX.animateTo(awayPx, tween(260, easing = FastOutSlowInEasing))
            catalogRow = false
            flyoutRow = false
        } else {
            plateX.snapTo(awayPx)
        }
    }
    val plateLive by remember(awayPx) { derivedStateOf { open || plateX.value > awayPx + 1f } }
    val shown = animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(260),
        label = "tv-menu",
    )
    val washLive by remember(shown) { derivedStateOf { open || shown.value > 0.001f } }
    val travel by animateFloatAsState(
        targetValue = if (compact && !open) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "pill",
    )
    val kindFocus = remember { Kinds.map { FocusRequester() } }
    val view = LocalView.current
    val pickPlace: (TvPlace) -> Unit = { next ->
        view.post {
            closing = true
            open = false
            onMenuFocus(false)
            onOpen(next)
        }
    }
    var originY by remember { mutableFloatStateOf(0f) }
    var catalogY by remember { mutableFloatStateOf(0f) }
    val seenReach = remember { intArrayOf(reach) }
    LaunchedEffect(reach) {
        if (reach == seenReach[0]) return@LaunchedEffect
        seenReach[0] = reach
        if (reach == 0) return@LaunchedEffect
        closing = false
        open = true
        val target = focus[current.slot]
        repeat(8) {
            val moved = runCatching { target.requestFocus() }
            if (moved.isSuccess && moved.getOrNull() != false) return@LaunchedEffect
            delay(32)
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .onFocusChanged {
                if (!it.hasFocus) open = false
                else if (!closing) open = true
                onMenuFocus(it.hasFocus && !closing)
            }
            .onGloballyPositioned { originY = it.positionInRoot().y },
    ) {
        if (washLive) {
            TvBackdropWash(
                backdrop = backdrop,
                alpha = { shown.value * 0.74f },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!plateLive) {
            val well = lerp(PillWell, 16.dp, travel)
            val iconSize = lerp(15.dp, 9.dp, travel)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = TvPillStart)
                    .clip(PillShape)
                    .background(Color.Black.copy(alpha = 0.38f + (0.1f - 0.38f) * travel))
                    .padding(
                        horizontal = lerp(PillPad, 3.dp, travel),
                        vertical = lerp(7.dp, 4.dp, travel),
                    ),
                verticalArrangement = Arrangement.spacedBy(lerp(2.dp, 1.dp, travel)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TvSlot.entries.forEachIndexed { index, slot ->
                    val filled = slot.filled(savedFilled, watchedFilled)
                    SlotIcon(
                        slot = slot,
                        lit = slot.owns(current),
                        filled = filled,
                        size = well,
                        icon = iconSize,
                        focus = focus[index],
                        allow = false,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .graphicsLayer { translationX = plateX.value }
                    .padding(start = 22.dp, top = 16.dp, bottom = 16.dp)
                    .fillMaxHeight()
                    .width(CardWidth)
                    .border(1.dp, PlateEdge, PosterShape)
                    .clip(PosterShape)
                    .background(MenuPlate),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    TvBand.entries.forEach { band ->
                        BandTitle(band.title)
                        band.slots.forEach { slot ->
                            val index = slot.ordinal
                            SideRow(
                                slot = slot,
                                filled = slot.filled(savedFilled, watchedFilled),
                                index = index,
                                current = current,
                                open = open,
                                rowFocus = focus[index],
                                kindFocus = kindFocus,
                                onCatalogY = { catalogY = it },
                                onCatalogRow = { catalogRow = it },
                                onPick = pickPlace,
                                onDismiss = {
                                    closing = true
                                    open = false
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
            if (flyout) {
                val flyTop = with(density) { (catalogY - originY).toDp() }
                Column(
                    modifier = Modifier
                        .graphicsLayer { translationX = plateX.value }
                        .padding(start = 22.dp + CardWidth + 10.dp, top = flyTop)
                        .width(196.dp)
                        .border(1.dp, PlateEdge, PosterShape)
                        .clip(PosterShape)
                        .background(MenuPlate)
                        .onFocusChanged { flyoutRow = it.hasFocus }
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Kinds.forEachIndexed { index, kind ->
                        var focused by remember(kind) { mutableStateOf(false) }
                        val commit = { pickPlace(kind) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .focusRequester(kindFocus[index])
                                .onFocusChanged { focused = it.isFocused }
                                .onPreviewKeyEvent { event ->
                                    if (!focused) return@onPreviewKeyEvent false
                                    val native = event.nativeKeyEvent
                                    val ok = event.key == Key.DirectionCenter ||
                                        event.key == Key.Enter ||
                                        event.key == Key.NumPadEnter
                                    val right = event.key == Key.DirectionRight
                                    val back = event.key == Key.DirectionLeft ||
                                        event.key == Key.Back ||
                                        event.key == Key.Escape
                                    if (!ok && !right && !back) return@onPreviewKeyEvent false
                                    if (event.type != KeyEventType.KeyDown || native.repeatCount > 0 || native.isLongPress) {
                                        return@onPreviewKeyEvent true
                                    }
                                    when {
                                        back -> runCatching { focus[TvPlace.Cartoon.slot].requestFocus() }
                                        ok -> commit()
                                    }
                                    true
                                }
                                .focusProperties {
                                    canFocus = flyout
                                    left = focus[TvPlace.Cartoon.slot]
                                    right = FocusRequester.Cancel
                                    if (index == 0) up = FocusRequester.Cancel
                                    if (index == Kinds.lastIndex) down = FocusRequester.Cancel
                                }
                                .focusable()
                                .clip(PillShape)
                                .background(if (focused) Color.White else Color.Transparent)
                                .clickable(
                                    interactionSource = remember(kind) { MutableInteractionSource() },
                                    indication = null,
                                    onClick = commit,
                                )
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = stringResource(kind.label),
                                color = if (focused) Color(0xFF141414) else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BandTitle(@StringRes title: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(title),
            color = Color(0xFF8E8E93),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.14f)),
        )
    }
}

@Composable
private fun SideRow(
    slot: TvSlot,
    filled: Boolean,
    index: Int,
    current: TvPlace,
    open: Boolean,
    rowFocus: FocusRequester,
    kindFocus: List<FocusRequester>,
    onCatalogY: (Float) -> Unit,
    onCatalogRow: (Boolean) -> Unit,
    onPick: (TvPlace) -> Unit,
    onDismiss: () -> Unit,
) {
    var focused by remember(slot) { mutableStateOf(false) }
    val view = LocalView.current
    val ink = if (focused) Color(0xFF141414) else Color.White
    val glyph = menuTint(slot, filled, focused, slot.owns(current))
    val openKind = {
        val picked = Kinds.indexOf(current).coerceAtLeast(0)
        runCatching { kindFocus[picked].requestFocus() }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .onGloballyPositioned {
                if (slot == TvSlot.Catalog) onCatalogY(it.positionInRoot().y)
            }
            .focusRequester(rowFocus)
            .onFocusChanged {
                focused = it.isFocused
                if (slot == TvSlot.Catalog) onCatalogRow(it.isFocused)
            }
            .onPreviewKeyEvent { event ->
                if (!focused) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val right = event.key == Key.DirectionRight
                val enter = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                val back = event.key == Key.Back || event.key == Key.Escape
                if (!right && !enter && !back) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown || native.repeatCount > 0 || native.isLongPress) {
                    return@onPreviewKeyEvent true
                }
                when {
                    back -> view.post(onDismiss)
                    slot == TvSlot.Catalog && (right || enter) -> openKind()
                    right || enter -> slot.place?.let(onPick)
                }
                true
            }
            .focusProperties {
                canFocus = open
                left = FocusRequester.Cancel
                right = if (slot == TvSlot.Catalog) kindFocus[Kinds.indexOf(current).coerceAtLeast(0)] else FocusRequester.Cancel
                if (index == 0) up = FocusRequester.Cancel
                if (index == TvSlot.entries.lastIndex) down = FocusRequester.Cancel
            }
            .focusable()
            .clip(PillShape)
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(
                interactionSource = remember(slot) { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (slot == TvSlot.Catalog) openKind() else slot.place?.let(onPick)
                },
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlotGlyph(slot, slot.menuIcon(filled), glyph, 18.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(slot.label),
            color = ink,
            fontSize = 13.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (slot == TvSlot.Catalog) {
            Icon(
                imageVector = ShellIcons.chevron,
                contentDescription = null,
                tint = if (focused) ink else Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

private fun TvSlot.owns(place: TvPlace): Boolean = when (this) {
    TvSlot.Movies -> place == TvPlace.Movie
    TvSlot.Series -> place == TvPlace.Serial
    TvSlot.Catalog -> place == TvPlace.Cartoon ||
        place == TvPlace.CartoonSeries ||
        place == TvPlace.Anime
    else -> this.place == place
}

@Composable
private fun SlotIcon(
    slot: TvSlot,
    lit: Boolean,
    filled: Boolean,
    size: androidx.compose.ui.unit.Dp,
    icon: androidx.compose.ui.unit.Dp,
    focus: FocusRequester,
    allow: Boolean,
) {
    val bare = slot.marksLibrary() && !filled
    Box(
        modifier = Modifier
            .size(size)
            .focusRequester(focus)
            .focusProperties { canFocus = allow }
            .focusable()
            .clip(CircleShape)
            .background(if (lit && !bare) slot.color.copy(alpha = 0.22f) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        SlotGlyph(slot, slot.menuIcon(filled), menuTint(slot, filled, focused = false, lit = lit), icon)
    }
}

private fun TvSlot.marksLibrary(): Boolean = this == TvSlot.Favorites || this == TvSlot.Watched

private fun TvSlot.filled(savedFilled: Boolean, watchedFilled: Boolean): Boolean = when (this) {
    TvSlot.Favorites -> savedFilled
    TvSlot.Watched -> watchedFilled
    else -> true
}

private fun TvSlot.menuIcon(filled: Boolean): ImageVector? = when (this) {
    TvSlot.Favorites -> if (filled) icon else BookmarkOutline
    TvSlot.Watched -> if (filled) TvTelegramChecks else Icons.Filled.Check
    else -> icon
}

private fun menuTint(slot: TvSlot, filled: Boolean, focused: Boolean, lit: Boolean): Color {
    if (slot.marksLibrary() && !filled) {
        return if (focused) Color(0xFF141414) else Color.White
    }
    return when {
        slot == TvSlot.Watched -> slot.color
        slot == TvSlot.Favorites && filled -> slot.color
        focused -> Color(0xFF141414)
        lit -> slot.color
        else -> IdleInk
    }
}

@Composable
private fun SlotGlyph(
    slot: TvSlot,
    icon: ImageVector?,
    tint: Color,
    size: androidx.compose.ui.unit.Dp,
) {
    val description = stringResource(slot.label)
    val glyph = Modifier.size(size)
    if (slot.mark != 0) {
        Icon(painterResource(slot.mark), description, tint = tint, modifier = glyph)
    } else if (icon != null) {
        Icon(icon, description, tint = tint, modifier = glyph)
    }
}
