package com.example.movie.tvui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import android.widget.ImageView
import com.example.movie.R
import com.example.movie.data.player.WatchCodec
import com.example.movie.data.player.WatchEpisode
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import com.example.movie.data.player.WatchSubtitle
import com.example.movie.data.player.fetchLiftWatch
import com.example.movie.data.player.playlistHeights
import com.example.movie.di.LocalAppContainer
import com.example.movie.domain.model.ResumeItem
import com.example.movie.presentation.detail.codecLabel
import com.example.movie.presentation.detail.resumeWatchUrl
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

internal class TvWatchResume(
    val positionMs: Long,
    val season: Int? = null,
    val episode: Int? = null,
)

internal class TvWatchAction(
    val open: Boolean,
    val wide: Boolean = true,
    val resume: TvWatchResume? = null,
    val onOpen: () -> Unit,
)

@Composable
internal fun TvWatchPlate(
    movieId: String,
    title: String,
    year: Int?,
    logoUrl: String? = null,
    posterUrl: String? = null,
    backdropUrl: String? = null,
    type: String = "",
    onClose: () -> Unit,
) {
    TvPlateOpen()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val failedText = stringResource(R.string.tv_watch_error)
    val noPlayer = stringResource(R.string.tv_watch_no_player)
    var loading by remember(movieId) { mutableStateOf(true) }
    var failed by remember(movieId) { mutableStateOf(false) }
    var pageUrl by remember(movieId) { mutableStateOf<String?>(null) }
    var franchiseId by remember(movieId) { mutableIntStateOf(0) }
    val kept = remember(movieId) { container.resume.items.value.firstOrNull { it.id == movieId } }
    var qualityReady by remember(movieId) { mutableStateOf(false) }
    var items by remember(movieId) { mutableStateOf<List<WatchManifest>>(emptyList()) }
    var queue by remember(movieId) { mutableStateOf<List<WatchEpisode>>(emptyList()) }
    var subtitles by remember(movieId) { mutableStateOf<List<WatchSubtitle>>(emptyList()) }
    var pickedUrl by remember(movieId) { mutableStateOf<String?>(null) }
    var voices by remember(movieId) { mutableStateOf<List<String>>(emptyList()) }
    var voiceOrder by remember(movieId) { mutableStateOf<List<Int>>(emptyList()) }
    var voice by remember(movieId) { mutableIntStateOf(0) }
    var note by remember(movieId) { mutableStateOf<String?>(null) }
    var opening by remember(movieId) { mutableStateOf(false) }
    var offer by remember(movieId) { mutableStateOf<StreamOpen.Choose?>(null) }
    val plateFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val autoFocus = remember { FocusRequester() }
    var holding by remember(movieId) { mutableStateOf(true) }
    val born = remember(movieId) { android.os.SystemClock.uptimeMillis() }
    val userClose = remember(movieId) { booleanArrayOf(false) }
    fun close() {
        userClose[0] = true
        onClose()
    }
    DisposableEffect(movieId) {
        onDispose {
            if (userClose[0]) TvStreamBridge.shutdown(context)
        }
    }
    LaunchedEffect(movieId) {
        loading = true
        failed = false
        note = null
        offer = null
        val franchise = runCatching { container.loadFranchise(movieId, title, year) }.getOrNull()
        val id = franchise?.watchId
        if (id == null) {
            failed = true
            loading = false
            return@LaunchedEffect
        }
        franchiseId = id
        val page = resumeWatchUrl(id, kept?.season, kept?.episode)
        val playback = withContext(Dispatchers.IO) { runCatching { fetchLiftWatch(page) }.getOrNull() }
        val manifests = playback?.stream?.manifests.orEmpty()
        if (manifests.isEmpty()) {
            failed = true
            loading = false
            return@LaunchedEffect
        }
        pageUrl = page
        items = manifests
        queue = playback?.episodes.orEmpty()
        subtitles = playback?.stream?.subtitles.orEmpty()
        voices = playback?.stream?.audioNames.orEmpty()
        voiceOrder = playback?.stream?.audioOrder.orEmpty()
        val savedVoice = kept?.audioName?.takeIf { it.isNotBlank() }
        val byName = voices.indexOfFirst { it.equals(savedVoice, ignoreCase = true) }
        val byOrder = voiceOrder.indexOf(kept?.audioIndex ?: -1)
        voice = when {
            byName >= 0 -> byName
            byOrder >= 0 -> byOrder
            else -> 0
        }
        val savedCodec = kept?.codec?.takeIf { it.isNotBlank() }
        val restored = if (savedCodec == null) {
            null
        } else {
            manifests.matching(kept?.streamKind?.ifBlank { "hls" } ?: "hls", savedCodec)
        }
        pickedUrl = (restored ?: manifests.preferExternal()).url
        loading = false
    }
    val picked = items.firstOrNull { it.url == pickedUrl } ?: items.firstOrNull()
    var heights by remember(picked?.url) { mutableStateOf<List<Int>>(emptyList()) }
    var heightsLoading by remember(picked?.url) { mutableStateOf(false) }
    var quality by remember(picked?.url) { mutableStateOf<Int?>(null) }
    LaunchedEffect(picked?.url) {
        val url = picked?.url
        if (url == null) return@LaunchedEffect
        heightsLoading = true
        val loaded = withContext(Dispatchers.IO) { playlistHeights(url) }
        heights = loaded
        if (!qualityReady) {
            val wanted = kept?.quality ?: 0
            if (wanted > 0 && wanted in loaded) quality = wanted
            qualityReady = true
        }
        heightsLoading = false
    }
    val codecKey = items.joinToString { it.url }
    val codecRequesters = remember(codecKey) { items.map { FocusRequester() } }
    val heightRequesters = remember(heights) { heights.map { FocusRequester() } }
    val voiceKey = voices.joinToString("\n")
    val voiceRequesters = remember(voiceKey) { voices.map { FocusRequester() } }
    val voiceList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val manyVoices = voices.size > 1
    fun armed() = android.os.SystemClock.uptimeMillis() - born >= 400L
    fun focusCodec() {
        val index = items.indexOfFirst { it.url == picked?.url }.coerceAtLeast(0)
        codecRequesters.getOrNull(index)?.let { runCatching { it.requestFocus() } }
    }
    fun focusQuality() {
        val index = heights.indexOf(quality)
        val target = if (quality != null && index >= 0) heightRequesters.getOrNull(index) else autoFocus
        runCatching { (target ?: autoFocus).requestFocus() }
    }
    fun focusVoice(target: Int) {
        if (target !in voices.indices) return
        val requester = voiceRequesters[target]
        if (runCatching { requester.requestFocus() }.getOrNull() == true) return
        scope.launch {
            voiceList.scrollToItem(target)
            repeat(8) {
                if (runCatching { requester.requestFocus() }.getOrNull() == true) return@launch
                delay(16)
            }
        }
    }
    fun focusUnderQuality() {
        if (manyVoices) focusVoice(voice.coerceIn(0, voices.lastIndex))
        else runCatching { playFocus.requestFocus() }
    }
    LaunchedEffect(loading, failed, codecKey) {
        if (loading || failed || items.isEmpty()) {
            holding = true
            repeat(8) {
                if (runCatching { plateFocus.requestFocus() }.getOrNull() == true) return@LaunchedEffect
                delay(32)
            }
            return@LaunchedEffect
        }
        delay(280)
        val index = items.indexOfFirst { it.url == pickedUrl }.coerceAtLeast(0)
        val first = codecRequesters.getOrNull(index) ?: return@LaunchedEffect
        repeat(12) {
            if (runCatching { first.requestFocus() }.getOrNull() == true) {
                holding = false
                return@LaunchedEffect
            }
            delay(32)
        }
    }
    fun leavePlayers() {
        offer = null
        scope.launch {
            delay(32)
            runCatching { playFocus.requestFocus() }
        }
    }
    fun play() {
        if (!armed() || opening) return
        val manifest = items.playable(picked ?: return)
        val page = pageUrl ?: return
        val pickedVoice = voice.coerceIn(0, (voices.size - 1).coerceAtLeast(0))
        val pickedIndex = voiceOrder.getOrNull(pickedVoice) ?: pickedVoice
        note = null
        val queued = queue.map { it.queued() }
        val at = queued.indexOfFirst { ep -> ep.manifests.any { it.url == manifest.url } }.coerceAtLeast(0)
        val opening = queued.getOrNull(at)?.subtitles?.takeIf { it.isNotEmpty() } ?: subtitles
        TvPlaySession.publish(queued, at, opening)
        val position = container.resume.items.value.firstOrNull { it.id == movieId }?.positionMs ?: 0L
        runCatching {
            context.openTvPlayer(
                manifest = manifest,
                title = title,
                page = page,
                quality = quality,
                audioIndex = pickedIndex,
                audioName = voices.getOrNull(pickedVoice).orEmpty(),
                logoUrl = logoUrl,
                positionMs = position,
                movieId = movieId,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                year = year,
                type = type,
                franchiseId = franchiseId,
            )
        }.onFailure { note = failedText }
    }
    fun launch(player: StreamPlayer) {
        if (!armed() || opening) return
        val ready = offer ?: return
        opening = true
        note = null
        scope.launch {
            note = when (
                withContext(Dispatchers.IO) {
                    TvStreamBridge.launch(context, player, ready.url, ready.mime, ready.title)
                }
            ) {
                is StreamOpen.Choose -> null
                StreamOpen.Opened -> null
                StreamOpen.Missing -> noPlayer
                StreamOpen.Failed -> failedText
            }
            opening = false
        }
    }
    BackHandler {
        if (offer != null) leavePlayers() else close()
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = 28.dp, end = 28.dp, bottom = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            Modifier
                .width(340.dp)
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
                                onLeft = ::close,
                                onDown = {
                                    val first = codecRequesters.firstOrNull() ?: return@plateArrows
                                    if (runCatching { first.requestFocus() }.getOrNull() == true) holding = false
                                },
                            )
                            .lockFocus()
                            .focusable()
                    } else {
                        Modifier
                    },
                ),
        ) {
            Text(
                text = stringResource(R.string.tv_watch_online),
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
            val ready = offer
            when {
                ready != null -> {
                    PlayerChoices(
                        ready = ready,
                        onLeft = ::leavePlayers,
                        onPick = ::launch,
                        modifier = Modifier.weight(1f),
                    )
                }
                loading || failed || items.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (loading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(28.dp),
                            )
                        } else {
                            Text(
                                text = failedText,
                                color = Color.White.copy(alpha = 0.84f),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
                else -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.player_codec),
                        color = CinemaMuted,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items.forEachIndexed { index, manifest ->
                            WatchChip(
                                label = stringResource(manifest.codecLabel()),
                                selected = manifest.url == picked?.url,
                                requester = codecRequesters[index],
                                onLeft = {
                                    if (index == 0) close()
                                    else runCatching { codecRequesters[index - 1].requestFocus() }
                                },
                                onRight = {
                                    codecRequesters.getOrNull(index + 1)?.let { runCatching { it.requestFocus() } }
                                },
                                onUp = {},
                                onDown = { runCatching { autoFocus.requestFocus() } },
                                onPick = { pickedUrl = manifest.url },
                                onClick = {
                                    if (armed()) runCatching { autoFocus.requestFocus() }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.player_quality),
                            color = CinemaMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                        if (heightsLoading) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WatchChip(
                            label = stringResource(R.string.player_quality_auto),
                            selected = quality == null,
                            requester = autoFocus,
                            onLeft = ::close,
                            onRight = { heightRequesters.firstOrNull()?.let { runCatching { it.requestFocus() } } },
                            onUp = ::focusCodec,
                            onDown = ::focusUnderQuality,
                            onPick = { quality = null },
                            onClick = {
                                if (armed()) focusUnderQuality()
                            },
                        )
                        heights.forEachIndexed { index, height ->
                            WatchChip(
                                label = heightLabel(height),
                                selected = quality == height,
                                requester = heightRequesters[index],
                                onLeft = {
                                    if (index == 0) runCatching { autoFocus.requestFocus() }
                                    else runCatching { heightRequesters[index - 1].requestFocus() }
                                },
                                onRight = {
                                    heightRequesters.getOrNull(index + 1)?.let { runCatching { it.requestFocus() } }
                                },
                                onUp = ::focusCodec,
                                onDown = ::focusUnderQuality,
                                onPick = { quality = height },
                                onClick = {
                                    if (armed()) focusUnderQuality()
                                },
                            )
                        }
                    }
                    if (manyVoices) {
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.player_audio),
                                color = CinemaMuted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = voices.size.toString(),
                                color = CinemaMuted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(
                            state = voiceList,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(voices, key = { index, name -> "$index-$name" }) { index, name ->
                                WatchVoice(
                                    label = name,
                                    selected = voice == index,
                                    requester = voiceRequesters[index],
                                    onLeft = ::close,
                                    onUp = { if (index == 0) focusQuality() else focusVoice(index - 1) },
                                    onDown = {
                                        if (index == voices.lastIndex) runCatching { playFocus.requestFocus() }
                                        else focusVoice(index + 1)
                                    },
                                    onClick = {
                                        if (!armed()) return@WatchVoice
                                        voice = index
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    } else if (voices.size == 1) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.player_audio),
                            color = CinemaMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = voices[0],
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(18.dp))
                    } else {
                        Spacer(Modifier.height(18.dp))
                    }
                    WatchLaunch(
                        requester = playFocus,
                        onLeft = ::close,
                        onUp = { if (manyVoices) focusVoice(voice.coerceIn(0, voices.lastIndex)) else focusQuality() },
                        onClick = ::play,
                    )
                    val status = note
                    if (status != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(text = status, color = Color(0xFF8FE7A8), fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    if (!manyVoices) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun WatchChip(
    label: String,
    selected: Boolean,
    requester: FocusRequester,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onPick: () -> Unit,
    onClick: () -> Unit,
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
            .plateArrows(onLeft = onLeft, onRight = onRight, onUp = onUp, onDown = onDown)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onPick()
            }
            .lockFocus()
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
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun WatchLaunch(
    requester: FocusRequester,
    onLeft: () -> Unit,
    onUp: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(percent = 50)
    val foreground = if (focused) Color.Black else Color.White
    Row(
        Modifier
            .focusRequester(requester)
            .plateArrows(onLeft = onLeft, onUp = onUp)
            .onFocusChanged { focused = it.isFocused }
            .lockFocus()
            .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
            .padding(2.dp)
            .clip(shape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = foreground,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.watch_now),
            color = foreground,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun WatchVoice(
    label: String,
    selected: Boolean,
    requester: FocusRequester,
    onLeft: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val ink = if (focused || selected) Color.White else CinemaMuted
    Row(
        Modifier
            .fillMaxWidth()
            .focusRequester(requester)
            .plateArrows(onLeft = onLeft, onUp = onUp, onDown = onDown)
            .onFocusChanged { focused = it.isFocused }
            .lockFocus()
            .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
            .clip(shape)
            .background(
                when {
                    focused -> Color.White.copy(alpha = 0.08f)
                    selected -> Color.White.copy(alpha = 0.14f)
                    else -> Color.Transparent
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = ink,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected || focused) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = painterResource(if (selected) R.drawable.ic_player_check else R.drawable.ic_player_next),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PlayerChoices(
    ready: StreamOpen.Choose,
    onLeft: () -> Unit,
    onPick: (StreamPlayer) -> Unit,
    modifier: Modifier = Modifier,
) {
    val players = ready.players
    val requesters = remember(players) { players.map { FocusRequester() } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun focusAt(index: Int) {
        if (index !in players.indices) return
        val requester = requesters[index]
        if (runCatching { requester.requestFocus() }.getOrNull() == true) return
        scope.launch {
            list.scrollToItem(index)
            repeat(8) {
                if (runCatching { requester.requestFocus() }.getOrNull() == true) return@launch
                delay(16)
            }
        }
    }
    LaunchedEffect(players) {
        val first = requesters.firstOrNull() ?: return@LaunchedEffect
        repeat(12) {
            if (runCatching { first.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            delay(32)
        }
    }
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.tv_watch_open),
            color = CinemaMuted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(players, key = { _, player -> player.packageName }) { index, player ->
                PlayerPick(
                    player = player,
                    requester = requesters[index],
                    onLeft = onLeft,
                    onUp = { if (index > 0) focusAt(index - 1) },
                    onDown = { if (index < players.lastIndex) focusAt(index + 1) },
                    onClick = { onPick(player) },
                )
            }
        }
    }
}

@Composable
private fun PlayerPick(
    player: StreamPlayer,
    requester: FocusRequester,
    onLeft: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val icon = remember(player.packageName, player.activity) {
        val name = ComponentName(player.packageName, player.activity)
        runCatching { context.packageManager.getActivityIcon(name) }.getOrNull()
            ?: runCatching { context.packageManager.getApplicationIcon(player.packageName) }.getOrNull()
    }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val ink = if (focused) Color.White else CinemaMuted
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
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            AndroidView(
                modifier = Modifier.size(22.dp),
                factory = { viewContext ->
                    ImageView(viewContext).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                },
                update = { it.setImageDrawable(icon) },
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = player.label,
            color = ink,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun heightLabel(height: Int): String = if (height >= 2160) "4K" else "${height}p"

internal fun android.content.Context.openTvPlayer(
    manifest: WatchManifest,
    title: String,
    page: String,
    quality: Int?,
    audioIndex: Int,
    audioName: String,
    logoUrl: String?,
    positionMs: Long,
    movieId: String,
    posterUrl: String?,
    backdropUrl: String?,
    year: Int?,
    type: String,
    franchiseId: Int,
) {
    val intent = Intent(this, TvPlayerActivity::class.java)
        .putExtra(TvPlayerActivity.EXTRA_URL, manifest.url)
        .putExtra(
            TvPlayerActivity.EXTRA_KIND,
            if (manifest.kind == WatchKind.Hls) "hls" else "dash",
        )
        .putExtra(TvPlayerActivity.EXTRA_CODEC, manifest.codec.name)
        .putExtra(TvPlayerActivity.EXTRA_TITLE, title)
        .putExtra(TvPlayerActivity.EXTRA_PAGE, page)
        .putExtra(TvPlayerActivity.EXTRA_HEIGHT, quality ?: 0)
        .putExtra(TvPlayerActivity.EXTRA_AUDIO, audioIndex)
        .putExtra(TvPlayerActivity.EXTRA_AUDIO_NAME, audioName)
        .putExtra(TvPlayerActivity.EXTRA_LOGO, logoUrl.orEmpty())
        .putExtra(TvPlayerActivity.EXTRA_MOVIE, movieId)
        .putExtra(TvPlayerActivity.EXTRA_POSTER, posterUrl.orEmpty())
        .putExtra(TvPlayerActivity.EXTRA_BACKDROP, backdropUrl.orEmpty())
        .putExtra(TvPlayerActivity.EXTRA_YEAR, year ?: -1)
        .putExtra(TvPlayerActivity.EXTRA_TYPE, type)
        .putExtra(TvPlayerActivity.EXTRA_FRANCHISE, franchiseId)
        .putExtra(TvPlayerActivity.EXTRA_POSITION, positionMs)
    if (this !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

internal suspend fun android.content.Context.playTvResume(item: ResumeItem): Boolean {
    if (item.franchiseId <= 0) return false
    val page = resumeWatchUrl(item.franchiseId, item.season, item.episode)
    val playback = withContext(Dispatchers.IO) { runCatching { fetchLiftWatch(page) }.getOrNull() } ?: return false
    val manifests = playback.stream.manifests
    if (manifests.isEmpty()) return false
    val savedCodec = item.codec.takeIf { it.isNotBlank() }
    val manifest = manifests.playable(
        if (savedCodec == null) {
            manifests.preferExternal()
        } else {
            manifests.matching(item.streamKind.ifBlank { "hls" }, savedCodec) ?: manifests.preferExternal()
        },
    )
    val queued = playback.episodes.map { it.queued() }
    val at = queued.indexOfFirst { episode ->
        if (item.season != null && item.episode != null) {
            episode.season == item.season && episode.episode == item.episode
        } else {
            episode.manifests.any { it.url == manifest.url }
        }
    }.coerceAtLeast(0)
    val opening = queued.getOrNull(at)?.subtitles?.takeIf { it.isNotEmpty() } ?: playback.stream.subtitles
    TvPlaySession.publish(queued, at, opening)
    val names = playback.stream.audioNames
    val order = playback.stream.audioOrder
    val byName = names.indexOfFirst { it.equals(item.audioName, ignoreCase = true) }
    val byOrder = order.indexOf(item.audioIndex)
    val voice = when {
        byName >= 0 -> byName
        byOrder >= 0 -> byOrder
        else -> 0
    }
    openTvPlayer(
        manifest = manifest,
        title = item.title,
        page = page,
        quality = item.quality.takeIf { it > 0 },
        audioIndex = order.getOrNull(voice) ?: item.audioIndex,
        audioName = names.getOrNull(voice).orEmpty().ifBlank { item.audioName },
        logoUrl = item.logoUrl,
        positionMs = item.positionMs,
        movieId = item.id,
        posterUrl = item.posterUrl,
        backdropUrl = item.backdropUrl,
        year = item.year,
        type = item.type,
        franchiseId = item.franchiseId,
    )
    return true
}

private fun List<WatchManifest>.preferExternal(): WatchManifest =
    firstOrNull { it.kind == WatchKind.Hls }
        ?: firstOrNull { it.codec == WatchCodec.H264 }
        ?: first()

internal class StreamPlayer(
    val packageName: String,
    val activity: String,
    val label: String,
)

internal sealed interface StreamOpen {
    data object Opened : StreamOpen
    data object Missing : StreamOpen
    data object Failed : StreamOpen
    data class Choose(
        val players: List<StreamPlayer>,
        val url: String,
        val mime: String,
        val title: String,
    ) : StreamOpen
}

internal object TvStreamBridge {
    private var relay = false

    fun hold(context: android.content.Context, title: String) {
        relay = true
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, TvRelayService::class.java).putExtra(TvRelayService.EXTRA_TITLE, title),
            )
        }
    }

    fun open(
        context: android.content.Context,
        pageUrl: String,
        manifest: WatchManifest,
        height: Int?,
        audioName: String?,
        audioIndex: Int,
        title: String,
    ): StreamOpen {
        val url = requestStream(context, pageUrl, manifest, height, audioName, audioIndex, title)
            ?: return StreamOpen.Failed
        val mime = if (manifest.kind == WatchKind.Hls) {
            "application/vnd.apple.mpegurl"
        } else {
            "application/dash+xml"
        }
        val players = context.streamPlayers(url, mime)
        if (players.isEmpty()) return StreamOpen.Missing
        if (players.size == 1) return launch(context, players[0], url, mime, title)
        return StreamOpen.Choose(players, url, mime, title)
    }

    private fun requestStream(
        context: android.content.Context,
        pageUrl: String,
        manifest: WatchManifest,
        height: Int?,
        audioName: String?,
        audioIndex: Int,
        title: String,
    ): String? {
        relay = true
        val box = AtomicReference<String?>(null)
        val latch = CountDownLatch(1)
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (resultCode == 0) box.set(resultData?.getString(TvRelayService.EXTRA_STREAM))
                latch.countDown()
            }
        }
        val intent = Intent(context, TvRelayService::class.java)
            .putExtra(TvRelayService.EXTRA_TITLE, title)
            .putExtra(TvRelayService.EXTRA_PAGE, pageUrl)
            .putExtra(TvRelayService.EXTRA_URL, manifest.url)
            .putExtra(TvRelayService.EXTRA_KIND, if (manifest.kind == WatchKind.Hls) "hls" else "dash")
            .putExtra(TvRelayService.EXTRA_HEIGHT, height ?: 0)
            .putExtra(TvRelayService.EXTRA_AUDIO, audioIndex)
            .putExtra(TvRelayService.EXTRA_AUDIO_NAME, audioName)
            .putExtra(TvRelayService.EXTRA_REPLY, receiver)
        val started = runCatching { ContextCompat.startForegroundService(context, intent) }.isSuccess
        if (!started || !latch.await(40, TimeUnit.SECONDS)) return null
        return box.get()?.takeIf { it.startsWith("http://127.0.0.1:") }
    }

    fun launch(
        context: android.content.Context,
        player: StreamPlayer,
        url: String,
        mime: String,
        title: String,
    ): StreamOpen {
        hold(context, title)
        return context.launch(context.playerIntent(player, url, mime, title))
    }

    fun shutdown(context: android.content.Context) {
        if (!relay) return
        relay = false
        runCatching {
            context.startService(
                Intent(context, TvRelayService::class.java).setAction(TvRelayService.ACTION_STOP),
            )
        }
    }
}

private fun android.content.Context.launch(intent: Intent): StreamOpen {
    val run = {
        try {
            startActivity(intent)
            StreamOpen.Opened
        } catch (_: ActivityNotFoundException) {
            StreamOpen.Missing
        } catch (_: RuntimeException) {
            StreamOpen.Failed
        }
    }
    if (Looper.myLooper() == Looper.getMainLooper()) return run()
    val box = AtomicReference<StreamOpen>(StreamOpen.Failed)
    val latch = CountDownLatch(1)
    Handler(Looper.getMainLooper()).post {
        box.set(run())
        latch.countDown()
    }
    latch.await(2, TimeUnit.SECONDS)
    return box.get()
}

private fun ResolveInfo.realPlayer(): Boolean {
    val packageName = activityInfo.packageName
    if (packageName.endsWith("frameworkpackagestubs")) return false
    val name = activityInfo.name
    return !name.endsWith("Stub") && "Stub$" !in name
}

private fun android.content.Context.playerIntent(
    player: StreamPlayer,
    url: String,
    mime: String,
    title: String,
): Intent = Intent(Intent.ACTION_VIEW).apply {
    component = ComponentName(player.packageName, player.activity)
    setDataAndType(Uri.parse(url), mime)
    addCategory(Intent.CATEGORY_DEFAULT)
    putExtra("title", title)
    putExtra(Intent.EXTRA_TITLE, title)
}

private fun android.content.Context.streamPlayers(url: String, mime: String): List<StreamPlayer> {
    val uri = Uri.parse(url)
    val pm = packageManager
    val flags = PackageManager.MATCH_DEFAULT_ONLY
    fun resolve(intent: Intent): List<ResolveInfo> =
        runCatching { pm.queryIntentActivities(intent, flags) }.getOrDefault(emptyList())
    fun typed(type: String) = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, type)
        addCategory(Intent.CATEGORY_DEFAULT)
    }
    val specificTypes = buildList {
        add(mime)
        if (mime == "application/vnd.apple.mpegurl" || mime == "application/x-mpegURL") {
            add("application/vnd.apple.mpegurl")
            add("application/x-mpegURL")
        }
    }
    val specific = specificTypes.flatMap { resolve(typed(it)) }
    val video = resolve(typed("video/*"))
    val loose = resolve(Intent(Intent.ACTION_VIEW, uri).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    val browsers = resolve(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        },
    ).map { it.activityInfo.packageName }.toSet()
    val videoPackages = (specific + video).map { it.activityInfo.packageName }.toSet()
    val ranked = LinkedHashMap<ComponentName, ResolveInfo>()
    (specific + video + loose).forEach { info ->
        val packageName = info.activityInfo.packageName
        if (packageName == this.packageName) return@forEach
        if (!info.realPlayer()) return@forEach
        if (packageName in browsers && packageName !in videoPackages) return@forEach
        ranked.putIfAbsent(ComponentName(packageName, info.activityInfo.name), info)
    }
    val byPackage = LinkedHashMap<String, StreamPlayer>()
    ranked.forEach { (name, info) ->
        val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: name.packageName
        byPackage.putIfAbsent(
            name.packageName,
            StreamPlayer(name.packageName, name.className, label),
        )
    }
    return byPackage.values.toList()
}
