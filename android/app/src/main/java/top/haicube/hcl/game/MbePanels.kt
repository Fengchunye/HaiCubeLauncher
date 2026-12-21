package top.haicube.hcl.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.millida.launcher.core.hud.HudKeys
import net.millida.launcher.runtime.GameInputSink

/** HCL's two MBE function menus (MBE groups "左侧面板" and "右侧面板"). */
internal enum class MbePanel { LEFT, RIGHT }

/** GLFW key codes not spelled out in HudKeys. */
private const val KEY_C = 67
private const val KEY_F4 = 293
private const val KEY_V = 86

private val PANEL_GAP = 6.dp
private val PANEL_PAD = 10.dp

/**
 * Colours from MBE's button styles: the left panel uses "方形" (white glyphs on
 * a transparent tile with a #444 border) and the right panel uses "全键盘按键"
 * (dark glyphs on a grey tile). The pressed colours keep the glyph readable.
 */
private data class PanelStyle(
    val shape: RoundedCornerShape,
    val idleFill: Color,
    val pressedFill: Color,
    val idleBorder: Color,
    val pressedBorder: Color,
    val idleContent: Color,
    val pressedContent: Color,
)

private val PanelLeftStyle = PanelStyle(
    shape = RoundedCornerShape(0.dp),
    idleFill = Color(0x00000000),
    pressedFill = Color(0xFFCCCCCC),
    idleBorder = Color(0xFF444444),
    pressedBorder = Color(0xFF444444),
    idleContent = Color.White,
    pressedContent = Color(0xFF1E1E1E),
)

private val PanelRightStyle = PanelStyle(
    shape = RoundedCornerShape(0.dp),
    idleFill = Color(0xB7535254),
    pressedFill = Color(0xCC9A9A9A),
    idleBorder = Color(0xFF1E1E1E),
    pressedBorder = Color(0xFF1E1E1E),
    idleContent = Color(0xFF1E1E1E),
    pressedContent = Color.White,
)

private val PanelUtilityStyle = PanelStyle(
    shape = RoundedCornerShape(0.dp),
    idleFill = Color(0xCC35363A),
    pressedFill = Color(0xCC9A9A9A),
    idleBorder = Color(0xFF6A6A6A),
    pressedBorder = Color(0xFF6A6A6A),
    idleContent = Color.White,
    pressedContent = Color(0xFF1E1E1E),
)

/**
 * MBE's "左侧面板" (opened by the top-left ▽): keyboard, T, Tab, F1/F3/F4,
 * Backspace, ~, Shift/Ctrl/Alt. Shift/Ctrl/Alt are hold keys, the rest report
 * press/release like MBE's pressEvent does. The sticky 疾跑 toggle carries the
 * sprint key that no longer has a slot in MBE's action cross.
 */
@Composable
internal fun MbeLeftPanel(
    modifier: Modifier,
    keySize: Dp,
    sprintOn: Boolean,
    onToggleSprint: () -> Unit,
    sink: GameInputSink,
    onFocusInput: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onClose: () -> Unit,
) {
    PanelSurface(modifier = modifier, title = "快捷键", keySize = keySize, onClose = onClose) {
        PanelRow {
            PanelActionButton(
                text = "⌨",
                description = "显示或隐藏软键盘",
                modifier = Modifier.size(keySize),
                style = PanelUtilityStyle,
                fontSize = 16.sp,
                onTap = {
                    onFocusInput()
                    onToggleKeyboard()
                },
            )
            PanelHoldButton(
                text = "T",
                description = "聊天（T）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.T),
            )
            PanelHoldButton(
                text = "Tab",
                description = "Tab",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.TAB),
            )
            PanelHoldButton(
                text = "F1",
                description = "F1",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.F1),
            )
        }
        PanelRow {
            PanelHoldButton(
                text = "F3",
                description = "F3（调试屏幕）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.F3),
            )
            PanelHoldButton(
                text = "F4",
                description = "F4",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(KEY_F4),
            )
            PanelHoldButton(
                text = "←",
                description = "退格（Backspace）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 14.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.BACKSPACE),
            )
            PanelHoldButton(
                text = "~",
                description = "~（波浪号键）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 14.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.GRAVE),
            )
        }
        PanelRow {
            PanelHoldButton(
                text = "Shift",
                description = "左 Shift（按住）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 11.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT_SHIFT),
            )
            PanelHoldButton(
                text = "Ctrl",
                description = "左 Ctrl（按住）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 11.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT_CONTROL),
            )
            PanelHoldButton(
                text = "Alt",
                description = "左 Alt（按住）",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT_ALT),
            )
            PanelToggleButton(
                text = "疾跑",
                description = "疾跑：切换左 Ctrl 的按住状态",
                modifier = Modifier.size(keySize),
                style = PanelLeftStyle,
                fontSize = 12.sp,
                active = sprintOn,
                onTap = {
                    onFocusInput()
                    onToggleSprint()
                },
            )
        }
    }
}

/**
 * MBE's "右侧面板" (opened by the top-right ▼): keyboard, T, Enter, Tab, the four
 * arrow keys, Ctrl+A / Ctrl+C / Ctrl+V and F2 (screenshot).
 */
@Composable
internal fun MbeRightPanel(
    modifier: Modifier,
    keySize: Dp,
    sink: GameInputSink,
    onFocusInput: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onClose: () -> Unit,
) {
    PanelSurface(modifier = modifier, title = "功能按钮", keySize = keySize, onClose = onClose) {
        PanelRow {
            PanelActionButton(
                text = "⌨",
                description = "显示或隐藏软键盘",
                modifier = Modifier.size(keySize),
                style = PanelUtilityStyle,
                fontSize = 16.sp,
                onTap = {
                    onFocusInput()
                    onToggleKeyboard()
                },
            )
            PanelHoldButton(
                text = "T",
                description = "聊天（T）",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.T),
            )
            PanelHoldButton(
                text = "Enter",
                description = "回车（Enter）",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.ENTER),
            )
            PanelHoldButton(
                text = "Tab",
                description = "Tab",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.TAB),
            )
        }
        PanelRow {
            PanelHoldButton(
                text = "↑",
                description = "方向键上",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 15.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.UP),
                allowLookDrag = false,
            )
            PanelHoldButton(
                text = "↓",
                description = "方向键下",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 15.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.DOWN),
                allowLookDrag = false,
            )
            PanelHoldButton(
                text = "←",
                description = "方向键左",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 15.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT),
                allowLookDrag = false,
            )
            PanelHoldButton(
                text = "→",
                description = "方向键右",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 15.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.RIGHT),
                allowLookDrag = false,
            )
        }
        PanelRow {
            PanelTapButton(
                text = "Ctrl+A",
                description = "Ctrl+A",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 9.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT_CONTROL, HudKeys.A),
            )
            PanelTapButton(
                text = "Ctrl+C",
                description = "复制（Ctrl+C）",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 9.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT_CONTROL, KEY_C),
            )
            PanelTapButton(
                text = "Ctrl+V",
                description = "粘贴（Ctrl+V）",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 9.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.LEFT_CONTROL, KEY_V),
            )
            PanelTapButton(
                text = "F2",
                description = "截图（F2）",
                modifier = Modifier.size(keySize),
                style = PanelRightStyle,
                fontSize = 12.sp,
                sink = sink,
                onFocusInput = onFocusInput,
                keyCodes = listOf(HudKeys.F2),
            )
        }
    }
}

/** The dark pixel frame shared by both MBE panels; it is fixed UI, not part of the touch layout. */
@Composable
private fun PanelSurface(
    modifier: Modifier,
    title: String,
    keySize: Dp,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val panelWidth = keySize * 4f + PANEL_GAP * 3f + PANEL_PAD * 2f
    Column(
        modifier = modifier
            .width(panelWidth)
            .background(Color(0xCC101113))
            .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(0.dp))
            // Non-modal overlay: swallow touches that miss the keys so they do not
            // fall through to the game or to a control sitting under the panel. Child
            // buttons still receive the Main pass first and work normally.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .padding(PANEL_PAD),
        verticalArrangement = Arrangement.spacedBy(PANEL_GAP),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = Color(0xFFC0C0C0),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(Modifier.weight(1f))
            PanelActionButton(
                text = "×",
                description = "关闭面板",
                modifier = Modifier.size(26.dp),
                style = PanelUtilityStyle,
                fontSize = 14.sp,
                onTap = onClose,
            )
        }
        content()
    }
}

@Composable
private fun PanelRow(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PANEL_GAP),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun PanelChrome(
    modifier: Modifier,
    style: PanelStyle,
    pressed: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(style.shape)
            .background(if (pressed) style.pressedFill else style.idleFill)
            .border(
                1.dp,
                if (pressed) style.pressedBorder else style.idleBorder,
                style.shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PanelGlyph(
    text: String,
    style: PanelStyle,
    pressed: Boolean,
    fontSize: TextUnit,
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = if (pressed) style.pressedContent else style.idleContent,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
        ),
    )
}

/**
 * A key held for as long as the finger is down. Every failure path (finger up,
 * cancel, panel closed, composable disposed) releases the keys it pressed.
 */
@Composable
private fun PanelHoldButton(
    text: String,
    description: String,
    modifier: Modifier,
    style: PanelStyle,
    fontSize: TextUnit,
    sink: GameInputSink,
    onFocusInput: () -> Unit,
    keyCodes: List<Int>,
    allowLookDrag: Boolean = true,
) {
    var pressed by remember { mutableStateOf(false) }
    val keys by rememberUpdatedState(keyCodes)
    PanelChrome(
        modifier = modifier
            .then(if (allowLookDrag) Modifier.lookDragObserver() else Modifier)
            .semantics { contentDescription = description }
            .pointerInput(sink, keyCodes) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onFocusInput()
                    pressed = true
                    val held = keys
                    held.forEach { code -> sink.key(code, code, true) }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                        }
                    } finally {
                        pressed = false
                        held.asReversed().forEach { code -> sink.key(code, code, false) }
                    }
                }
            },
        style = style,
        pressed = pressed,
    ) {
        PanelGlyph(text, style, pressed, fontSize)
    }
}

/** A tap that presses and releases a chord in order (e.g. Ctrl+A). */
@Composable
private fun PanelTapButton(
    text: String,
    description: String,
    modifier: Modifier,
    style: PanelStyle,
    fontSize: TextUnit,
    sink: GameInputSink,
    onFocusInput: () -> Unit,
    keyCodes: List<Int>,
    allowLookDrag: Boolean = true,
) {
    val keys by rememberUpdatedState(keyCodes)
    PanelChrome(
        modifier = modifier
            .then(if (allowLookDrag) Modifier.lookDragObserver() else Modifier)
            .semantics { contentDescription = description }
            .pointerInput(sink, keyCodes) {
                detectTapGestures {
                    onFocusInput()
                    val codes = keys
                    codes.forEach { code -> sink.key(code, code, true) }
                    codes.asReversed().forEach { code -> sink.key(code, code, false) }
                }
            },
        style = style,
        pressed = false,
    ) {
        PanelGlyph(text, style, false, fontSize)
    }
}

/** A button that runs a HUD action (keyboard toggle, close panel). */
@Composable
private fun PanelActionButton(
    text: String,
    description: String,
    modifier: Modifier,
    style: PanelStyle,
    fontSize: TextUnit,
    onTap: () -> Unit,
    allowLookDrag: Boolean = true,
) {
    val tap by rememberUpdatedState(onTap)
    PanelChrome(
        modifier = modifier
            .then(if (allowLookDrag) Modifier.lookDragObserver() else Modifier)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures { tap() }
            },
        style = style,
        pressed = false,
    ) {
        PanelGlyph(text, style, false, fontSize)
    }
}

/** A toggle (used for the sticky 疾跑 key); [active] draws the pressed style. */
@Composable
private fun PanelToggleButton(
    text: String,
    description: String,
    modifier: Modifier,
    style: PanelStyle,
    fontSize: TextUnit,
    active: Boolean,
    onTap: () -> Unit,
    allowLookDrag: Boolean = true,
) {
    val tap by rememberUpdatedState(onTap)
    PanelChrome(
        modifier = modifier
            .then(if (allowLookDrag) Modifier.lookDragObserver() else Modifier)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures { tap() }
            },
        style = style,
        pressed = active,
    ) {
        PanelGlyph(text, style, active, fontSize)
    }
}
