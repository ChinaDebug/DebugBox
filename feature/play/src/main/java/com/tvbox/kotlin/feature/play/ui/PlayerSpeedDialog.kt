package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.component.PolarisThinSlider
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogInitialFocus
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 竖屏倍速滑块弹层（Compose 版）。
 * 调节即时生效；拖动期间暂停控制栏自动隐藏，松手恢复。
 * 尺寸：宽度 85% 屏宽，滑块高度 vs_50。
 */
class PlayerSpeedDialog(
    context: Context,
    private val host: PlayHost,
) : PolarisComposeDialog(context, scrimAlpha = 0.3f) {

    private val options = PlayViewModel.SPEED_OPTIONS
    private var speedIndex by mutableIntStateOf(
        options.indexOfFirst { it >= host.viewModel.speed.value }.takeIf { it >= 0 } ?: 0
    )

    init {
        setDialogContent {
            val cardWidth = (LocalConfiguration.current.screenWidthDp * 0.85f).dp
            val sliderFocus = remember { FocusRequester() }
            PolarisDialogInitialFocus(sliderFocus)
            PolarisDialogCard(maxWidth = cardWidth, contentPadding = polarisVs(30)) {
                Text(
                    text = stringResource(uiR.string.player_speed),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(10)))
                Text(
                    text = speedLabel(options[speedIndex]),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(6)))
                PolarisThinSlider(
                    value = speedIndex.toFloat(),
                    valueRange = 0f..options.lastIndex.toFloat(),
                    onValueChange = { applyIndex(it.roundToInt()) },
                    steps = (options.lastIndex - 1).coerceAtLeast(0),
                    onDragStateChanged = { dragging ->
                        if (dragging) host.controller.pauseAutoHide()
                        else host.controller.resumeAutoHide()
                    },
                    height = polarisVs(64),
                    modifier = Modifier.fillMaxWidth().focusRequester(sliderFocus),
                )
            }
        }
    }

    private fun applyIndex(index: Int) {
        val safe = index.coerceIn(0, options.lastIndex)
        if (safe == speedIndex) return
        speedIndex = safe
        val speed = options[safe]
        host.viewModel.switchSpeed(speed)
        host.controller.setSpeedText(speed)
    }

    private fun speedLabel(speed: Float): String =
        String.format(Locale.getDefault(), "x%.2f", speed)
}
