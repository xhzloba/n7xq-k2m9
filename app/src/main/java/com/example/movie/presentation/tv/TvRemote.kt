package com.example.movie.presentation.tv

import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

val LocalTelevision = staticCompositionLocalOf { false }

/** Телефонный плеер меняет ориентацию. На ТВ выключено. */
val LocalPlayerTurn = staticCompositionLocalOf { true }

@Composable
fun TelevisionProvider(content: @Composable () -> Unit) {
    val mode = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK
    val television = mode == Configuration.UI_MODE_TYPE_TELEVISION
    CompositionLocalProvider(
        LocalTelevision provides television,
        content = content,
    )
}

fun Modifier.dpadSkip(): Modifier = this

/** Кольцо фокуса пульта. На телефоне модификатор пустой. */
@Composable
fun Modifier.tvRing(): Modifier {
    if (!LocalTelevision.current) return this
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focused = it.isFocused }
        .border(
            width = if (focused) 3.dp else 0.dp,
            color = if (focused) Color(0xFF3DDCFF) else Color.Transparent,
            shape = RoundedCornerShape(14.dp),
        )
}

fun Modifier.tvWall(active: Boolean): Modifier = this

fun Modifier.remoteEntry(): Modifier = this

fun Modifier.tvRemoteRoot(): Modifier = this
