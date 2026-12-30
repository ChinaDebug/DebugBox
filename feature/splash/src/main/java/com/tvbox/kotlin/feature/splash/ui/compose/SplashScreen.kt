package com.tvbox.kotlin.feature.splash.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvbox.kotlin.core.design.component.PolarisBackground
import com.tvbox.kotlin.core.ui.R as uiR
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 启动页视觉：品牌微光 + 图标弹性入场 + 应用名逐字聚合。
 * 动画只做一次性入场，不做无限循环，避免低端盒子持续掉帧。
 */
@Composable
fun SplashScreen(appName: String) {
    PolarisBackground {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LogoBlock()
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                appName.forEachIndexed { index, char ->
                    AnimatedChar(char = char, index = index)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(uiR.string.splash_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LogoBlock() {
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(360)) }
        scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f))
    }
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), androidx.compose.ui.graphics.Color.Transparent),
                    )
                ),
        )
        Image(
            painter = painterResource(uiR.drawable.app_icon),
            contentDescription = null,
            modifier = Modifier
                .size(132.dp)
                .graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = scale.value
                    scaleY = scale.value
                },
        )
    }
}

@Composable
private fun AnimatedChar(char: Char, index: Int) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(char, index) {
        delay(220L + index * 45L)
        progress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
    }
    val value = progress.value
    Text(
        text = char.toString(),
        fontSize = 44.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.graphicsLayer {
            alpha = value
            translationY = (1f - value) * -46f
            scaleX = 0.6f + 0.4f * value
            scaleY = 0.6f + 0.4f * value
            rotationZ = (1f - value) * 18f
        },
    )
}
