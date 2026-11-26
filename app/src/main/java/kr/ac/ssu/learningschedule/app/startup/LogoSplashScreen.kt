package kr.ac.ssu.learningschedule.app.startup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import kr.ac.ssu.learningschedule.R

/** Content mounts immediately, so session restoration is not postponed by the visual introduction. */
@Composable
internal fun StartupSplashHost(visible: Boolean, onFinished: () -> Unit, playAnimation: Boolean = true, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (visible) Modifier.clearAndSetSemantics {} else Modifier)) { content() }
        if (visible) LogoSplashScreen(onFinished, playAnimation)
    }
    BackHandler(enabled = visible, onBack = onFinished)
}

@Composable
internal fun LogoSplashScreen(onFinished: () -> Unit, playAnimation: Boolean = true) {
    val sweep = remember { Animatable(-0.5f) }
    val opacity = remember { Animatable(1f) }
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(playAnimation) {
        if (!playAnimation) return@LaunchedEffect
        sweep.animateTo(1.5f, tween(durationMillis = 760, delayMillis = 140, easing = LinearEasing))
        opacity.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
        finish()
    }
    Surface(
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value }
            .testTag("startup_splash")
            .semantics { contentDescription = "숭실 학습 일정 시작 화면" }
            .clickable(remember { MutableInteractionSource() }, indication = null,
                onClickLabel = "시작 화면 건너뛰기", onClick = finish),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.app_logo_mark),
                contentDescription = null,
                modifier = Modifier.width(288.dp).aspectRatio(1f)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val center = size.width * sweep.value
                        val band = size.width * 0.2f
                        drawRect(
                            brush = Brush.linearGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.12f),
                                    Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.12f), Color.Transparent),
                                start = Offset(center - band, size.height),
                                end = Offset(center + band, 0f),
                            ),
                            blendMode = BlendMode.SrcAtop,
                        )
                    },
            )
        }
    }
}
