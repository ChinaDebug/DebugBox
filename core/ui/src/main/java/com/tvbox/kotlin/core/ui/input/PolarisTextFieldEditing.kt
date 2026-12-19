package com.tvbox.kotlin.core.ui.input

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * 遥控器输入框的统一编辑态。
 *
 * 遥控焦点落在输入框上只表示"选中"，不弹输入法；用户按 OK/回车或触摸点击才进入编辑态并弹出输入法；
 * 编辑态按返回键先收起输入法（不关闭页面/弹窗），失焦或上下方向键移出时同样退出编辑。
 * 这样遥控上下移动焦点时输入法不会反复弹出遮挡界面，也不会出现焦点已移走而输入法常驻的问题。
 *
 * 用法：
 * ```
 * val editor = rememberPolarisTextFieldEditing()
 * BasicTextField(
 *     readOnly = editor.readOnly,
 *     modifier = Modifier.fillMaxWidth().then(editor.inputModifier()),
 * )
 * ```
 */
class PolarisTextFieldEditing internal constructor(
    private val keyboard: SoftwareKeyboardController?,
    private val focusManager: androidx.compose.ui.focus.FocusManager,
) {

    /** 是否处于编辑态：编辑态输入法弹起且文本可修改 */
    var editing by mutableStateOf(false)
        private set

    /** 是否持有遥控焦点：非编辑态没有光标，调用方需用它绘制聚焦描边 */
    var focused by mutableStateOf(false)
        private set

    /** 供 BasicTextField 使用：非编辑态只读，避免聚焦即弹输入法 */
    val readOnly: Boolean get() = !editing

    /** 输入法弹出请求计数：编辑态残留时再次点击/确认也要能重新拉起输入法 */
    private var imeRequest by mutableStateOf(0)

    internal val imeRequestCount: Int get() = imeRequest

    private val internalRequester = FocusRequester()

    /** 当前文本与选区：编辑态左右键据此判断光标是否已在文本首尾 */
    internal var textProvider: (() -> TextFieldValue)? = null

    /** 进入编辑态（会触发输入法弹出） */
    fun startEditing() {
        if (!editing) editing = true
        // 编辑态可能因输入法被返回键或系统收起而残留，每次都重新请求弹出
        imeRequest++
    }

    /** 退出编辑态（会触发输入法收起） */
    fun stopEditing() {
        if (editing) editing = false
    }

    /**
     * 输入框修饰：失焦退出编辑、点击进入编辑、遥控按键进入/退出编辑。
     *
     * @param focusRequester 调用方已有的焦点请求器；为空时使用内部实例
     * @param onMoveFocus 非编辑态方向键的焦点移动，默认交给系统焦点系统
     * @param onConfirm 编辑态确认键的业务动作（如发起搜索），为空则把按键交还输入法
     */
    fun inputModifier(
        focusRequester: FocusRequester? = null,
        onMoveFocus: ((FocusDirection) -> Unit)? = null,
        onConfirm: (() -> Unit)? = null,
    ): Modifier {
        val requester = focusRequester ?: internalRequester
        return Modifier
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) stopEditing()
            }
            .pointerInput(Unit) {
                // 文本输入框内部会消费按下事件做光标定位，detectTapGestures 收不到完整点击，
                // 这里允许已消费事件并按下即进入编辑，保证触摸点击也能输入
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 显式消费按下事件：外层的"点空白退出编辑"据此区分点输入框与点空白
                    down.consume()
                    runCatching { requester.requestFocus() }
                    startEditing()
                    // 等本次手势（含滑动）结束，避免与后续手势识别冲突
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                }
            }
            .onPreviewKeyEvent { event -> handleKey(event, onMoveFocus, onConfirm) }
    }

    private fun handleKey(
        event: KeyEvent,
        onMoveFocus: ((FocusDirection) -> Unit)?,
        onConfirm: (() -> Unit)?,
    ): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        return when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (!editing) {
                    startEditing()
                } else if (onConfirm != null) {
                    // 搜索类输入框：编辑态按 OK/回车即为确认
                    onConfirm()
                } else {
                    // 纯编辑类输入框：输入法可能已被返回键收起，
                    // 再次按 OK 用于重新拉起输入法，避免停在编辑态却无法输入
                    startEditing()
                }
                true
            }
            Key.Back, Key.Escape -> {
                if (!editing) return false
                // 退出编辑后把返回交还页面/弹窗：键盘显示时第一下由输入法自己收键盘，
                // 这里再消费一次会让弹窗需要多按一次返回才能关闭
                stopEditing()
                false
            }
            // 单行输入框内上下键没有编辑含义：始终移出焦点，编辑中顺带退出编辑
            Key.DirectionUp, Key.DirectionDown -> {
                stopEditing()
                moveFocus(onMoveFocus, event.key)
                true
            }
            Key.DirectionLeft, Key.DirectionRight -> {
                // 非编辑态：左右键用于移动焦点
                if (!editing) {
                    moveFocus(onMoveFocus, event.key)
                    return true
                }
                // 编辑态左键始终只移动光标，即使已在最左也不退出编辑（标准交互）
                if (event.key == Key.DirectionLeft) return false
                // 右键仅在光标已在文本末尾时移出焦点，便于遥控换到相邻控件
                val current = textProvider?.invoke()
                if (current == null || !current.selection.collapsed) return false
                if (current.selection.start != current.text.length) return false
                stopEditing()
                moveFocus(onMoveFocus, event.key)
                true
            }
            else -> false
        }
    }

    private fun moveFocus(onMoveFocus: ((FocusDirection) -> Unit)?, key: Key) {
        val direction = when (key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionLeft -> FocusDirection.Left
            else -> FocusDirection.Right
        }
        if (onMoveFocus != null) onMoveFocus(direction) else focusManager.moveFocus(direction)
    }
}

/**
 * 创建输入框编辑态。
 *
 * @param autoEditing 聚焦后自动进入编辑态（用于"点击后展开、本就是来输入"的输入框）
 */
@Composable
fun rememberPolarisTextFieldEditing(autoEditing: Boolean = false): PolarisTextFieldEditing {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val state = remember { PolarisTextFieldEditing(keyboard, focusManager) }
    if (autoEditing) {
        // 焦点真正落到输入框后再进入编辑：焦点未就绪时请求输入法会被系统丢弃
        LaunchedEffect(state.focused) {
            if (state.focused) state.startEditing()
        }
    }
    // 编辑态与输入法联动：进入编辑弹输入法，退出编辑收输入法；
    // imeRequest 让"编辑态仍残留但键盘已被收起"时能再次拉起键盘
    LaunchedEffect(state.editing, state.imeRequestCount) {
        if (state.editing) {
            // 输入法关闭后弹窗窗口焦点恢复有延迟，窗口未就绪时 show 会被系统丢弃，
            // 因此连续几帧内重试；退出编辑会取消本效果，不会在移焦后继续弹键盘
            repeat(3) { attempt ->
                withFrameNanos { }
                if (attempt == 0) withFrameNanos { }
                keyboard?.show()
                if (attempt < 2) kotlinx.coroutines.delay(120)
            }
        } else {
            keyboard?.hide()
        }
    }
    return state
}

/**
 * 输入框文本状态：把 String 文本包成显式选区，用于控制进入编辑时的光标位置。
 *
 * BasicTextField 的 String 重载内部选区起始在开头，进入编辑后光标会落在最前面；
 * 这里统一在进入编辑时把光标移到末尾，方便接着往后输入。
 */
class PolarisEditableText internal constructor(
    private val state: MutableState<TextFieldValue>,
    private val onTextChange: (String) -> Unit,
) {
    /** 当前文本与选区，Composable 中读取即可订阅变化 */
    val value: TextFieldValue get() = state.value

    /** 绑定到 BasicTextField 的 onValueChange */
    fun onValueChange(new: TextFieldValue) {
        state.value = new
        onTextChange(new.text)
    }
}

/**
 * 创建带光标位置的输入文本状态。
 *
 * @param text 外部文本（来源可能是持久化配置或业务状态）
 * @param onTextChange 文本变化回调，只回调纯文本，选区由本组件维护
 */
@Composable
fun rememberPolarisEditableText(
    editor: PolarisTextFieldEditing,
    text: String,
    onTextChange: (String) -> Unit,
): PolarisEditableText {
    val state = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val latestOnChange = rememberUpdatedState(onTextChange)
    val holder = remember(state) { PolarisEditableText(state) { latestOnChange.value(it) } }
    // 编辑态左右键需要读到光标位置，才能判断何时把焦点移出输入框
    SideEffect { editor.textProvider = { state.value } }
    // 外部文本变化（清空按钮、Web 推送、配置同步）：整体替换，光标置于末尾
    LaunchedEffect(text) {
        if (state.value.text != text) {
            state.value = TextFieldValue(text, TextRange(text.length))
        }
    }
    // 进入编辑：String 重载的光标默认在开头，统一挪到末尾
    LaunchedEffect(editor.editing) {
        if (editor.editing) {
            val end = state.value.text.length
            if (state.value.selection != TextRange(end)) {
                state.value = state.value.copy(selection = TextRange(end))
            }
        }
    }
    return holder
}

/**
 * 点击空白释放输入框焦点：失焦会连带退出编辑态并收起输入法。
 *
 * 输入框与可点击控件都会消费按下事件，只有真正的空白点击才会走到这里，
 * 因此点击输入框本身不会被误当成点空白。
 */
@Composable
fun Modifier.polarisClearInputFocusOnBlankTap(): Modifier {
    val focusManager = LocalFocusManager.current
    return pointerInput(Unit) {
        detectTapGestures { focusManager.clearFocus() }
    }
}

/**
 * 输入框描边：未聚焦为浅边，聚焦为细主题色边，编辑态为粗主题色边。
 * 只读态没有光标，靠描边体现遥控焦点。
 *
 * @param idleColor 未聚焦时的描边色，透明底色容器可传 Color.Transparent
 */
@Composable
fun Modifier.polarisTextFieldBorder(
    editor: PolarisTextFieldEditing,
    shape: Shape,
    idleColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.40f),
): Modifier {
    val color = when {
        editor.editing -> MaterialTheme.colorScheme.primary
        editor.focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        else -> idleColor
    }
    return border(if (editor.editing) 2.dp else 1.dp, color, shape)
}
