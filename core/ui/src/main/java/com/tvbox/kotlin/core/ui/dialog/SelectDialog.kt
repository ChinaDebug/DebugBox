package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisGridSelectPanel

/**
 * 通用网格选择对话框（Compose 版）。
 * 面板宽度、列数与选项尺寸统一由 [PolarisGridSelectPanel] 提供，
 * 首页多仓弹窗复用同一面板，保证两处弹窗外观完全一致。
 *
 * [widthMm] 指定弹窗宽度（mm，按设计宽 1280/720 换算），-1 使用默认宽度；
 * [widthPx] 指定弹窗宽度（像素），>0 时优先于 [widthMm]；
 * [autoWidth] 按最长选项文本测量宽度；[centerText] 选项文本水平居中，默认左对齐。
 */
class SelectDialog<T>(
    context: Context,
    private val tip: String,
    private val items: List<T>,
    private val display: (T) -> String,
    private val spanCount: Int = 1,
    private val select: Int = 0,
    private val widthMm: Int = -1,
    private val widthPx: Int = -1,
    private val autoWidth: Boolean = false,
    private val centerText: Boolean = false,
    private val footerText: String? = null,
    private val onFooterClick: (() -> Unit)? = null,
    private val onSelect: (T, Int) -> Unit,
) : PolarisComposeDialog(context) {

    init {
        setDialogContent { close ->
            PolarisGridSelectPanel(
                tip = tip,
                names = items.map(display),
                spanCount = spanCount.coerceAtLeast(1),
                onSelected = { index -> onSelect(items[index], index) },
                onDismiss = close,
                selected = select,
                widthMm = widthMm,
                widthPx = widthPx,
                autoWidth = autoWidth,
                centerText = centerText,
                footerText = footerText,
                onFooterClick = onFooterClick,
            )
        }
    }
}
