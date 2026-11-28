package com.example.movie.presentation.detail

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.movie.R
import com.example.movie.presentation.tv.LocalTelevision
import com.example.movie.presentation.tv.tvRing
import kotlinx.coroutines.delay
import com.example.movie.data.player.WatchCodec
import com.example.movie.data.player.WatchEpisode
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import com.example.movie.data.player.audioCodeIndex
import com.example.movie.data.player.audioTrackLabel
import com.example.movie.data.player.namedTrackLabel
import com.example.movie.data.player.videoTrackLabel

internal fun PictureMode.stored(): String = name.lowercase()

internal fun String.toPictureMode(): PictureMode = when (this) {
    "zoom" -> PictureMode.Zoom
    "fill" -> PictureMode.Fill
    "bars" -> PictureMode.Bars
    else -> PictureMode.Fit
}

internal enum class PictureMode(val resizeMode: Int, val label: Int) {
    Fit(AspectRatioFrameLayout.RESIZE_MODE_FIT, R.string.player_fit),
    Zoom(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, R.string.player_zoom),
    Bars(AspectRatioFrameLayout.RESIZE_MODE_FIT, R.string.player_bars),
    Fill(AspectRatioFrameLayout.RESIZE_MODE_FILL, R.string.player_fill),
}

internal enum class PlayerPage { Root, Quality, Codec, Audio, Episodes, Subtitles, Speed, Scale, Delay, Brightness }

internal fun WatchManifest.codecLabel(): Int = when {
    kind == WatchKind.Hls -> R.string.player_codec_hls
    codec == WatchCodec.Av1 -> R.string.player_codec_av1
    codec == WatchCodec.Vp9 -> R.string.player_codec_vp9
    else -> R.string.player_codec_dash
}

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private val delays = listOf(
    -500_000L to R.string.player_sound_early_500,
    -100_000L to R.string.player_sound_early_100,
    0L to R.string.player_delay_zero,
    100_000L to R.string.player_sound_late_100,
    500_000L to R.string.player_sound_late_500,
)

private data class TrackRow(val group: Tracks.Group, val index: Int, val label: String)

internal class TvMenuPad {
    var up: () -> Unit = {}
    var down: () -> Unit = {}
    var ok: () -> Unit = {}
    var back: () -> Unit = {}
}

internal val LocalTvMenuPad = staticCompositionLocalOf { TvMenuPad() }

private class MenuGrab(val requester: FocusRequester) {
    var taken: Boolean = false
}

private val LocalMenuGrab = staticCompositionLocalOf<MenuGrab?> { null }

@Composable
private fun Modifier.menuTarget(): Modifier {
    val grab = LocalMenuGrab.current
    val claim = remember(grab) {
        grab?.takeUnless { it.taken }?.also { it.taken = true }
    }
    return this
        .then(if (claim != null) Modifier.focusRequester(claim.requester) else Modifier)
        .tvRing()
}

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerMenu(
    player: ExoPlayer,
    tracks: Tracks,
    page: PlayerPage,
    picture: PictureMode,
    episodes: List<WatchEpisode>,
    selectedEpisode: WatchEpisode?,
    delayUs: Long,
    brightness: Float?,
    autoNext: Boolean,
    underCamera: Boolean,
    showLogo: Boolean,
    hdr: Boolean,
    qualityPinned: Boolean,
    audioNames: List<String>,
    audioOrder: List<Int>,
    manifests: List<WatchManifest>,
    selectedManifest: String,
    autoCodec: Boolean,
    onManifest: (WatchManifest) -> Unit,
    onAutoCodec: () -> Unit,
    onPage: (PlayerPage) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onSpeed: (Float) -> Unit,
    onPicture: (PictureMode) -> Unit,
    onEpisode: (WatchEpisode) -> Unit,
    onAudio: (Tracks.Group, Int) -> Unit,
    onDelay: (Long) -> Unit,
    onBrightness: (Float?) -> Unit,
    onAutoNext: (Boolean) -> Unit,
    onUnderCamera: (Boolean) -> Unit,
    onShowLogo: (Boolean) -> Unit,
    onHdr: (Boolean) -> Unit,
    onVideoPinned: (Boolean) -> Unit,
) {
    val video = remember(tracks) { rows(tracks, C.TRACK_TYPE_VIDEO) }
    val audio = remember(tracks, audioNames, audioOrder) {
        rows(tracks, C.TRACK_TYPE_AUDIO, audioNames, audioOrder)
    }
    val text = remember(tracks) { rows(tracks, C.TRACK_TYPE_TEXT) }
    val title = when (page) {
        PlayerPage.Root -> stringResource(R.string.player_menu)
        PlayerPage.Quality -> stringResource(R.string.player_quality)
        PlayerPage.Codec -> stringResource(R.string.player_codec)
        PlayerPage.Audio -> stringResource(R.string.player_audio)
        PlayerPage.Episodes -> stringResource(R.string.player_episodes)
        PlayerPage.Subtitles -> stringResource(R.string.player_subtitles)
        PlayerPage.Speed -> stringResource(R.string.player_speed)
        PlayerPage.Scale -> stringResource(R.string.player_picture)
        PlayerPage.Delay -> stringResource(R.string.player_delay)
        PlayerPage.Brightness -> stringResource(R.string.player_brightness)
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xEE111C22))
            .padding(top = 8.dp, bottom = 12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
            MenuIcon(
                icon = R.drawable.ic_player_back,
                description = stringResource(R.string.player_back),
                modifier = Modifier.align(Alignment.CenterStart),
                onClick = onBack,
            )
            Text(
                text = title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 56.dp),
            )
            MenuIcon(
                icon = R.drawable.ic_player_close,
                description = stringResource(R.string.player_close),
                modifier = Modifier.align(Alignment.CenterEnd),
                onClick = onClose,
            )
        }
        val television = LocalTelevision.current
        val entries = menuRows(
            player = player,
            page = page,
            picture = picture,
            episodes = episodes,
            selectedEpisode = selectedEpisode,
            delayUs = delayUs,
            brightness = brightness,
            autoNext = autoNext,
            underCamera = underCamera,
            showLogo = showLogo,
            hdr = hdr,
            qualityPinned = qualityPinned,
            manifests = manifests,
            selectedManifest = selectedManifest,
            autoCodec = autoCodec,
            video = video,
            audio = audio,
            text = text,
            onManifest = onManifest,
            onAutoCodec = onAutoCodec,
            onPage = onPage,
            onClose = onClose,
            onSpeed = onSpeed,
            onPicture = onPicture,
            onEpisode = onEpisode,
            onAudio = onAudio,
            onDelay = onDelay,
            onBrightness = onBrightness,
            onAutoNext = onAutoNext,
            onUnderCamera = onUnderCamera,
            onShowLogo = onShowLogo,
            onHdr = onHdr,
            onVideoPinned = onVideoPinned,
        )
        var index by remember(page) { mutableIntStateOf(0) }
        val shown = index.coerceIn(0, entries.lastIndex.coerceAtLeast(0))
        val scroll = rememberScrollState()
        val density = LocalDensity.current
        LaunchedEffect(shown) {
            val y = with(density) { (shown * 52).dp.roundToPx() }
            scroll.animateScrollTo(y.coerceAtMost(scroll.maxValue))
        }
        val menuPad = LocalTvMenuPad.current
        SideEffect {
            menuPad.up = { index = (shown - 1).coerceAtLeast(0) }
            menuPad.down = { index = (shown + 1).coerceAtMost(entries.lastIndex.coerceAtLeast(0)) }
            menuPad.ok = { entries.getOrNull(shown)?.onClick?.invoke() }
            menuPad.back = onBack
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scroll),
        ) {
            if (entries.isEmpty()) Missing()
            entries.forEachIndexed { i, entry ->
                MenuLine(entry, lit = television && i == shown)
            }
            if (page == PlayerPage.Brightness) {
                Slider(
                    value = brightness ?: 0.5f,
                    onValueChange = onBrightness,
                    modifier = Modifier.padding(horizontal = 20.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    ),
                )
            }
        }
    }
}

private class MenuRow(
    val label: String,
    val value: String? = null,
    val checked: Boolean = false,
    val chevron: Boolean = false,
    val onClick: () -> Unit,
)

@OptIn(UnstableApi::class)
@Composable
private fun menuRows(
    player: ExoPlayer,
    page: PlayerPage,
    picture: PictureMode,
    episodes: List<WatchEpisode>,
    selectedEpisode: WatchEpisode?,
    delayUs: Long,
    brightness: Float?,
    autoNext: Boolean,
    underCamera: Boolean,
    showLogo: Boolean,
    hdr: Boolean,
    qualityPinned: Boolean,
    manifests: List<WatchManifest>,
    selectedManifest: String,
    autoCodec: Boolean,
    video: List<TrackRow>,
    audio: List<TrackRow>,
    text: List<TrackRow>,
    onManifest: (WatchManifest) -> Unit,
    onAutoCodec: () -> Unit,
    onPage: (PlayerPage) -> Unit,
    onClose: () -> Unit,
    onSpeed: (Float) -> Unit,
    onPicture: (PictureMode) -> Unit,
    onEpisode: (WatchEpisode) -> Unit,
    onAudio: (Tracks.Group, Int) -> Unit,
    onDelay: (Long) -> Unit,
    onBrightness: (Float?) -> Unit,
    onAutoNext: (Boolean) -> Unit,
    onUnderCamera: (Boolean) -> Unit,
    onShowLogo: (Boolean) -> Unit,
    onHdr: (Boolean) -> Unit,
    onVideoPinned: (Boolean) -> Unit,
): List<MenuRow> {
    val on = stringResource(R.string.player_on)
    val off = stringResource(R.string.player_off)
    return when (page) {
        PlayerPage.Root -> buildList {
            val playingCodec = manifests.firstOrNull { it.url == selectedManifest }
            if (manifests.size > 1 && playingCodec != null) {
                val codecValue = if (autoCodec) {
                    stringResource(R.string.player_codec_auto)
                } else {
                    stringResource(playingCodec.codecLabel())
                }
                add(MenuRow(stringResource(R.string.player_codec), codecValue, chevron = true) {
                    onPage(PlayerPage.Codec)
                })
            }
            add(MenuRow(stringResource(R.string.player_speed), speedLabel(player.playbackParameters.speed), chevron = true) {
                onPage(PlayerPage.Speed)
            })
            add(MenuRow(stringResource(R.string.player_picture), stringResource(picture.label), chevron = true) {
                onPage(PlayerPage.Scale)
            })
            add(MenuRow(stringResource(R.string.player_hdr), if (hdr) on else off) { onHdr(!hdr) })
            add(MenuRow(stringResource(R.string.player_delay), stringResource(delayLabel(delayUs)), chevron = true) {
                onPage(PlayerPage.Delay)
            })
            val bright = if (brightness == null) {
                stringResource(R.string.player_brightness_system)
            } else {
                "${(brightness * 100).toInt()}%"
            }
            add(MenuRow(stringResource(R.string.player_brightness), bright, chevron = true) {
                onPage(PlayerPage.Brightness)
            })
            add(MenuRow(stringResource(R.string.player_under_camera), if (underCamera) on else off) {
                onUnderCamera(!underCamera)
            })
            add(MenuRow(stringResource(R.string.player_logo), if (showLogo) on else off) { onShowLogo(!showLogo) })
            if (episodes.size > 1) {
                add(MenuRow(stringResource(R.string.player_auto_next), if (autoNext) on else off) {
                    onAutoNext(!autoNext)
                })
            }
        }
        PlayerPage.Quality -> buildList {
            add(MenuRow(stringResource(R.string.player_quality_auto), checked = !qualityPinned) {
                onVideoPinned(false)
                player.selectTrack(C.TRACK_TYPE_VIDEO, null, null)
                onClose()
            })
            video.forEach { row ->
                add(MenuRow(row.label, checked = qualityPinned && overrideIndex(player, row.group) == row.index) {
                    onVideoPinned(true)
                    player.selectTrack(C.TRACK_TYPE_VIDEO, row.group, row.index)
                    onClose()
                })
            }
        }
        PlayerPage.Codec -> {
            val playing = manifests.firstOrNull { it.url == selectedManifest }
            buildList {
                add(MenuRow(stringResource(R.string.player_codec_auto), checked = autoCodec) {
                    onAutoCodec()
                    onClose()
                })
                manifests.distinctBy { it.codec to it.kind }.forEach { manifest ->
                    add(MenuRow(
                        stringResource(manifest.codecLabel()),
                        checked = !autoCodec && playing?.codec == manifest.codec && playing.kind == manifest.kind,
                    ) {
                        onManifest(manifest)
                        onClose()
                    })
                }
            }
        }
        PlayerPage.Audio -> audio.map { row ->
            MenuRow(row.label, checked = row.group.isTrackSelected(row.index)) {
                onAudio(row.group, row.index)
                onClose()
            }
        }
        PlayerPage.Episodes -> episodes.map { item ->
            MenuRow(
                stringResource(R.string.player_episode, item.season, item.episode),
                checked = item.season == selectedEpisode?.season && item.episode == selectedEpisode.episode,
            ) {
                onEpisode(item)
                onClose()
            }
        }
        PlayerPage.Subtitles -> {
            val subsOff = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
            buildList {
                add(MenuRow(
                    stringResource(R.string.player_subtitles_off),
                    checked = subsOff || text.none { it.group.isTrackSelected(it.index) },
                ) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .build()
                    onClose()
                })
                text.forEach { row ->
                    add(MenuRow(row.label, checked = !subsOff && row.group.isTrackSelected(row.index)) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(row.group.mediaTrackGroup, listOf(row.index)))
                            .build()
                        onClose()
                    })
                }
            }
        }
        PlayerPage.Speed -> speeds.map { speed ->
            val label = if (speed == 1f) stringResource(R.string.player_speed_normal) else "${speed}×"
            MenuRow(label, checked = player.playbackParameters.speed == speed) {
                onSpeed(speed)
                onClose()
            }
        }
        PlayerPage.Scale -> PictureMode.entries.map { mode ->
            MenuRow(stringResource(mode.label), checked = picture == mode) {
                onPicture(mode)
                onClose()
            }
        }
        PlayerPage.Delay -> delays.map { (us, label) ->
            MenuRow(stringResource(label), checked = delayUs == us) {
                onDelay(us)
                onClose()
            }
        }
        PlayerPage.Brightness -> listOf(
            MenuRow(stringResource(R.string.player_brightness_system), checked = brightness == null) {
                onBrightness(null)
            },
        )
    }
}

@Composable
private fun MenuLine(entry: MenuRow, lit: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(if (lit) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = entry.onClick,
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = entry.label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (entry.value != null) {
            Text(text = entry.value, color = Color(0xFFB0B0B0), fontSize = 14.sp)
        }
        if (entry.checked) {
            Icon(
                painter = painterResource(R.drawable.ic_player_check),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
        if (entry.chevron) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = painterResource(R.drawable.ic_player_next),
                contentDescription = null,
                tint = Color(0xFFB0B0B0),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun speedLabel(speed: Float): String =
    if (speed == 1f) stringResource(R.string.player_speed_normal) else "${speed}×"

private fun delayLabel(delayUs: Long): Int = delays.firstOrNull { it.first == delayUs }?.second ?: R.string.player_delay_zero

@OptIn(UnstableApi::class)
private fun ExoPlayer.selectTrack(type: Int, group: Tracks.Group?, index: Int?) {
    val builder = trackSelectionParameters.buildUpon().clearOverridesOfType(type)
    if (group != null && index != null) {
        builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(index)))
    }
    trackSelectionParameters = builder.build()
}

@OptIn(UnstableApi::class)
private fun overrideIndex(player: ExoPlayer, group: Tracks.Group?): Int? {
    if (group == null) return null
    return player.trackSelectionParameters.overrides[group.mediaTrackGroup]?.trackIndices?.firstOrNull()
}

@OptIn(UnstableApi::class)
private fun rows(
    tracks: Tracks,
    type: Int,
    audioNames: List<String> = emptyList(),
    audioOrder: List<Int> = emptyList(),
): List<TrackRow> {
    val rows = ArrayList<TrackRow>()
    tracks.groups.forEach { group ->
        if (group.type != type) return@forEach
        for (index in 0 until group.length) {
            val playable = if (type == C.TRACK_TYPE_VIDEO) {
                group.isTrackSupported(index, true)
            } else {
                group.isTrackSupported(index)
            }
            if (!playable) continue
            val format = group.getTrackFormat(index)
            val label = when (type) {
                C.TRACK_TYPE_VIDEO -> videoTrackLabel(format.height, format.bitrate)
                C.TRACK_TYPE_AUDIO -> audioTrackLabel(format.label, format.language, rows.size, audioNames)
                else -> namedTrackLabel(format.label, format.language, rows.size)
            }
            rows += TrackRow(group, index, label)
        }
    }
    if (type == C.TRACK_TYPE_VIDEO) {
        val unique = LinkedHashMap<Int, TrackRow>()
        rows.forEach { row ->
            val height = row.group.getTrackFormat(row.index).height
            val previous = unique[height]
            if (previous == null || row.group.isTrackSelected(row.index)) unique[height] = row
        }
        return unique.values.sortedByDescending { it.group.getTrackFormat(it.index).height }
    }
    if (type != C.TRACK_TYPE_AUDIO) return rows
    val unique = LinkedHashMap<String, TrackRow>()
    rows.forEach { row ->
        val previous = unique[row.label]
        if (previous == null || row.group.isTrackSelected(row.index)) unique[row.label] = row
    }
    return unique.values.sortedBy { row ->
        val format = row.group.getTrackFormat(row.index)
        val code = audioCodeIndex(format.label) ?: audioCodeIndex(format.language)
        val position = code?.let { audioOrder.indexOf(it) } ?: -1
        if (position >= 0) position else code ?: Int.MAX_VALUE
    }
}

internal data class TrackCaption(val quality: String?, val audio: String?, val subtitles: String?)

@OptIn(UnstableApi::class)
internal fun trackCaption(
    player: ExoPlayer,
    tracks: Tracks,
    audioNames: List<String>,
    audioOrder: List<Int>,
    qualityPinned: Boolean = false,
): TrackCaption {
    val video = rows(tracks, C.TRACK_TYPE_VIDEO)
    val quality = if (qualityPinned) {
        video.firstOrNull { overrideIndex(player, it.group) == it.index }?.label
    } else {
        null
    }
    val audio = rows(tracks, C.TRACK_TYPE_AUDIO, audioNames, audioOrder)
        .firstOrNull { it.group.isTrackSelected(it.index) }
        ?.label
    val subsOff = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
    val subtitles = if (subsOff) {
        null
    } else {
        rows(tracks, C.TRACK_TYPE_TEXT).firstOrNull { it.group.isTrackSelected(it.index) }?.label
    }
    return TrackCaption(quality, audio, subtitles)
}

@Composable
private fun Missing() {
    Text(
        text = stringResource(R.string.player_unavailable),
        color = Color(0xFF8E8E93),
        fontSize = 16.sp,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
    )
}

@Composable
private fun NavRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .menuTarget()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(text = value, color = Color(0xFFB0B0B0), fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        Icon(
            painter = painterResource(R.drawable.ic_player_next),
            contentDescription = null,
            tint = Color(0xFFB0B0B0),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .menuTarget()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_player_check),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun MenuIcon(icon: Int, description: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .padding(horizontal = 8.dp)
            .size(44.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .tvRing(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}
