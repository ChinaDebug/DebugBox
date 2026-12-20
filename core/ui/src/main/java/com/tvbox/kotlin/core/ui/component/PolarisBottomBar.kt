package com.tvbox.kotlin.core.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.ui.R as uiR
import androidx.compose.ui.res.stringResource

/**
 * 竖屏底部导航：悬浮液态玻璃胶囊。
 * 首页与设置页共用同一组件，选中项以主色图标 + 浅色玻璃底高亮。
 */
@Composable
fun PolarisBottomBar(
    selectedPage: String = "",
    historyChecking: Boolean = false,
    historyHasUpdate: Boolean = false,
    /** 首页按钮的焦点请求器：宿主从内嵌页返回首页时用它把焦点同步到「首页」 */
    homeFocusRequester: FocusRequester? = null,
    onHome: () -> Unit,
    onHistory: () -> Unit,
    onLive: () -> Unit,
    onCollect: () -> Unit,
    onDrive: () -> Unit,
    onSetting: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val barShape = RoundedCornerShape(29.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                // 宽度随按钮内容自适应，让整条导航收成一个悬浮胶囊而不是铺满屏幕
                .height(58.dp)
                .clip(barShape)
                // 悬浮在内容之上时需要稳定的胶囊底，否则亮色海报下玻璃几乎不可见
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), barShape)
                .polarisGlass(barShape, alpha = 0.10f, borderAlpha = 0.22f)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomNavItem(
                PolarisIcons.Home,
                stringResource(uiR.string.act_home),
                // 首页时 selectedPage 为空串，需要一并视为首页选中
                selectedPage.isEmpty() || selectedPage == "home",
                onHome,
                focusRequester = homeFocusRequester,
            )
            val spin = rememberInfiniteTransition(label = "bottom_history_check")
            val checkAngle by spin.animateFloat(
                initialValue = 0f,
                // 逆时针旋转
                targetValue = -360f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "bottom_history_angle",
            )
            BottomNavItem(
                PolarisIcons.History,
                stringResource(uiR.string.hm_hist),
                selectedPage == "history",
                onHistory,
                iconRotation = if (historyChecking) checkAngle else 0f,
                showDot = historyHasUpdate,
            )
            BottomNavItem(
                PolarisIcons.Live,
                stringResource(uiR.string.hm_live),
                selectedPage == "live",
                onLive,
            )
            BottomNavItem(
                PolarisIcons.Heart,
                stringResource(uiR.string.hm_fav),
                selectedPage == "collect",
                onCollect,
            )
            BottomNavItem(
                PolarisIcons.Cloud,
                stringResource(uiR.string.hm_file),
                selectedPage == "drive",
                onDrive,
            )
            BottomNavItem(
                PolarisIcons.SettingsGear,
                stringResource(uiR.string.hm_setting),
                selectedPage == "setting",
                onSetting,
            )
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    iconRotation: Float = 0f,
    showDot: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    // 外层不裁剪，小红点可贴在按钮右上角
    Box {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 42.dp)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                    shape,
                )
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .polarisFocus(shape = shape, scale = 1.06f, onClick = onClick)
                .clip(shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(21.dp)
                    .graphicsLayer { rotationZ = iconRotation },
            )
        }
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}
