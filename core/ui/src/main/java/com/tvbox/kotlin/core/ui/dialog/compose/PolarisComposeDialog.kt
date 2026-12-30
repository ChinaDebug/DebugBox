package com.tvbox.kotlin.core.ui.dialog.compose

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.component.PolarisSolarLight
import com.tvbox.kotlin.core.design.component.polarisGlass
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.scaffold.applyPolarisSystemBars
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.theme.polarisWeight
import com.tvbox.kotlin.core.design.window.DRAFT_PORTRAIT_WIDTH_DP
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PORTRAIT_DESIGN_WIDTH_DP
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.design.window.landscapeDesignWidth
import com.tvbox.kotlin.core.ui.input.polarisClearInputFocusOnBlankTap
import com.tvbox.kotlin.core.ui.input.polarisTextFieldBorder
import com.tvbox.kotlin.core.ui.input.rememberPolarisEditableText
import com.tvbox.kotlin.core.ui.input.rememberPolarisTextFieldEditing
import com.tvbox.kotlin.core.ui.R as uiR
import kotlinx.coroutines.delay
import kotlin.math.sqrt

/**
 * Compose 弹窗宿主：全屏透明窗口，内容完全由 Compose + [PolarisTheme] 绘制。
 *
 * 迁移目标：替换 XML 弹窗布局，使弹窗与页面共用主题（明暗、主色、字体、焦点样式）。
 * 子类在 init 中调用 [setDialogContent] 提供内容即可。
 */
open class PolarisComposeDialog(
    context: Context,
    private val dismissOnTouchOutside: Boolean = true,
    // 背景遮罩透明度：0 表示不压暗。弹窗自身使用半透明玻璃底色保证可读性，默认取 0 保持与旧弹窗一致的观感。
    private val scrimAlpha: Float = 0f,
) : Dialog(context, uiR.style.PolarisComposeDialogStyle) {

    private var dialogContent: (@Composable (close: () -> Unit) -> Unit)? = null

    /** 持有 ComposeView：弹窗显示后需要把 Android 焦点交给它，遥控按键才能进入 Compose 焦点系统 */
    private var composeView: ComposeView? = null

    /** 必须在 show() 之前调用（通常在子类 init 中） */
    protected fun setDialogContent(content: @Composable (close: () -> Unit) -> Unit) {
        dialogContent = content
    }

    /** 返回键或触摸空白区关闭时回调，供子类恢复状态；按钮内的 close() 不触发 */
    protected open fun onCancelDismiss() {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 窗口属性必须在 attach 前设置：show() 后再改会让窗口先按默认挖孔策略绘制一帧，
        // 横屏挖孔边会出现黑色安全区闪现
        applyCutoutMode()
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            // Dialog 的 DecorView 不在 Activity 视图树内，需要手动挂接生命周期宿主
            installComposeOwners(context)
            // 允许 ComposeView 自身获得 Android 焦点，否则遥控按键不会进入 Compose 焦点系统
            isFocusable = true
            isFocusableInTouchMode = true
        }
        this.composeView = composeView
        composeView.setContent {
            // 弹窗是独立 ComposeView 根，需单独挂载竖屏设计基准密度，与页面保持同一缩放
            ProvideWindowSize {
                PolarisTheme {
                    val focusManager = LocalFocusManager.current
                    // 旋转后 Dialog 不会重走 show()：跟随配置变化重新应用系统栏，避免残留上一方向的显示策略
                    val configuration = LocalConfiguration.current
                    LaunchedEffect(configuration) {
                        if (isShowing) applyWindowSystemBars()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = scrimAlpha))
                            // 只拦截触摸关闭，自身不可聚焦，避免抢走弹窗内容的遥控焦点
                            .pointerInput(dismissOnTouchOutside) {
                                detectTapGestures {
                                    // 点弹窗空白先释放输入框焦点与输入法；
                                    // 关闭弹窗的路径同样要先收键盘，避免窗口销毁时输入法短暂悬挂
                                    focusManager.clearFocus()
                                    if (dismissOnTouchOutside) {
                                        onCancelDismiss()
                                        dismiss()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        dialogContent?.invoke { dismiss() }
                    }
                }
            }
        }
        setContentView(composeView)
        // 窗口 attach 前确保可聚焦；show() 之后再修改 flags 会让部分设备丢失窗口焦点，
        // 导致按键穿透到下层 Activity（弹窗内遥控失效）
        window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        setCanceledOnTouchOutside(dismissOnTouchOutside)
        // 系统返回键取消与触摸遮罩走同一套回调，保证两条关闭路径行为一致
        setOnCancelListener { onCancelDismiss() }
        // 输入类弹窗键盘弹起时不顶动布局（SOFT_INPUT_ADJUST_NOTHING）
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        window?.setGravity(Gravity.CENTER)
        window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
        )
    }

    /**
     * 统一返回键：Compose 焦点系统会把弹窗内的第一次 BACK 用于“退出焦点”，
     * 事件被消费但没有任何关闭动作，表现为要按两次返回才关得掉。
     * 这里在抬起事件没有被内容消费时兜底关闭一次；
     * 输入法弹出时按键先由输入法窗口消费，不会走到这里，因此不影响“先收键盘”的交互。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK &&
            event.action == KeyEvent.ACTION_UP &&
            isShowing
        ) {
            if (!super.dispatchKeyEvent(event)) cancel()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun show() {
        if (isShowing) return
        // 宿主 Activity 正在销毁或窗口 token 失效时 show 会抛 BadTokenException，
        // 页面跳转瞬间打开弹窗容易命中，这里放弃弹出而不是崩溃
        runCatching { super.show() }.onFailure { return }
        // 注意：不能在这里 clearFlags(FLAG_NOT_FOCUSABLE)。
        // 窗口已添加后再清除不可聚焦标记，部分设备/系统不会重新分配窗口焦点，
        // 按键会落到下层 Activity（表现为弹窗内遥控无效、按键穿透触发底层页面操作）。
        // ComposeView 内部焦点交由 show 后的多次 requestFocus 完成。
        composeView?.let { view ->
            view.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            val focusHost = {
                val host = if (view.childCount > 0) view.getChildAt(0) else view
                host.isFocusable = true
                host.isFocusableInTouchMode = true
                if (!host.hasFocus()) host.requestFocus()
            }
            focusHost()
            // 窗口首次显示时焦点可能尚未就绪，多次尝试把焦点交给 Compose 宿主
            view.post { focusHost() }
            view.postDelayed({ focusHost() }, 120)
            view.postDelayed({ focusHost() }, 400)
        }
        // 横屏时挖孔位于左右短边，DEFAULT 模式下窗口会整块避开挖孔，
        // 竖屏：状态栏保持透明可见，内容延伸到状态栏下（与主题设置面板/首页沉浸一致）；
        // 横屏：隐藏系统栏保持沉浸，否则会露出黑色状态栏。挖孔属性已在 onCreate 中提前设置
        applyWindowSystemBars()
    }

    /** 按当前横竖屏应用系统栏与窗口背景策略 */
    private fun applyWindowSystemBars() {
        val window = window ?: return
        val portrait = context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT
        val lightIcons = isLightTheme()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // 窗口背景透明，系统栏区域才能透出下层画面而不是黑底
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        )
        if (portrait) {
            applyPolarisSystemBars(window, hide = false, lightIcons = lightIcons)
        } else {
            val hide = { applyPolarisSystemBars(window, hide = true, lightIcons = lightIcons) }
            hide()
            // 弹窗窗口刚显示时可能还未获得焦点，系统会丢弃隐藏请求，视觉上表现为横屏仍有黑色状态栏
            window.decorView.post { runCatching(hide) }
            // Android 9 等系统在窗口 inset 变化后会把状态栏重新显示，再兜底一次
            window.decorView.postDelayed({ runCatching(hide) }, 100)
        }
    }

    /** 让窗口铺满挖孔边：P~Q 用 SHORT_EDGES 覆盖横屏左右短边，R+ 用 ALWAYS 连竖屏顶部一起覆盖 */
    private fun applyCutoutMode() {
        val window = window ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
    }

    /** 浅色主题下状态栏图标需要深色，保证在浅色页面背景上可见 */
    private fun isLightTheme(): Boolean {
        val mode = runCatching {
            com.tvbox.kotlin.core.common.util.AppPreferences.getShared(context)
                .getInt("polaris_theme_mode", 2)
        }.getOrDefault(2)
        return when (mode) {
            1 -> true
            2 -> false
            else -> (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) !=
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }
}

private fun View.installComposeOwners(context: Context) {
    val activity = context.findActivity()
    if (activity == null) {
        // 找不到宿主时 Compose 会缺少 Lifecycle 宿主，弹窗内容可能无法重组甚至崩溃，先留下定位线索
        LOG.w("PolarisComposeDialog: context 无法解析 Activity，弹窗生命周期宿主缺失")
        return
    }
    (activity as? androidx.lifecycle.LifecycleOwner)?.let { setViewTreeLifecycleOwner(it) }
    (activity as? androidx.savedstate.SavedStateRegistryOwner)?.let {
        setViewTreeSavedStateRegistryOwner(it)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 弹窗面板统一描边：光边跟随真实太阳位置——受光侧发亮、背光侧淡出，
 * 避免整圈硬线；浅色主题用白高光 + 深色背光边，深色主题用亮边。
 */
@Composable
fun Modifier.polarisDialogBorder(shape: Shape, alpha: Float = 0.55f): Modifier {
    val light = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val sun = PolarisSolarLight.sun
    // 太阳在屏幕左半边时亮段从左上起，右半边时从右下起
    val fromLeft = sun.x <= 0f
    val start = if (fromLeft) Offset.Zero else Offset.Infinite
    val end = if (fromLeft) Offset.Infinite else Offset.Zero
    val brush = if (light) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.95f * sun.intensity),
            0.22f to Color.Black.copy(alpha = 0.05f),
            0.6f to Color.Black.copy(alpha = 0.06f),
            1f to Color.Black.copy(alpha = 0.12f),
            start = start,
            end = end,
        )
    } else {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = ((alpha * 0.8f) * sun.intensity).coerceAtMost(0.6f)),
            0.35f to Color.Transparent,
            0.75f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.05f),
            start = start,
            end = end,
        )
    }
    return this.border(1.dp, brush, shape)
}

/**
 * 弹窗玻璃底色：沿用主题面底色并带透明度，取值接近 #D91D202A。
 * 半透明可以让播放画面透出，避免弹窗像一块不透明色板挡住观影。
 */
@Composable
fun polarisGlassSurfaceColor(alpha: Float = 0.86f): Color =
    MaterialTheme.colorScheme.surface.copy(alpha = alpha)

/** 统一弹窗卡片：主题面板底 + 圆角 + 内边距 */
@Composable
fun PolarisDialogCard(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 600.dp,
    contentPadding: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier
            // 外边距先扣除，再限制最大宽度，保证卡片本体宽度等于设定的 vs 尺寸（不被外边距吃掉）
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            // 光效玻璃：主题底 + 顶部镜面高光 + 明暗自适应描边
            .polarisGlass(
                shape = shape,
                alpha = 0.05f,
                borderAlpha = 0.55f,
                tint = polarisGlassSurfaceColor(),
            )
            // 吞掉卡片区域的点击但自身不获取焦点，避免抢占弹窗初始焦点；
            // 卡片内空白点击同时释放输入框焦点与输入法
            .polarisClearInputFocusOnBlankTap(),
        shape = shape,
        color = Color.Transparent,
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

/**
 * 弹窗初始焦点：等待弹窗窗口真正获得焦点后，再把焦点交给指定控件。
 * 直接 requestFocus 容易在窗口未就绪时被根节点复位，导致遥控无法操作。
 */
@Composable
fun PolarisDialogInitialFocus(focusRequester: FocusRequester) {
    val view = LocalView.current
    LaunchedEffect(focusRequester) {
        repeat(40) {
            delay(50)
            if (view.hasWindowFocus()) {
                if (runCatching { focusRequester.requestFocus() }.isSuccess) {
                    return@LaunchedEffect
                }
            }
        }
    }
}

/**
 * vs_xxx 虚拟毫米单位换算：
 * 横屏按当前档位画布（手机 1024、平板/电视 1280）与 720 设计高取几何平均，
 * 16:9 屏结果与旧公式一致，4:3 / 21:9 等非 16:9 设备上纵向尺寸不再偏大或偏小；
 * 竖屏由 [com.tvbox.kotlin.core.design.window.ProvideWindowSize] 折算密度，
 * mm 值按 420/720 换回 420dp 画布，与页面内固定 dp 尺寸保持同一缩放倍率。
 */
@Composable
fun polarisVs(valueMm: Int): Dp {
    val configuration = LocalConfiguration.current
    val width = configuration.screenWidthDp.toFloat()
    val height = configuration.screenHeightDp.toFloat()
    val band = LocalWindowSize.current
    return if (band == PolarisWindowSize.Compact || width <= 0f || height <= 0f) {
        (valueMm * PORTRAIT_DESIGN_WIDTH_DP / DRAFT_PORTRAIT_WIDTH_DP).dp
    } else {
        val designWidth = band.landscapeDesignWidth()
        val scale = sqrt((width / designWidth) * (height / (designWidth * 9f / 16f)))
        (valueMm * scale).dp
    }
}

/** 弹窗主操作按钮：primary 使用主题主色，否则为次级面板色；height 为空时取统一弹窗高度 vs_50 */
@Composable
fun PolarisDialogButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    height: Dp? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val background = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        primary -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        primary -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            // 按钮高度默认 vs_50，侧栏等紧凑场景可显式收紧，宽度至少 vs_50，避免短文案按钮被拉成长条
            .height(height ?: polarisVs(50))
            .widthIn(min = polarisVs(50))
            .clip(shape)
            .background(background, shape)
            // 实底按钮只叠加光斑与方向光边，保留原底色
            .polarisGlass(shape = shape, borderAlpha = if (primary) 0.28f else 0.16f, sheenOnly = true)
            .polarisFocus(shape = shape, scale = 1.02f, focusRing = 2.dp, onClick = onClick)
            .padding(horizontal = polarisVs(10)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 弹窗底部按钮排：按钮统一水平居中 */
@Composable
fun PolarisDialogActions(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 选择项：选中态主题色底，聚焦态加描边并提亮背景 */
@Composable
fun PolarisDialogOption(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    centerText: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val primary = MaterialTheme.colorScheme.primary
    // 焦点底色统一由 polarisFocus 绘制，这里只区分选中态，避免双层提亮
    val background = if (selected) {
        primary.copy(alpha = 0.18f)
    } else {
        // 未选中项也给浅底色，避免列表项之间混为一体
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val contentColor = if (selected) primary else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = polarisVs(46))
            .clip(shape)
            .background(background, shape)
            // 与弹窗按钮同一套光斑/光边
            .polarisGlass(shape = shape, borderAlpha = 0.14f, sheenOnly = true)
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .polarisFocus(shape = shape, scale = 1f, focusRing = 2.dp, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = if (centerText) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = polarisWeight(
                if (focused || selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = contentColor,
            textAlign = if (centerText) TextAlign.Center else TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (centerText) Modifier.fillMaxWidth() else Modifier,
        )
    }
}

/** 弹窗标题：默认水平居中 */
@Composable
fun PolarisDialogTitle(
    text: String,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = polarisWeight(FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = textAlign,
        modifier = modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(14.dp))
}

/** 弹窗提示文字：居中显示 */
@Composable
fun PolarisDialogMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}

/** 设置行：左标签 + 右侧值（可选箭头），整行可聚焦点击，默认高度 vs_50，可显式指定高度匹配同排按钮 */
@Composable
fun PolarisDialogSettingRow(
    label: String,
    value: String = "",
    showArrow: Boolean = false,
    modifier: Modifier = Modifier,
    height: Dp? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height) else Modifier.heightIn(min = polarisVs(50)))
            // 聚焦底色统一由 polarisFocus 绘制，行底色只表示可点击区域
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .polarisFocus(shape = shape, scale = 1.01f, onClick = onClick)
            .padding(horizontal = polarisVs(20), vertical = polarisVs(10)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showArrow) {
                    Spacer(Modifier.width(polarisVs(10)))
                    Text(
                        text = "›",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 弹窗输入框：主题面板底 + 单行文本，高度为 vs_50。
 * 聚焦只选中输入框，按 OK/回车或点击才进入编辑并弹输入法；返回键先收起输入法，上下键移出焦点。
 */
@Composable
fun PolarisDialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val editor = rememberPolarisTextFieldEditing()
    // 进入编辑时光标统一落在文本末尾，避免追加输入时先跑到开头
    val field = rememberPolarisEditableText(editor, value, onValueChange)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = polarisVs(50))
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .polarisTextFieldBorder(editor, shape)
            .padding(horizontal = polarisVs(15), vertical = polarisVs(10)),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = field.value,
            onValueChange = field::onValueChange,
            singleLine = true,
            readOnly = editor.readOnly,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .then(editor.inputModifier(focusRequester = focusRequester)),
        )
    }
}

/**
 * 网格选择面板：首页多仓弹窗与设置页多仓/站点弹窗共用同一套面板与选项尺寸，
 * 避免两处弹窗宽度、列数、行高不一致。
 *
 * 竖屏（宽小于高）时按最长选项文本反推能放下的列数：两列仍能完整显示才用两列，
 * 否则退回单列并把面板加宽，避免多列把长名字压成省略号。
 *
 * @param selected 当前选中项下标，传 -1 表示无选中项（仅用于临时选择，如首页多仓线路）
 * @param widthMm 面板宽度（虚拟毫米，横屏按 1280、竖屏按 720 换算），-1 表示用默认宽度
 * @param widthPx 面板宽度（像素），>0 时优先于 [widthMm]
 * @param autoWidth 按最长选项文本测量宽度
 * @param centerText 选项文本水平居中
 */
@Composable
fun PolarisGridSelectPanel(
    tip: String,
    names: List<String>,
    spanCount: Int,
    onSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
    selected: Int = -1,
    widthMm: Int = -1,
    widthPx: Int = -1,
    autoWidth: Boolean = false,
    centerText: Boolean = false,
    footerText: String? = null,
    onFooterClick: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val portrait = configuration.screenWidthDp < configuration.screenHeightDp
    val designWidth = if (portrait) PORTRAIT_DESIGN_WIDTH_DP else 1280f
    // 按最长选项文本测量宽度，决定竖屏能放下几列
    val measurer = rememberTextMeasurer()
    val measureStyle = MaterialTheme.typography.bodyMedium
    val maxTextWidth: Dp = with(density) {
        (names.maxOfOrNull { measurer.measure(it, measureStyle, maxLines = 1).size.width } ?: 0)
            .toDp()
    }
    val itemPadding = 28.dp // PolarisDialogOption 左右内边距 14dp×2
    val listPadding = polarisVs(60) // 列表左右内边距 vs_30×2
    val itemGap = polarisVs(10)
    val maxPanelWidth = configuration.screenWidthDp.dp * if (portrait) 0.92f else 0.9f
    val span = if (portrait) {
        val twoColumnWidth = (maxTextWidth + itemPadding) * 2 + itemGap + listPadding
        if (spanCount >= 2 && twoColumnWidth <= maxPanelWidth) 2 else 1
    } else {
        spanCount
    }.coerceAtLeast(1)
    val baseWidth: Dp = when {
        widthPx > 0 -> with(density) { widthPx.toDp() }
        widthMm > 0 -> with(density) { (widthMm * screenWidthPx / designWidth).toDp() }
        autoWidth -> (maxTextWidth + itemPadding + listPadding)
            .coerceIn(polarisVs(320), configuration.screenWidthDp.dp * 0.92f)
        // 默认面板宽度 vs_320
        else -> polarisVs(320)
    }
    // 竖屏：列数减少后按需加宽面板，保证最长选项不被省略
    val panelWidth = if (portrait) {
        val neededWidth = (maxTextWidth + itemPadding) * span + itemGap * (span - 1) + listPadding
        maxOf(baseWidth, neededWidth).coerceAtMost(maxPanelWidth)
    } else {
        baseWidth
    }
    // 无选中项时把初始焦点交给第一项，遥控器进入弹窗即可操作
    val focusIndex = if (selected in names.indices) selected else 0
    // 竖屏按屏高比例展开列表，避免弹窗过矮只能显示两三行；横屏保持设计稿 vs_410
    val maxHeight = if (portrait) {
        (configuration.screenHeightDp.dp * 0.62f).coerceAtMost(polarisVs(720))
    } else {
        polarisVs(410)
    }
    val scrollState = rememberScrollState()
    val initialRequester = remember { FocusRequester() }
    LaunchedEffect(focusIndex) {
        withFrameNanos { }
        runCatching { initialRequester.requestFocus() }
    }
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .padding(horizontal = polarisVs(20), vertical = polarisVs(20))
            .width(panelWidth)
            .polarisGlass(
                shape = RoundedCornerShape(20.dp),
                alpha = 0.05f,
                borderAlpha = 0.55f,
                tint = polarisGlassSurfaceColor(),
            )
            .clickable(interactionSource = interaction, indication = null) { },
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
    ) {
        Column(Modifier.padding(top = polarisVs(20), bottom = polarisVs(30))) {
            // 标题居中；footer 按钮绝对定位到右侧，避免与居中标题互相挤压
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = polarisVs(20)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tip,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!footerText.isNullOrEmpty()) {
                    PolarisDialogButton(
                        text = footerText,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        onFooterClick?.invoke()
                        onDismiss()
                    }
                }
            }
            Spacer(Modifier.height(polarisVs(12)))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(scrollState)
                    .padding(horizontal = polarisVs(30)),
                verticalArrangement = Arrangement.spacedBy(itemGap),
            ) {
                names.chunked(span).forEachIndexed { rowIndex, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(itemGap),
                    ) {
                        row.forEachIndexed { col, name ->
                            val index = rowIndex * span + col
                            PolarisDialogOption(
                                text = name,
                                selected = index == selected,
                                modifier = Modifier.weight(1f),
                                focusRequester = if (index == focusIndex) initialRequester else null,
                                centerText = centerText,
                                onClick = {
                                    onSelected(index)
                                    onDismiss()
                                },
                            )
                        }
                        repeat(span - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
