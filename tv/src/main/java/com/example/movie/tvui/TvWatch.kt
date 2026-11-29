package com.example.movie.tvui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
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
import androidx.core.content.ContextCompat
import com.example.movie.R
import com.example.movie.data.cast.CastProxy
import com.example.movie.data.player.WatchCodec
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import com.example.movie.data.player.fetchLiftWatch
import com.example.movie.data.player.playlistHeights
import com.example.movie.di.LocalAppContainer
import com.example.movie.presentation.detail.codecLabel
import com.example.movie.presentation.detail.resumeWatchUrl
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class TvWatchAction(
    val open: Boolean,
    val onOpen: () -> Unit,
)

@Composable
internal fun TvWatchPlate(
    movieId: String,
    title: String,
    year: Int?,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val failedText = stringResource(R.string.tv_watch_error)
    val noPlayer = stringResource(R.string.tv_watch_no_player)
    val chooserTitle = stringResource(R.string.tv_watch_open)
    var loading by remember(movieId) { mutableStateOf(true) }
    var failed by remember(movieId) { mutableStateOf(false) }
    var pageUrl by remember(movieId) { mutableStateOf<String?>(null) }
    var items by remember(movieId) { mutableStateOf<List<WatchManifest>>(emptyList()) }
    var pickedUrl by remember(movieId) { mutableStateOf<String?>(null) }
    var voices by remember(movieId) { mutableStateOf<List<String>>(emptyList()) }
    var voiceOrder by remember(movieId) { mutableStateOf<List<Int>>(emptyList()) }
    var voice by remember(movieId) { mutableIntStateOf(0) }
    var note by remember(movieId) { mutableStateOf<String?>(null) }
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
    BackHandler(onBack = ::close)
    DisposableEffect(movieId) {
        onDispose {
            if (userClose[0]) TvStreamBridge.shutdown(context)
        }
    }
    LaunchedEffect(movieId) {
        loading = true
        failed = false
        note = null
        val franchise = runCatching { container.loadFranchise(movieId, title, year) }.getOrNull()
        val id = franchise?.watchId
        if (id == null) {
            failed = true
            loading = false
            return@LaunchedEffect
        }
        val page = resumeWatchUrl(id, null, null)
        val playback = withContext(Dispatchers.IO) { runCatching { fetchLiftWatch(page) }.getOrNull() }
        val manifests = playback?.stream?.manifests.orEmpty()
        if (manifests.isEmpty()) {
            failed = true
            loading = false
            return@LaunchedEffect
        }
        pageUrl = page
        items = manifests
        voices = playback?.stream?.audioNames.orEmpty()
        voiceOrder = playback?.stream?.audioOrder.orEmpty()
        voice = 0
        pickedUrl = manifests.preferExternal().url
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
        heights = withContext(Dispatchers.IO) { playlistHeights(url) }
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
        val first = codecRequesters.firstOrNull() ?: return@LaunchedEffect
        repeat(12) {
            if (runCatching { first.requestFocus() }.getOrNull() == true) {
                holding = false
                return@LaunchedEffect
            }
            delay(32)
        }
    }
    fun play() {
        if (!armed()) return
        val manifest = picked ?: return
        val page = pageUrl ?: return
        val pickedVoice = voice.coerceIn(0, (voices.size - 1).coerceAtLeast(0))
        note = when (
            TvStreamBridge.open(
                context,
                page,
                manifest,
                quality,
                voices.getOrNull(pickedVoice),
                voiceOrder.getOrNull(pickedVoice) ?: pickedVoice,
                title,
                chooserTitle,
            )
        ) {
            StreamOpen.Opened -> null
            StreamOpen.Missing -> noPlayer
            StreamOpen.Failed -> failedText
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
                .width(380.dp)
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
            when {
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

private fun heightLabel(height: Int): String = if (height >= 2160) "4K" else "${height}p"

private fun List<WatchManifest>.preferExternal(): WatchManifest =
    firstOrNull { it.kind == WatchKind.Hls }
        ?: firstOrNull { it.codec == WatchCodec.H264 }
        ?: first()

internal enum class StreamOpen { Opened, Missing, Failed }

internal object TvStreamBridge {
    private var proxy: CastProxy? = null
    private var relay = false

    fun open(
        context: android.content.Context,
        pageUrl: String,
        manifest: WatchManifest,
        height: Int?,
        audioName: String?,
        audioIndex: Int,
        title: String,
        chooserTitle: String,
    ): StreamOpen {
        val current = proxy ?: CastProxy(context.applicationContext, "127.0.0.1").also {
            it.start()
            proxy = it
        }
        current.referer = pageUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" }
        current.title = title
        current.kind = if (manifest.kind == WatchKind.Hls) "hls" else "dash"
        current.qualityHeight = height?.takeIf { it > 0 }
        current.audioName = audioName?.takeIf { it.isNotBlank() }
        current.audioIndex = audioIndex.coerceAtLeast(0)
        current.playlistUrl = manifest.url
        val local = current.localFor(manifest.url).substringBefore('?')
        val url = "$local?q=${height ?: 0}&a=${current.audioIndex}"
        val mime = if (manifest.kind == WatchKind.Hls) {
            "application/vnd.apple.mpegurl"
        } else {
            "application/dash+xml"
        }
        val launch = context.streamIntent(url, mime, chooserTitle)
        if (launch == null) {
            if (relay) shutdown(context) else {
                proxy?.stop()
                proxy = null
            }
            return StreamOpen.Missing
        }
        relay = true
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, TvRelayService::class.java).putExtra(TvRelayService.EXTRA_TITLE, title),
            )
        }
        return try {
            context.startActivity(launch)
            StreamOpen.Opened
        } catch (_: ActivityNotFoundException) {
            shutdown(context)
            StreamOpen.Missing
        } catch (_: RuntimeException) {
            shutdown(context)
            StreamOpen.Failed
        }
    }

    fun shutdown(context: android.content.Context) {
        proxy?.stop()
        proxy = null
        if (!relay) return
        relay = false
        runCatching { context.stopService(Intent(context, TvRelayService::class.java)) }
    }
}

private fun ResolveInfo.realPlayer(): Boolean {
    val packageName = activityInfo.packageName
    if (packageName.endsWith("frameworkpackagestubs")) return false
    val name = activityInfo.name
    return !name.endsWith("Stub") && "Stub$" !in name
}

private fun android.content.Context.streamIntent(url: String, mime: String, chooserTitle: String): Intent? {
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
        if (mime == "application/vnd.apple.mpegurl") add("application/x-mpegURL")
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
    if (ranked.isEmpty()) return null
    val launchType = if (specific.isNotEmpty()) mime else "video/*"
    val primary = typed(launchType).apply { putExtra(Intent.EXTRA_TITLE, chooserTitle) }
    if (ranked.size == 1) {
        primary.component = ranked.keys.first()
        return primary
    }
    val primaryNames = resolve(primary).map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }.toSet()
    val extras = ranked.keys
        .filter { it !in primaryNames }
        .map { name ->
            typed(launchType).apply {
                component = name
                putExtra(Intent.EXTRA_TITLE, chooserTitle)
            }
        }
        .toTypedArray()
    return Intent.createChooser(primary, chooserTitle).apply {
        if (extras.isNotEmpty()) putExtra(Intent.EXTRA_INITIAL_INTENTS, extras)
    }
}
