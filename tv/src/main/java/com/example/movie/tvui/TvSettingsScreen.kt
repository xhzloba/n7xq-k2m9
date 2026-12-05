package com.example.movie.tvui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.movie.R
import com.example.movie.presentation.settings.LocalUserSettings
import com.example.movie.ui.theme.CinemaMuted
import com.example.movie.ui.theme.PosterShape
import kotlinx.coroutines.delay

@Composable
internal fun TvSettingsScreen(
    menuFocused: Boolean,
    posterTarget: TvPosterTarget,
    onReachMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvPlateOpen()
    val repository = LocalUserSettings.current
    val settings by repository.settings.collectAsStateWithLifecycle()
    val plexFocus = remember { FocusRequester() }
    val framesFocus = remember { FocusRequester() }
    val originalFocus = remember { FocusRequester() }
    val blurFocus = remember { FocusRequester() }
    val logoFocus = remember { FocusRequester() }
    val dreamFocus = remember { FocusRequester() }
    val rows = remember(plexFocus, framesFocus, originalFocus, blurFocus, logoFocus, dreamFocus) {
        listOf(plexFocus, framesFocus, originalFocus, blurFocus, logoFocus, dreamFocus)
    }
    val context = LocalContext.current
    val dreamSupported = remember { TvDreamSwitch.supported() }
    var dreamOn by remember { mutableStateOf(dreamSupported && TvDreamSwitch.enabled(context)) }
    var focusedRow by remember { mutableIntStateOf(0) }
    SideEffect {
        val current = rows[focusedRow.coerceIn(0, rows.lastIndex)]
        posterTarget.requester = current
        posterTarget.poster = current
    }
    LaunchedEffect(menuFocused) {
        if (menuFocused) return@LaunchedEffect
        val target = rows[focusedRow.coerceIn(0, rows.lastIndex)]
        repeat(12) {
            if (runCatching { target.requestFocus() }.getOrNull() == true) return@LaunchedEffect
            delay(40)
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .padding(top = 22.dp, end = 22.dp, bottom = 22.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            Modifier
                .width(320.dp)
                .fillMaxHeight()
                .border(1.dp, Color.White.copy(alpha = 0.16f), PosterShape)
                .clip(PosterShape)
                .background(Color(0xFF0C0C0C))
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.nav_settings),
                color = Color.White,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            TvToggleRow(
                title = stringResource(R.string.settings_plex_backdrop),
                hint = stringResource(R.string.settings_plex_backdrop_hint),
                checked = settings.plexBackdrop,
                onChecked = repository::setPlexBackdrop,
                rowFocus = plexFocus,
                above = null,
                below = framesFocus,
                enabled = !menuFocused,
                onFocused = { focusedRow = 0 },
                onReachMenu = onReachMenu,
            )
            TvToggleRow(
                title = stringResource(R.string.settings_tv_auto_frames),
                hint = stringResource(R.string.settings_tv_auto_frames_hint),
                checked = settings.tvAutoFrames,
                onChecked = repository::setTvAutoFrames,
                rowFocus = framesFocus,
                above = plexFocus,
                below = originalFocus,
                enabled = !menuFocused,
                onFocused = { focusedRow = 1 },
                onReachMenu = onReachMenu,
            )
            TvToggleRow(
                title = stringResource(R.string.settings_tv_original_frames),
                hint = stringResource(R.string.settings_tv_original_frames_hint),
                checked = settings.tvOriginalFrames,
                onChecked = repository::setTvOriginalFrames,
                rowFocus = originalFocus,
                above = framesFocus,
                below = blurFocus,
                enabled = !menuFocused,
                onFocused = { focusedRow = 2 },
                onReachMenu = onReachMenu,
            )
            TvToggleRow(
                title = stringResource(R.string.settings_tv_all_ultrablur),
                hint = stringResource(R.string.settings_tv_all_ultrablur_hint),
                checked = settings.tvAllUltraBlur,
                onChecked = repository::setTvAllUltraBlur,
                rowFocus = blurFocus,
                above = originalFocus,
                below = logoFocus,
                enabled = !menuFocused,
                onFocused = { focusedRow = 3 },
                onReachMenu = onReachMenu,
            )
            TvToggleRow(
                title = stringResource(R.string.settings_player_logo),
                hint = stringResource(R.string.settings_player_logo_hint),
                checked = settings.playerLogo,
                onChecked = repository::setPlayerLogo,
                rowFocus = logoFocus,
                above = blurFocus,
                below = dreamFocus,
                enabled = !menuFocused,
                onFocused = { focusedRow = 4 },
                onReachMenu = onReachMenu,
            )
            TvToggleRow(
                title = stringResource(R.string.settings_tv_dream),
                hint = stringResource(
                    if (dreamSupported) R.string.settings_tv_dream_hint else R.string.settings_tv_dream_unsupported,
                ),
                checked = dreamOn,
                onChecked = { on ->
                    if (dreamSupported && TvDreamSwitch.set(context, on)) dreamOn = on
                },
                rowFocus = dreamFocus,
                above = logoFocus,
                below = null,
                enabled = !menuFocused,
                onFocused = { focusedRow = 5 },
                onReachMenu = onReachMenu,
            )
        }
    }
}

@Composable
private fun TvToggleRow(
    title: String,
    hint: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    rowFocus: FocusRequester,
    above: FocusRequester?,
    below: FocusRequester?,
    enabled: Boolean,
    onFocused: () -> Unit,
    onReachMenu: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(rowFocus)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (!focused || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val repeat = native.repeatCount > 0 || native.isLongPress
                val enter = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                when (event.key) {
                    Key.DirectionLeft -> {
                        if (!repeat) onReachMenu()
                        true
                    }
                    Key.DirectionUp -> {
                        above?.let { runCatching { it.requestFocus() } }
                        true
                    }
                    Key.DirectionDown -> {
                        below?.let { runCatching { it.requestFocus() } }
                        true
                    }
                    else -> {
                        if (!enter) return@onPreviewKeyEvent false
                        if (!repeat) onChecked(!checked)
                        true
                    }
                }
            }
            .focusProperties {
                canFocus = enabled
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
                up = above ?: FocusRequester.Cancel
                down = below ?: FocusRequester.Cancel
            }
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onChecked(!checked) },
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = hint,
                color = CinemaMuted,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TvSwitch(checked)
    }
}

@Composable
private fun TvSwitch(checked: Boolean) {
    val travel by animateDpAsState(
        targetValue = if (checked) 14.dp else 0.dp,
        animationSpec = spring(dampingRatio = 1f, stiffness = 500f),
        label = "switch",
    )
    Box(
        modifier = Modifier
            .width(32.dp)
            .height(18.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (checked) Color.White else Color(0xFF2C2C30))
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = travel)
                .size(14.dp)
                .clip(CircleShape)
                .background(if (checked) Color.Black else Color(0xFF8A8A90)),
        )
    }
}
