package com.example.movie.tvui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.ui.viewinterop.AndroidView
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.movie.R
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.TorrentOffer
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun TvTorrentsPlate(
    movieId: String,
    title: String,
    onClose: () -> Unit,
) {
    TvPlateOpen()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val connecting = stringResource(R.string.tv_torrent_buffer)
    val playFailed = stringResource(R.string.tv_torrent_play_failed)
    val live by TvTorrentPlay.status.collectAsStateWithLifecycle()
    var loading by remember(movieId) { mutableStateOf(true) }
    var failed by remember(movieId) { mutableStateOf(false) }
    var items by remember(movieId) { mutableStateOf<List<TorrentOffer>>(emptyList()) }
    var filter by remember(movieId) { mutableStateOf<Int?>(null) }
    var note by remember(movieId) { mutableStateOf<String?>(null) }
    LaunchedEffect(movieId) {
        loading = true
        failed = false
        note = null
        filter = null
        val result = container.loadTorrents(movieId)
        items = result.getOrElse { emptyList() }
        failed = result.isFailure
        loading = false
    }
    val qualities = items.mapNotNull { it.quality }.distinct().sortedDescending()
    val visible = if (filter == null) items else items.filter { it.quality == filter }
    val showChips = !loading && !failed && qualities.size > 1
    val parked = loading || failed || visible.isEmpty()
    val plateFocus = remember { FocusRequester() }
    val lead = remember { FocusRequester() }
    var holding by remember(movieId) { mutableStateOf(true) }
    var listReady by remember(movieId) { mutableStateOf(false) }
    val born = remember(movieId) { android.os.SystemClock.uptimeMillis() }
    val chipRequesters = remember(qualities) { List(qualities.size + 1) { FocusRequester() } }
    val peerKey = visible.joinToString("\n") { it.id }
    val peers = remember(peerKey) { List((visible.size - 1).coerceAtLeast(0)) { FocusRequester() } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun requesterOf(index: Int): FocusRequester = if (index == 0) lead else peers[index - 1]
    fun focusAt(target: Int) {
        if (target !in visible.indices) return
        val requester = requesterOf(target)
        if (runCatching { requester.requestFocus() }.getOrNull() == true) return
        scope.launch {
            listState.scrollToItem(target)
            repeat(8) {
                if (runCatching { requester.requestFocus() }.getOrNull() == true) return@launch
                delay(16)
            }
        }
    }
    fun focusChip() {
        if (!showChips) return
        val index = if (filter == null) 0 else qualities.indexOf(filter).let { if (it < 0) 0 else it + 1 }
        chipRequesters.getOrNull(index)?.let { runCatching { it.requestFocus() } }
    }
    fun focusList() {
        if (visible.isEmpty()) return
        if (runCatching { lead.requestFocus() }.getOrNull() == true) {
            listReady = true
            holding = false
            return
        }
        scope.launch {
            listState.scrollToItem(0)
            repeat(8) {
                if (runCatching { lead.requestFocus() }.getOrNull() == true) {
                    listReady = true
                    holding = false
                    return@launch
                }
                delay(16)
            }
        }
    }
    LaunchedEffect(loading, failed, items.isEmpty()) {
        if (loading || failed || items.isEmpty()) {
            holding = true
            repeat(8) {
                if (runCatching { plateFocus.requestFocus() }.getOrNull() == true) return@LaunchedEffect
                delay(32)
            }
            return@LaunchedEffect
        }
        delay(280)
        repeat(12) {
            if (runCatching { lead.requestFocus() }.getOrNull() == true) {
                listReady = true
                holding = false
                return@LaunchedEffect
            }
            delay(32)
        }
    }
    val installed = remember { context.torrentPlayers() }
    val lumenIcon = remember { context.packageManager.getApplicationIcon(context.packageName) }
    val lumenName = stringResource(R.string.app_name)
    var chosen by remember(movieId) { mutableStateOf<TorrentOffer?>(null) }
    val choiceFocus = remember(installed) { List(installed.size + 1) { FocusRequester() } }
    LaunchedEffect(chosen?.id) {
        if (chosen == null) return@LaunchedEffect
        val first = choiceFocus.firstOrNull() ?: return@LaunchedEffect
        repeat(8) {
            if (runCatching { first.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            delay(24)
        }
    }
    fun playHere(offer: TorrentOffer) {
        scope.launch {
            note = connecting
            val url = TvTorrentPlay.open(context, offer.magnet)
            if (url == null) {
                note = playFailed
                return@launch
            }
            context.startActivity(
                Intent(context, TvPlayerActivity::class.java)
                    .putExtra(TvPlayerActivity.EXTRA_URL, url)
                    .putExtra(TvPlayerActivity.EXTRA_KIND, "file")
                    .putExtra(TvPlayerActivity.EXTRA_TITLE, title)
                    .putExtra(TvPlayerActivity.EXTRA_CODEC, "H264"),
            )
            TvTorrentPlay.status.value = ""
            note = null
        }
    }
    fun playIn(player: InstalledPlayer, offer: TorrentOffer) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(offer.magnet)).apply {
            component = ComponentName(player.packageName, player.activity)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(view) }.isFailure) note = playFailed
    }
    fun activate(offer: TorrentOffer) {
        if (android.os.SystemClock.uptimeMillis() - born < 400L) return
        chosen = offer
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
                .fillMaxHeight()
                .border(1.dp, Color.White.copy(alpha = 0.16f), PosterShape)
                .clip(PosterShape)
                .background(Color(0xFF0C0C0C))
                .padding(16.dp)
                .then(
                    if (holding) {
                        Modifier
                            .focusRequester(plateFocus)
                            .plateArrows(
                                onLeft = onClose,
                                onUp = { if (showChips) focusChip() },
                                onDown = { if (!loading && !failed && visible.isNotEmpty()) focusList() },
                            )
                            .lockFocus()
                            .focusable()
                    } else {
                        Modifier
                    },
                ),
        ) {
            Text(
                text = stringResource(R.string.tv_torrents),
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (title.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    color = CinemaMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!loading && !failed) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.tv_torrents_count, visible.size),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
            val status = live.ifBlank { note }
            if (status != null) {
                Spacer(Modifier.height(6.dp))
                Text(text = status, color = SeedGreen, fontSize = 12.sp, lineHeight = 16.sp)
            }
            if (showChips) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TorrentChip(
                        label = stringResource(R.string.tv_torrents_all),
                        selected = filter == null,
                        enabled = listReady,
                        requester = chipRequesters[0],
                        onLeft = onClose,
                        onRight = { chipRequesters.getOrNull(1)?.let { runCatching { it.requestFocus() } } },
                        onDown = ::focusList,
                        onPick = { filter = null },
                    )
                    qualities.forEachIndexed { index, quality ->
                        val chip = index + 1
                        TorrentChip(
                            label = qualityLabel(quality),
                            selected = filter == quality,
                            enabled = listReady,
                            requester = chipRequesters[chip],
                            onLeft = { runCatching { chipRequesters[chip - 1].requestFocus() } },
                            onRight = {
                                chipRequesters.getOrNull(chip + 1)?.let { runCatching { it.requestFocus() } }
                            },
                            onDown = ::focusList,
                            onPick = { filter = quality },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val offer = chosen
            if (offer != null) {
                Text(
                    text = stringResource(R.string.tv_torrent_choose),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item(key = "lumen") {
                        PlayerChoice(
                            label = lumenName,
                            icon = lumenIcon,
                            requester = choiceFocus[0],
                            onLeft = { chosen = null; focusList() },
                            onUp = { },
                            onDown = { choiceFocus.getOrNull(1)?.let { runCatching { it.requestFocus() } } },
                            onOpen = { playHere(offer) },
                        )
                    }
                    itemsIndexed(installed, key = { _, player -> player.packageName }) { index, player ->
                        val at = index + 1
                        PlayerChoice(
                            label = player.label,
                            icon = player.icon,
                            requester = choiceFocus[at],
                            onLeft = { chosen = null; focusList() },
                            onUp = { runCatching { choiceFocus[at - 1].requestFocus() } },
                            onDown = { choiceFocus.getOrNull(at + 1)?.let { runCatching { it.requestFocus() } } },
                            onOpen = { playIn(player, offer) },
                        )
                    }
                }
            } else if (parked) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        loading -> CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        failed -> Text(
                            text = stringResource(R.string.tv_torrents_error),
                            color = Color.White.copy(alpha = 0.84f),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                        else -> Text(
                            text = stringResource(R.string.tv_torrents_empty),
                            color = Color.White.copy(alpha = 0.84f),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    itemsIndexed(visible, key = { _, item -> item.id }) { index, item ->
                        TorrentRow(
                            item = item,
                            top = index == 0 && filter == null,
                            requester = requesterOf(index),
                            onLeft = onClose,
                            onUp = { if (index == 0) focusChip() else focusAt(index - 1) },
                            onDown = { focusAt(index + 1) },
                            onOpen = { activate(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TorrentChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    requester: FocusRequester,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onDown: () -> Unit,
    onPick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(percent = 50)
    Text(
        text = label,
        color = if (focused) Color.Black else Color.White,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .focusRequester(requester)
            .plateArrows(onLeft = onLeft, onRight = onRight, onDown = onDown)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onPick()
            }
            .lockFocus(enabled)
            .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
            .padding(2.dp)
            .clip(shape)
            .background(
                when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.18f)
                    else -> Color.White.copy(alpha = 0.08f)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDown,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun TorrentRow(
    item: TorrentOffer,
    top: Boolean,
    requester: FocusRequester,
    onLeft: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onOpen: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val meta = listOf(item.sizeName, item.bitrate, item.trackerName)
        .filter { it.isNotBlank() && it != "—" }
        .joinToString(" · ")
        .ifBlank { item.sizeName }
    Row(
        Modifier
            .fillMaxWidth()
            .focusRequester(requester)
            .plateArrows(onLeft = onLeft, onUp = onUp, onDown = onDown)
            .onFocusChanged { focused = it.isFocused }
            .lockFocus()
            .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpen,
            )
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .width(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = qualityLabel(item.quality),
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = meta,
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (top) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.tv_torrents_top),
                        color = Color.White,
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = item.title,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = seedLine(item.seeds, item.peers), fontSize = 11.sp, lineHeight = 14.sp)
                if (item.voice.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.voice,
                        color = CinemaMuted,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerChoice(
    label: String,
    icon: Drawable,
    requester: FocusRequester,
    onLeft: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onOpen: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .focusRequester(requester)
            .plateArrows(onLeft = onLeft, onUp = onUp, onDown = onDown)
            .onPreviewKeyEvent { event ->
                val open = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                if (!open) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                val native = event.nativeKeyEvent
                if (native.repeatCount > 0 || native.isLongPress) return@onPreviewKeyEvent true
                onOpen()
                true
            }
            .onFocusChanged { focused = it.isFocused }
            .lockFocus()
            .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpen,
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(
            modifier = Modifier.size(28.dp),
            factory = { viewContext ->
                ImageView(viewContext).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            },
            update = { it.setImageDrawable(icon) },
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = if (focused) Color.White else Color.White.copy(alpha = 0.84f),
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private class InstalledPlayer(
    val label: String,
    val icon: Drawable,
    val packageName: String,
    val activity: String,
)

private fun android.content.Context.torrentPlayers(): List<InstalledPlayer> {
    val probe = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"),
    )
    val found = if (Build.VERSION.SDK_INT >= 33) {
        packageManager.queryIntentActivities(
            probe,
            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
        )
    } else {
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(probe, PackageManager.MATCH_ALL)
    }
    return found.map { info ->
        InstalledPlayer(
            label = info.loadLabel(packageManager).toString(),
            icon = info.loadIcon(packageManager),
            packageName = info.activityInfo.packageName,
            activity = info.activityInfo.name,
        )
    }.filter { it.packageName != packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

internal fun Modifier.plateArrows(
    onLeft: () -> Unit,
    onRight: (() -> Unit)? = null,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
): Modifier = onPreviewKeyEvent { event ->
    val known = event.key == Key.DirectionLeft ||
        event.key == Key.DirectionRight ||
        event.key == Key.DirectionUp ||
        event.key == Key.DirectionDown
    if (!known) return@onPreviewKeyEvent false
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
    val native = event.nativeKeyEvent
    val repeat = native.repeatCount > 0 || native.isLongPress
    when (event.key) {
        Key.DirectionLeft -> if (!repeat) onLeft()
        Key.DirectionRight -> if (!repeat) onRight?.invoke()
        Key.DirectionUp -> onUp?.invoke()
        Key.DirectionDown -> onDown?.invoke()
        else -> Unit
    }
    true
}

internal fun Modifier.lockFocus(enabled: Boolean = true): Modifier = focusProperties {
    canFocus = enabled
    left = FocusRequester.Cancel
    right = FocusRequester.Cancel
    up = FocusRequester.Cancel
    down = FocusRequester.Cancel
}

private fun qualityLabel(quality: Int?): String = when {
    quality == null || quality <= 0 -> "—"
    quality >= 2160 -> "4K"
    else -> "${quality}p"
}

private fun compactCount(value: Int): String = when {
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> "${value / 1000}.${(value % 1000) / 100}k"
    else -> value.toString()
}

private fun seedLine(seeds: Int, peers: Int) = buildAnnotatedString {
    withStyle(SpanStyle(color = SeedGreen, fontWeight = FontWeight.SemiBold)) {
        append("↑ ${compactCount(seeds)}")
    }
    withStyle(SpanStyle(color = CinemaMuted)) {
        append("  ·  ↓ ${compactCount(peers)}")
    }
}

private enum class MagnetResult { Opened, Copied, Failed }

private fun android.content.Context.openMagnet(magnet: String, chooserTitle: String): MagnetResult {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(magnet)).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
    }
    val handlers = runCatching {
        packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrDefault(emptyList())
    try {
        when (handlers.size) {
            0 -> startActivity(view)
            1 -> {
                val info = handlers[0].activityInfo
                view.component = ComponentName(info.packageName, info.name)
                startActivity(view)
            }
            else -> startActivity(Intent.createChooser(view, chooserTitle))
        }
        return MagnetResult.Opened
    } catch (_: ActivityNotFoundException) {
    } catch (_: RuntimeException) {
    }
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return MagnetResult.Failed
    return try {
        clipboard.setPrimaryClip(ClipData.newPlainText("magnet", magnet))
        MagnetResult.Copied
    } catch (_: RuntimeException) {
        MagnetResult.Failed
    }
}

private val SeedGreen = Color(0xFF8FE7A8)
