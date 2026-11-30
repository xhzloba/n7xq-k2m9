package com.example.movie.tvui

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.movie.R
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.Movie
import com.example.movie.presentation.home.rememberVoiceDictation
import com.example.movie.presentation.shell.ShellIcons
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PlayBlue
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CyrillicRows = listOf(
    "абвгдеёжзий",
    "клмнопрстуф",
    "хцчшщъыьэюя",
)
private val LatinRows = listOf(
    "abcdefghijk",
    "lmnopqrstuv",
    "wxyz-.'0123",
)
private const val Digits = "1234567890"
private val KeyGap = 6.dp
private val KeyHeight = 32.dp
private val BoardWidth = 434.dp
private val LetterWidth = 34.dp
private val DigitWidth = 38.dp
private val QueryLimit = 48

private enum class KeyKind { Char, Space, Back, Clear, Lang, Voice }

private data class SearchKey(val kind: KeyKind, val char: Char = ' ')

/**
 * Системная клавиатура на ТВ забирает фокус и вешает экран.
 * Набор только этой сеткой, IME не открываем.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun TvSearchScreen(
    menuFocus: FocusRequester,
    posterTarget: TvPosterTarget,
    menuFocused: Boolean,
    hold: Boolean,
    onReachMenu: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var cyrillic by rememberSaveable { mutableStateOf(true) }
    var results by remember { mutableStateOf<List<Movie>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf("") }
    val letters = if (cyrillic) CyrillicRows else LatinRows
    val letterFocus = remember { List(CyrillicRows.size) { List(CyrillicRows[0].length) { FocusRequester() } } }
    val digitFocus = remember { List(Digits.length) { FocusRequester() } }
    val actionFocus = remember { List(5) { FocusRequester() } }
    var landed by remember { mutableStateOf<FocusRequester?>(null) }
    var actionReturn by remember { mutableIntStateOf(2) }
    val voice = rememberVoiceDictation { spoken ->
        val next = spoken.trim().replace(Regex("\\s+"), " ").take(QueryLimit)
        if (next.isNotEmpty()) query = next
    }
    var posterIndex by remember { mutableIntStateOf(0) }
    var onPoster by remember { mutableStateOf(false) }
    val posterFocus = remember(results.size) { List(results.size) { FocusRequester() } }
    val listState = rememberLazyListState()
    val alive = !hold

    SideEffect {
        val back = landed ?: letterFocus[0][0]
        posterTarget.requester = back
        posterTarget.poster = back
    }
    LaunchedEffect(Unit) {
        val imm = view.context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
    LaunchedEffect(hold, menuFocused) {
        if ((hold || menuFocused) && voice.listening) voice.toggle()
    }
    LaunchedEffect(menuFocused, hold) {
        if (menuFocused || hold) return@LaunchedEffect
        val target = landed ?: letterFocus[0][0]
        repeat(8) {
            if (runCatching { target.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            delay(40)
        }
    }
    LaunchedEffect(query) {
        val text = query.trim()
        if (text.length < 2) {
            searching = false
            failed = false
            settled = ""
            results = emptyList()
            return@LaunchedEffect
        }
        delay(240)
        if (query.trim() != text) return@LaunchedEffect
        searching = true
        val page = container.searchMovies(text)
        if (query.trim() != text) return@LaunchedEffect
        searching = false
        page.onSuccess {
            results = it.movies
            failed = false
            settled = text
        }.onFailure {
            results = emptyList()
            failed = true
            settled = text
        }
    }
    LaunchedEffect(results, hold, menuFocused) {
        if (hold || menuFocused || !onPoster) return@LaunchedEffect
        if (results.isEmpty()) {
            onPoster = false
            runCatching { actionFocus[actionReturn].requestFocus() }
            return@LaunchedEffect
        }
        val index = posterIndex.coerceIn(0, results.lastIndex)
        posterIndex = index
        listState.scrollToItem((index - 2).coerceAtLeast(0))
        repeat(6) {
            if (runCatching { posterFocus[index].requestFocus() }.getOrNull() == true) return@LaunchedEffect
            delay(32)
        }
    }

    fun press(key: SearchKey) {
        when (key.kind) {
            KeyKind.Char -> if (query.length < QueryLimit) query += key.char
            KeyKind.Space -> if (query.isNotEmpty() && !query.endsWith(' ') && query.length < QueryLimit) {
                query += ' '
            }
            KeyKind.Back -> if (query.isNotEmpty()) query = query.dropLast(1)
            KeyKind.Clear -> query = ""
            KeyKind.Lang -> cyrillic = !cyrillic
            KeyKind.Voice -> Unit
        }
    }

    fun focusPoster(index: Int) {
        if (results.isEmpty() || hold) return
        val next = index.coerceIn(0, results.lastIndex)
        scope.launch {
            listState.scrollToItem((next - 2).coerceAtLeast(0))
            repeat(6) {
                if (runCatching { posterFocus.getOrNull(next)?.requestFocus() }.getOrNull() == true) return@launch
                delay(24)
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .padding(start = TvRailInset, top = 28.dp, end = 32.dp),
    ) {
        QueryLine(query = query, searching = searching, listening = voice.listening)
        Spacer(Modifier.height(14.dp))
        letters.forEachIndexed { row, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
                line.forEachIndexed { col, char ->
                    val left = if (col == 0) null else letterFocus[row][col - 1]
                    val right = letterFocus[row].getOrNull(col + 1)
                    val up = if (row == 0) null else letterFocus[row - 1][col]
                    val down = if (row < letters.lastIndex) {
                        letterFocus[row + 1][col.coerceAtMost(letters[row + 1].lastIndex)]
                    } else {
                        digitFocus[col.coerceAtMost(digitFocus.lastIndex)]
                    }
                    SearchCap(
                        label = char.toString(),
                        requester = letterFocus[row][col],
                        enabled = alive,
                        width = LetterWidth,
                        wideText = false,
                        left = left,
                        right = right,
                        up = up,
                        down = down,
                        onEdgeLeft = onReachMenu,
                        onFocused = {
                            landed = letterFocus[row][col]
                            onPoster = false
                        },
                        onPress = { press(SearchKey(KeyKind.Char, char)) },
                        onDelete = { press(SearchKey(KeyKind.Back)) },
                    )
                }
            }
            Spacer(Modifier.height(KeyGap))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
            Digits.forEachIndexed { col, char ->
                val down = actionFocus[when {
                    col <= 0 -> 0
                    col <= 2 -> 1
                    col <= 6 -> 2
                    col <= 8 -> 3
                    else -> 4
                }]
                SearchCap(
                    label = char.toString(),
                    requester = digitFocus[col],
                    enabled = alive,
                    width = DigitWidth,
                    wideText = false,
                    left = digitFocus.getOrNull(col - 1),
                    right = digitFocus.getOrNull(col + 1),
                    up = letterFocus[2][col.coerceAtMost(letters[2].lastIndex)],
                    down = down,
                    onEdgeLeft = onReachMenu,
                    onFocused = {
                        landed = digitFocus[col]
                        onPoster = false
                    },
                    onPress = { press(SearchKey(KeyKind.Char, char)) },
                    onDelete = { press(SearchKey(KeyKind.Back)) },
                )
            }
        }
        Spacer(Modifier.height(KeyGap))
        Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
            val labels = listOf(
                "",
                if (cyrillic) "ABC" else "АБВ",
                stringResource(R.string.search_space),
                "⌫",
                stringResource(R.string.search_clear),
            )
            val widths = listOf(40.dp, 56.dp, 180.dp, 48.dp, 86.dp)
            val kinds = listOf(KeyKind.Voice, KeyKind.Lang, KeyKind.Space, KeyKind.Back, KeyKind.Clear)
            labels.forEachIndexed { col, label ->
                val voiceKey = kinds[col] == KeyKind.Voice
                SearchCap(
                    label = label,
                    icon = if (voiceKey) ShellIcons.mic else null,
                    lit = voiceKey && voice.listening,
                    requester = actionFocus[col],
                    enabled = alive,
                    width = widths[col],
                    wideText = true,
                    left = actionFocus.getOrNull(col - 1),
                    right = actionFocus.getOrNull(col + 1),
                    up = digitFocus[when (col) {
                        0 -> 0
                        1 -> 2
                        2 -> 5
                        3 -> 8
                        else -> 9
                    }],
                    down = null,
                    onEdgeLeft = onReachMenu,
                    onDown = if (results.isEmpty()) null else ({ focusPoster(posterIndex) }),
                    onFocused = {
                        landed = actionFocus[col]
                        actionReturn = col
                        onPoster = false
                    },
                    onPress = {
                        if (kinds[col] == KeyKind.Voice) voice.toggle() else press(SearchKey(kinds[col]))
                    },
                    onDelete = { press(SearchKey(KeyKind.Back)) },
                    repeatable = kinds[col] == KeyKind.Back,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        when {
            failed && settled.isNotEmpty() -> Status(stringResource(R.string.popular_load_error))
            settled.length >= 2 && results.isEmpty() && !searching -> Status(stringResource(R.string.search_empty))
            results.isNotEmpty() -> {
                val context = LocalContext.current
                val posterW = 96.dp
                val posterH = 142.dp
                val posterPxW = with(LocalDensity.current) { posterW.roundToPx() }
                val posterPxH = with(LocalDensity.current) { posterH.roundToPx() }
                LazyRow(
                    state = listState,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(end = 48.dp, top = 4.dp, bottom = 8.dp),
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxWidth().height(posterH + 52.dp),
                ) {
                    itemsIndexed(results, key = { index, item -> "${item.id}#$index" }) { index, item ->
                        SearchPoster(
                            movie = item,
                            requester = posterFocus[index],
                            enabled = alive,
                            width = posterW,
                            height = posterH,
                            pxW = posterPxW,
                            pxH = posterPxH,
                            context = context,
                            up = actionFocus[actionReturn],
                            onFocused = {
                                landed = posterFocus[index]
                                posterIndex = index
                                onPoster = true
                            },
                            onDelete = { press(SearchKey(KeyKind.Back)) },
                            onHorizontal = { delta ->
                                val next = index + delta
                                if (delta < 0 && index == 0) {
                                    onReachMenu()
                                    return@SearchPoster
                                }
                                if (next !in results.indices) return@SearchPoster
                                focusPoster(next)
                            },
                            onOpen = { onOpenMovie(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueryLine(query: String, searching: Boolean, listening: Boolean) {
    Row(
        Modifier
            .width(BoardWidth)
            .height(42.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ShellIcons.search,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        if (query.isEmpty()) {
            Text(
                text = stringResource(if (listening) R.string.search_voice_listen else R.string.search_hint),
                color = if (listening) Color.White else CinemaMuted,
                fontSize = 16.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        } else {
            val shown = if (query.length > 28) "…" + query.takeLast(27) else query
            Text(
                text = shown,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.widthIn(max = 300.dp),
            )
            Box(
                Modifier
                    .padding(start = 2.dp)
                    .width(2.dp)
                    .height(18.dp)
                    .background(Color(0xFF2AD8FF)),
            )
            Spacer(Modifier.weight(1f))
        }
        if (searching) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun Status(text: String) {
    Text(text = text, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
}

@Composable
private fun SearchCap(
    label: String,
    requester: FocusRequester,
    icon: ImageVector? = null,
    lit: Boolean = false,
    enabled: Boolean,
    width: Dp,
    wideText: Boolean,
    left: FocusRequester?,
    right: FocusRequester?,
    up: FocusRequester?,
    down: FocusRequester?,
    onEdgeLeft: () -> Unit,
    onFocused: () -> Unit,
    onPress: () -> Unit,
    onDown: (() -> Unit)? = null,
    onDelete: () -> Unit = {},
    repeatable: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .width(width)
            .height(KeyHeight)
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (!focused) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionLeft -> {
                        if (!down) return@onPreviewKeyEvent true
                        if (left == null) {
                            if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                            onEdgeLeft()
                        }
                        left == null
                    }
                    Key.DirectionDown -> {
                        if (onDown == null) return@onPreviewKeyEvent false
                        if (!down) return@onPreviewKeyEvent true
                        if (native.repeatCount > 0) return@onPreviewKeyEvent true
                        onDown()
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!down) return@onPreviewKeyEvent true
                        if (!repeatable && (native.repeatCount > 0 || native.isLongPress)) {
                            return@onPreviewKeyEvent true
                        }
                        onPress()
                        true
                    }
                    Key.Backspace, Key.Delete -> {
                        if (!down) return@onPreviewKeyEvent true
                        onDelete()
                        true
                    }
                    else -> false
                }
            }
            .focusProperties {
                canFocus = enabled
                this.left = left ?: FocusRequester.Cancel
                this.right = right ?: FocusRequester.Cancel
                this.up = up ?: FocusRequester.Cancel
                this.down = down ?: FocusRequester.Cancel
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onPress,
            )
            .clip(shape)
            .background(
                when {
                    focused -> Color.White
                    lit -> PlayBlue
                    else -> Color.White.copy(alpha = 0.08f)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (focused) Color.Black else Color.White
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.search_voice),
                tint = ink,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Text(
                text = label,
                color = ink,
                fontSize = if (wideText) 13.sp else 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SearchPoster(
    movie: Movie,
    requester: FocusRequester,
    enabled: Boolean,
    width: Dp,
    height: Dp,
    pxW: Int,
    pxH: Int,
    context: android.content.Context,
    up: FocusRequester,
    onFocused: () -> Unit,
    onDelete: () -> Unit,
    onHorizontal: (Int) -> Unit,
    onOpen: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .focusRequester(requester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .onPreviewKeyEvent { event ->
                    if (!focused) return@onPreviewKeyEvent false
                    val native = event.nativeKeyEvent
                    val down = event.type == KeyEventType.KeyDown
                    when (event.key) {
                        Key.DirectionLeft -> {
                            if (!down) return@onPreviewKeyEvent true
                            if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                            onHorizontal(-1)
                            true
                        }
                        Key.DirectionRight -> {
                            if (!down) return@onPreviewKeyEvent true
                            if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                            onHorizontal(1)
                            true
                        }
                        Key.DirectionUp -> {
                            if (!down) return@onPreviewKeyEvent true
                            if (native.repeatCount > 0) return@onPreviewKeyEvent true
                            runCatching { up.requestFocus() }
                            true
                        }
                        Key.Backspace, Key.Delete -> {
                            if (!down) return@onPreviewKeyEvent true
                            onDelete()
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (!down) return@onPreviewKeyEvent true
                            if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                            onOpen()
                            true
                        }
                        else -> false
                    }
                }
                .focusProperties {
                    canFocus = enabled
                    this.up = FocusRequester.Cancel
                    this.down = FocusRequester.Cancel
                    this.left = FocusRequester.Cancel
                    this.right = FocusRequester.Cancel
                }
                .clickable(
                    interactionSource = remember(movie.id) { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                )
                .border(2.dp, if (focused) Color.White else Color.Transparent, PosterShape)
                .clip(PosterShape)
                .background(Color(0xFF2A2A2E)),
            contentAlignment = Alignment.Center,
        ) {
            val cover = movie.posterUrl?.takeIf { it.isNotBlank() }
            var missing by remember(movie.id, cover) { mutableStateOf(cover == null) }
            if (!missing) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(cover)
                        .size(pxW, pxH)
                        .crossfade(false)
                        .build(),
                    contentDescription = movie.title,
                    contentScale = ContentScale.Crop,
                    onError = { missing = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (missing) {
                Icon(
                    imageVector = ShellIcons.trailers,
                    contentDescription = movie.title,
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = movie.title,
            color = if (focused) Color.White else CinemaMuted,
            fontSize = 12.sp,
            lineHeight = 14.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        movie.year?.takeIf { it > 0 }?.let { year ->
            Text(
                text = year.toString(),
                color = CinemaMuted,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                maxLines = 1,
            )
        }
    }
}
