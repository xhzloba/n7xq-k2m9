package com.example.movie.tvui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.movie.BuildConfig
import com.example.movie.R
import com.example.movie.presentation.common.appBackground
import com.example.movie.ui.theme.CinemaMuted
import kotlin.math.min
import kotlin.math.roundToInt

private val LogoAspect = 915f / 203f
private val Enter = CubicBezierEasing(0.22f, 0.08f, 0.18f, 1f)

@Composable
internal fun TvSplash(ready: Boolean, onFinished: () -> Unit) {
    val enter = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, tween(420, easing = Enter))
    }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        veil.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
        onFinished()
    }
    BackHandler(enabled = true) {}
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = veil.value }
            .appBackground(),
        contentAlignment = Alignment.Center,
    ) {
        val mark = min(maxWidth.value * 0.34f, 380f).dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            TvSplashMark(enter = enter.value, width = mark)
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer { alpha = enter.value },
            )
        }
        Text(
            text = stringResource(R.string.settings_version_value, BuildConfig.VERSION_NAME),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 28.dp)
                .graphicsLayer { alpha = enter.value },
            color = CinemaMuted,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun TvSplashMark(enter: Float, width: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val logo = remember {
        val options = BitmapFactory.Options().apply { inScaled = false }
        BitmapFactory.decodeResource(context.resources, R.drawable.lumen_logo, options)?.asImageBitmap()
    } ?: return
    val slidePx = with(LocalDensity.current) { (width * 0.45f).toPx() }
    Canvas(
        modifier = Modifier
            .width(width)
            .aspectRatio(LogoAspect)
            .graphicsLayer {
                translationX = (1f - enter) * -slidePx
                alpha = (enter / 0.16f).coerceIn(0f, 1f)
            }
            .semantics { contentDescription = "Люмен" },
    ) {
        drawImage(
            image = logo,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.High,
        )
    }
}
