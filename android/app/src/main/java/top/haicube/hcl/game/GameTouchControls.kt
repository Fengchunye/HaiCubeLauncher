package top.haicube.hcl.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow
import net.millida.launcher.core.hud.HudKeys
import net.millida.launcher.runtime.GameInputSink
import net.millida.launcher.runtime.GameSurfaceView
import net.millida.launcher.ui.CursorTouchpadHooks
import net.millida.launcher.ui.GameTouchArea
import net.millida.launcher.ui.MouseMoveMode

/**
 * HCL's in-game touch layer, laid out from Fold Craft Launcher's MBE controller
 * (the "仿基岩版" touch preset, id a90a5e03 in FCL-Controllers, version 1.9.6).
 *
 *  - Movement is MBE's "方向键" cross D-pad, not a joystick: the 500‰ widget at
 *    68/750 holds five 30% keys (interval 50) bound to W/A/S/D.
 *  - The right-hand action cluster is MBE's "十字格" 3×3 cross: up/jump at
 *    818/439, left/attack at 728/656, centre diamond/jump at 818/656,
 *    right/use at 907/656 and down/sneak at 816/873 (145‰ boxes), each a hold
 *    key. The inventory strip keeps MBE's "物品栏按键" strip.
 *  - The top bar carries MBE's Esc (30/10), ▽ left menu (73/10) and ▼ right menu
 *    (920/10), a compact centred row of ⌨ keyboard, perspective (F5), chat (T)
 *    and pause (Esc) keys packed with a small fixed gap, HCL's layout editor
 *    slot beside Esc (MBE's ◢) and the mouse move-mode switch (MBE's ⊙ slot).
 *  - While the free cursor is active (lookMode == false, driven by the game's
 *    pointer grab), MBE's "游戏外" controls are shown: Shift and Ctrl stacked
 *    vertically along the left edge as square keys the same size as the mouse
 *    buttons, the mouse touchpad square (a real relative touchpad that moves
 *    the same cursor) and the left/right mouse buttons. Tab and F3 are small
 *    square keys shown during normal gameplay
 *    (and in the gameplay layout editor), hidden behind the cursor layer when
 *    an inventory or pause menu is open. The cursor is drawn by GameTouchArea
 *    as a Windows-style arrow in both absolute (CLICK) and relative (SLIDE)
 *    mouse modes. Gameplay HUD controls (top bar, action cross, inventory
 *    strip, Tab/F3 and non-arrow function-panel keys) also forward finger
 *    drags to the camera while pressed, so they can be held while looking
 *    around. The movement D-pad and the function panel's arrow keys are
 *    movement/key-only controls and never forward touches to the camera.
 *    The held left/right mouse buttons in the cursor layer also move
 *    the cursor with the same finger, which keeps drag-place operations usable
 *    in the inventory and crafting screens. A screen tap uses/places (tap on an entity attacks) and a long
 *    press attacks/breaks, matching the Bedrock touch scheme.
 *  - The "布局" editor drags every control (top bar included) and persists the
 *    normalized positions in [TouchLayoutStore].
 *  - The left/right function panels are non-modal overlays like MBE's: there is
 *    no scrim, the game keeps the pointer, and the HUD controls underneath stay
 *    visible and usable. Only the layout editor blocks the game.
 */
@Composable
internal fun HclTouchControls(
    sink: GameInputSink,
    grabbed: StateFlow<Boolean>,
    onFocusInput: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onShowKeyboard: () -> Unit = onToggleKeyboard,
) {
    val grabbedNow by grabbed.collectAsState()
    var lookMode by remember { mutableStateOf(false) }
    var firstTouchSeen by remember { mutableStateOf(false) }
    val movement = remember(sink) { MovementKeys(sink) }
    val sprint = remember { mutableStateOf(false) }
    val sprintOn = sprint.value

    val context = LocalContext.current
    val store = remember(context) { TouchLayoutStore(context) }
    var custom by remember { mutableStateOf(store.load()) }
    var mouseMode by remember { mutableStateOf(store.loadMouseMode()) }
    var editMode by remember { mutableStateOf(false) }
    // Which mode's keys the editor shows: gameplay keys or the cursor-mode mouse buttons.
    var editCursorLayer by remember { mutableStateOf(false) }
    var openPanel by remember { mutableStateOf<MbePanel?>(null) }
    // Bumped when a function panel opens: every hold gesture keys its pointerInput
    // on this value, so an already-held D-pad/cross/cursor key sends its key-up
    // instead of staying stuck while the panel is up. New touches work as usual.
    var holdEpoch by remember { mutableStateOf(0) }
    val cursorPadHooks = remember { CursorTouchpadHooks() }
    val lookDragCallback: (Float, Float) -> Unit = remember(sink) {
        { dx, dy -> sink.cursorDelta(dx, dy) }
    }
    val cursorDragCallback: (Float, Float) -> Unit = remember(cursorPadHooks) {
        { dx, dy -> cursorPadHooks.move(dx * CURSOR_PAD_GAIN, dy * CURSOR_PAD_GAIN) }
    }

    fun releaseSprint() {
        if (sprint.value) {
            sprint.value = false
            sink.key(HudKeys.LEFT_CONTROL, HudKeys.LEFT_CONTROL, false)
        }
    }

    fun releaseGameplay() {
        movement.releaseAll()
        releaseSprint()
    }

    fun setEditing(on: Boolean) {
        if (on) {
            releaseGameplay()
            openPanel = null
            editCursorLayer = !lookMode
        }
        editMode = on
    }

    fun resetLayout() {
        custom = emptyMap()
        store.reset()
    }

    fun toggleSprint() {
        // Sticky left-Ctrl, moved from the old action cluster into the left panel.
        val next = !sprint.value
        sink.key(HudKeys.LEFT_CONTROL, HudKeys.LEFT_CONTROL, next)
        sprint.value = next
    }

    fun togglePanel(panel: MbePanel) {
        val opening = openPanel != panel
        if (opening) {
            // Panels are non-modal overlays: the game keeps running and the controls
            // stay usable underneath. Releasing held gameplay keys when one opens and
            // restarting the hold gestures keeps anything from sticking; closing a
            // panel leaves state (e.g. the sticky sprint) alone.
            releaseGameplay()
            holdEpoch++
        }
        openPanel = if (opening) panel else null
    }

    fun toggleMouseMode() {
        // Mouse move mode only: the camera/cursor mode keeps following the grab state.
        val next = if (mouseMode == MouseMoveMode.CLICK) MouseMoveMode.SLIDE else MouseMoveMode.CLICK
        mouseMode = next
        store.saveMouseMode(next)
    }

    // Back closes the editor or an open MBE menu instead of sending Esc to the game.
    BackHandler(enabled = editMode || openPanel != null) {
        when {
            editMode -> setEditing(false)
            else -> openPanel = null
        }
    }

    // FCL behaviour: the camera/cursor mode follows whether the game holds the pointer
    // (CursorDisabled = camera look, CursorEnabled = free cursor). The mouse-mode
    // button below never changes this.
    LaunchedEffect(grabbedNow) {
        lookMode = grabbedNow
        if (!lookMode) releaseGameplay()
    }
    DisposableEffect(sink) {
        onDispose {
            movement.releaseAll()
            releaseSprint()
        }
    }

    // Function panels are non-modal: GameTouchArea and the HUD controls stay composed
    // and usable underneath them. Only the layout editor blocks the game.
    val showGameplay = if (editMode) !editCursorLayer else lookMode
    val showCursor = if (editMode) editCursorLayer else !lookMode
    val lookDrag = if (lookMode && !editMode) lookDragCallback else null
    val cursorDrag = if (!lookMode && !editMode) cursorDragCallback else null

    CompositionLocalProvider(
        LocalTouchLookDrag provides lookDrag,
        LocalTouchCursorDrag provides cursorDrag,
    ) {
        Box(Modifier.fillMaxSize()) {
            if (!editMode) {
                GameTouchArea(
                    sink = sink,
                    lookMode = lookMode,
                    mouseMode = mouseMode,
                    sensitivity = 1f,
                    lookTap = HudKeys.MOUSE_RIGHT,
                    holdDelay = 250,
                    guiScale = 0,
                    forceUnicode = false,
                    haptics = true,
                    resolution = 1f,
                    acceleration = false,
                    invertY = false,
                    cursorSensitivity = 1f,
                    cursorPad = cursorPadHooks,
                    onFirstTouch = {
                        if (!firstTouchSeen) {
                            firstTouchSeen = true
                            onFocusInput()
                        }
                    },
                    onMouseLook = {},
                    onMouse = {},
                    onFinger = {},
                )
            } else {
                // Only the layout editor blocks the game; its backdrop swallows every
                // touch that misses the controls.
                EditBackdrop()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // The soft keyboard is an overlay for the game, not part of the HUD's
                    // safe area: typing must not squeeze the touch controls upwards.
                    .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime)),
            ) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // MBE sizes, in per-mille of the safe height (FCL percentageHeight
                    // with reference SCREEN_HEIGHT).
                    val topSize = maxHeight * 0.083f
                    val mouseWidth = topSize * 2.2f
                    val layoutWidth = topSize * 1.5f
                    val actionSize = maxHeight * 0.145f
                    val dpadSize = maxHeight * 0.5f
                    val itemSize = maxHeight * 0.073f
                    val cursorButtonSize = maxHeight * 0.160f
                    // Shift/Ctrl use the same square footprint as the left/right mouse keys.
                    val cursorKeyWidth = cursorButtonSize
                    val cursorKeyHeight = cursorButtonSize
                    val cursorPadSize = maxHeight * 0.250f
                    val panelKeySize = (maxHeight * 0.105f).coerceIn(40.dp, 56.dp)
                    val barActive = !editMode

                    // The four top-centre keys (⌨ ⇆ 💬 ≡) are packed into one centred row
                    // with a fixed small gap, so they stay compact and never overlap from
                    // 4:3 to 21:9 (MBE's ~43‰ spacing on a 20:9 screen). A custom override
                    // pins a key where the player dragged it; otherwise it follows the row.
                    val centerRow = listOf(
                        TouchItem.KEYBOARD,
                        TouchItem.PERSPECTIVE,
                        TouchItem.CHAT,
                        TouchItem.PAUSE,
                    )
                    val centerGap = 3.dp
                    val centerSpan = (maxWidth - topSize).value
                    val centerStep = if (centerSpan > 0f) (topSize + centerGap).value / centerSpan else 0f

                    fun pointOf(item: TouchItem): TouchPoint {
                        custom[item]?.let { return it }
                        val index = centerRow.indexOf(item)
                        if (index >= 0) {
                            val x = (0.5f - 1.5f * centerStep + index * centerStep).coerceIn(0f, 1f)
                            return TouchPoint(x, item.defaultY)
                        }
                        return TouchPoint(item.defaultX, item.defaultY)
                    }

                    val onDragBy: (TouchItem, Float, Float) -> Unit = { item, dx, dy ->
                        // A first drag starts from where the control is drawn: the centre row
                        // is auto-packed, so its drawn point is not the static default.
                        val base = if (custom[item] == null) custom + (item to pointOf(item)) else custom
                        custom = base.moved(item, dx, dy)
                    }
                    val onDragEnd: () -> Unit = { store.save(custom) }

                    // ---- top bar: always visible, in camera and cursor mode ------------

                    TopBarButton(
                        item = TouchItem.ESC,
                        position = pointOf(TouchItem.ESC),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "Esc",
                        description = "暂停/菜单（Esc）",
                        fontSize = 11.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            openPanel = null
                            onFocusInput()
                            tapKey(sink, HudKeys.ESCAPE)
                        },
                    )
                    TopBarButton(
                        item = TouchItem.LEFT_MENU,
                        position = pointOf(TouchItem.LEFT_MENU),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "▽",
                        description = if (openPanel == MbePanel.LEFT) {
                            "关闭左侧快捷键面板"
                        } else {
                            "打开左侧快捷键面板（键盘、T、Tab、F1/F3/F4、退格、~、Shift/Ctrl/Alt）"
                        },
                        fontSize = 15.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            onFocusInput()
                            togglePanel(MbePanel.LEFT)
                        },
                    )
                    TopBarButton(
                        item = TouchItem.LAYOUT,
                        position = pointOf(TouchItem.LAYOUT),
                        width = layoutWidth,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "布局",
                        description = "编辑按键布局",
                        fontSize = 11.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            onFocusInput()
                            setEditing(true)
                        },
                    )
                    TopBarButton(
                        item = TouchItem.KEYBOARD,
                        position = pointOf(TouchItem.KEYBOARD),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "⌨",
                        description = "显示或隐藏软键盘（直接输入）",
                        fontSize = 15.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            openPanel = null
                            onFocusInput()
                            onToggleKeyboard()
                        },
                    )
                    TopBarButton(
                        item = TouchItem.PERSPECTIVE,
                        position = pointOf(TouchItem.PERSPECTIVE),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "⇆",
                        description = "切换视角（F5）",
                        fontSize = 16.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            openPanel = null
                            onFocusInput()
                            tapKey(sink, HudKeys.F5)
                        },
                    )
                    TopBarButton(
                        item = TouchItem.CHAT,
                        position = pointOf(TouchItem.CHAT),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "💬",
                        description = "打开聊天（T）并显示软键盘",
                        fontSize = 14.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            openPanel = null
                            onFocusInput()
                            tapKey(sink, HudKeys.T)
                            onShowKeyboard()
                        },
                    )
                    TopBarButton(
                        item = TouchItem.PAUSE,
                        position = pointOf(TouchItem.PAUSE),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "≡",
                        description = "暂停菜单（Esc）",
                        fontSize = 17.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            openPanel = null
                            onFocusInput()
                            tapKey(sink, HudKeys.ESCAPE)
                        },
                    )
                    TopBarButton(
                        item = TouchItem.RIGHT_MENU,
                        position = pointOf(TouchItem.RIGHT_MENU),
                        width = topSize,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = "▼",
                        description = if (openPanel == MbePanel.RIGHT) {
                            "关闭右侧功能面板"
                        } else {
                            "打开右侧功能面板（键盘、T、Enter、Tab、方向键、Ctrl+A/C/V、F2 截图）"
                        },
                        fontSize = 15.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            onFocusInput()
                            togglePanel(MbePanel.RIGHT)
                        },
                    )
                    TopBarButton(
                        item = TouchItem.MOUSE,
                        position = pointOf(TouchItem.MOUSE),
                        width = mouseWidth,
                        height = topSize,
                        boundsWidth = maxWidth,
                        boundsHeight = maxHeight,
                        editMode = editMode,
                        interactive = barActive,
                        text = if (mouseMode == MouseMoveMode.SLIDE) "相对鼠标" else "绝对鼠标",
                        description = if (mouseMode == MouseMoveMode.SLIDE) {
                            "鼠标移动模式：相对滑动（SLIDE）。光标模式下拖动手指相对移动光标，轻点左键。点击切换为绝对点击（CLICK）"
                        } else {
                            "鼠标移动模式：绝对点击（CLICK）。光标模式下点到哪里光标就到哪里并按住左键。点击切换为相对滑动（SLIDE）"
                        },
                        fontSize = 11.sp,
                        onDragBy = onDragBy,
                        onDragEnd = onDragEnd,
                        onTap = {
                            openPanel = null
                            onFocusInput()
                            toggleMouseMode()
                        },
                    )

                    // ---- MBE gameplay layer: shown while the game holds the pointer ----
                    if (showGameplay) {
                        // Tab and F3 belong to normal gameplay; inventory/pause menus take
                        // the cursor layer and do not show them. They appear in the
                        // gameplay layout-editor layer as well.
                        TouchSlot(
                            item = TouchItem.CURSOR_TAB,
                            position = pointOf(TouchItem.CURSOR_TAB),
                            width = topSize,
                            height = topSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "Tab",
                                description = "Tab",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                style = MbeTopStyle,
                                fontSize = 11.sp,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.TAB,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CURSOR_F3,
                            position = pointOf(TouchItem.CURSOR_F3),
                            width = topSize,
                            height = topSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "F3",
                                description = "F3（调试屏幕）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                style = MbeTopStyle,
                                fontSize = 11.sp,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.F3,
                            )
                        }

                        // MBE "方向键": cross D-pad that replaced the joystick.
                        TouchSlot(
                            item = TouchItem.DPAD,
                            position = pointOf(TouchItem.DPAD),
                            width = dpadSize,
                            height = dpadSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                            dragLook = false,
                        ) {
                            MbeDpad(
                                movement = movement,
                                onFocusInput = onFocusInput,
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                releaseKey = holdEpoch,
                            )
                        }

                        // MBE "十字格": the 3×3 action cross. Up and the centre diamond are
                        // jump (space), left is attack (left mouse), right is use (right
                        // mouse) and down is sneak (left shift).
                        TouchSlot(
                            item = TouchItem.CROSS_UP,
                            position = pointOf(TouchItem.CROSS_UP),
                            width = actionSize,
                            height = actionSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "⬆",
                                description = "跳跃（Space）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.SPACE,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CROSS_LEFT,
                            position = pointOf(TouchItem.CROSS_LEFT),
                            width = actionSize,
                            height = actionSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "⚔︎",
                                description = "攻击（鼠标左键）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                releaseKey = holdEpoch,
                                mouseButton = GameSurfaceView.BUTTON_LEFT,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CROSS_CENTER,
                            position = pointOf(TouchItem.CROSS_CENTER),
                            width = actionSize,
                            height = actionSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "◇",
                                description = "跳跃（中心键，Space）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.SPACE,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CROSS_RIGHT,
                            position = pointOf(TouchItem.CROSS_RIGHT),
                            width = actionSize,
                            height = actionSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "✛",
                                description = "使用（鼠标右键）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                releaseKey = holdEpoch,
                                mouseButton = GameSurfaceView.BUTTON_RIGHT,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CROSS_DOWN,
                            position = pointOf(TouchItem.CROSS_DOWN),
                            width = actionSize,
                            height = actionSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "⬇",
                                description = "潜行（左 Shift）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.LEFT_SHIFT,
                            )
                        }

                        // MBE's inventory strip above the hotbar: inventory, swap hands, drop.
                        TouchSlot(
                            item = TouchItem.INV_E,
                            position = pointOf(TouchItem.INV_E),
                            width = itemSize,
                            height = itemSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeTapButton(
                                text = "…",
                                description = "打开背包",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                style = MbeItemStyle,
                                fontSize = 14.sp,
                                onTap = {
                                    onFocusInput()
                                    tapKey(sink, HudKeys.E)
                                },
                            )
                        }
                        TouchSlot(
                            item = TouchItem.INV_F,
                            position = pointOf(TouchItem.INV_F),
                            width = itemSize,
                            height = itemSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeTapButton(
                                text = "⇆",
                                description = "切换副手",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                style = MbeItemStyle,
                                fontSize = 14.sp,
                                onTap = {
                                    onFocusInput()
                                    tapKey(sink, HudKeys.F)
                                },
                            )
                        }
                        TouchSlot(
                            item = TouchItem.INV_Q,
                            position = pointOf(TouchItem.INV_Q),
                            width = itemSize,
                            height = itemSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeTapButton(
                                text = "♻",
                                description = "丢弃物品",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                style = MbeItemStyle,
                                fontSize = 14.sp,
                                onTap = {
                                    onFocusInput()
                                    tapKey(sink, HudKeys.Q)
                                },
                            )
                        }
                    }

                    // ---- MBE "游戏外": cursor-mode left keys, touchpad and mouse buttons ---
                    if (showCursor) {
                        // A real relative touchpad: dragging moves GameTouchArea's cursor via
                        // cursorPadHooks; a quick tap is a left click. It is not a dead square.
                        TouchSlot(
                            item = TouchItem.CURSOR_PAD,
                            position = pointOf(TouchItem.CURSOR_PAD),
                            width = cursorPadSize,
                            height = cursorPadSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeCursorPad(
                                hooks = cursorPadHooks,
                                onFocusInput = onFocusInput,
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CURSOR_SHIFT,
                            position = pointOf(TouchItem.CURSOR_SHIFT),
                            width = cursorKeyWidth,
                            height = cursorKeyHeight,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "Shift",
                                description = "左 Shift（按住）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                style = MbeCursorKeyStyle,
                                fontSize = 12.sp,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.LEFT_SHIFT,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CURSOR_CTRL,
                            position = pointOf(TouchItem.CURSOR_CTRL),
                            width = cursorKeyWidth,
                            height = cursorKeyHeight,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "Ctrl",
                                description = "左 Ctrl（按住）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                style = MbeCursorKeyStyle,
                                fontSize = 12.sp,
                                releaseKey = holdEpoch,
                                keyCode = HudKeys.LEFT_CONTROL,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CURSOR_LEFT,
                            position = pointOf(TouchItem.CURSOR_LEFT),
                            width = cursorButtonSize,
                            height = cursorButtonSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            dragCursor = true,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "左键",
                                description = "鼠标左键（按住；按住拖动可移动光标）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                style = MbeActionStyle,
                                fontSize = 15.sp,
                                releaseKey = holdEpoch,
                                mouseButton = GameSurfaceView.BUTTON_LEFT,
                            )
                        }
                        TouchSlot(
                            item = TouchItem.CURSOR_RIGHT,
                            position = pointOf(TouchItem.CURSOR_RIGHT),
                            width = cursorButtonSize,
                            height = cursorButtonSize,
                            boundsWidth = maxWidth,
                            boundsHeight = maxHeight,
                            editMode = editMode,
                            dragCursor = true,
                            onDragBy = onDragBy,
                            onDragEnd = onDragEnd,
                        ) {
                            MbeHoldButton(
                                text = "右键",
                                description = "鼠标右键（按住；按住拖动可移动光标）",
                                modifier = Modifier.fillMaxSize(),
                                interactive = !editMode,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                style = MbeActionStyle,
                                fontSize = 15.sp,
                                releaseKey = holdEpoch,
                                mouseButton = GameSurfaceView.BUTTON_RIGHT,
                            )
                        }
                    }

                    // ---- MBE side panels (fixed UI, opened by ▽ / ▼) --------------------
                    if (!editMode) {
                        val panelTop = topSize + 8.dp
                        when (openPanel) {
                            MbePanel.LEFT -> MbeLeftPanel(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 8.dp, top = panelTop),
                                keySize = panelKeySize,
                                sprintOn = sprintOn,
                                onToggleSprint = { toggleSprint() },
                                sink = sink,
                                onFocusInput = onFocusInput,
                                onToggleKeyboard = onToggleKeyboard,
                                onClose = { openPanel = null },
                            )
                            MbePanel.RIGHT -> MbeRightPanel(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 8.dp, top = panelTop),
                                keySize = panelKeySize,
                                sink = sink,
                                onFocusInput = onFocusInput,
                                onToggleKeyboard = onToggleKeyboard,
                                onClose = { openPanel = null },
                            )
                            null -> Unit
                        }
                    }

                    // ---- layout editor bar (below the top bar so every top button is reachable)
                    if (editMode) {
                        EditPanel(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = topSize + 4.dp),
                            editingCursorLayer = editCursorLayer,
                            onToggleLayer = { editCursorLayer = !editCursorLayer },
                            onReset = { resetLayout() },
                            onDone = { setEditing(false) },
                        )
                    }
                }
            }
        }
    }
}

/** A top-bar text button that is also a draggable layout item in edit mode. */
@Composable
private fun TopBarButton(
    item: TouchItem,
    position: TouchPoint,
    width: Dp,
    height: Dp,
    boundsWidth: Dp,
    boundsHeight: Dp,
    editMode: Boolean,
    interactive: Boolean,
    text: String,
    description: String,
    fontSize: TextUnit,
    onDragBy: (TouchItem, Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onTap: () -> Unit,
) {
    TouchSlot(
        item = item,
        position = position,
        width = width,
        height = height,
        boundsWidth = boundsWidth,
        boundsHeight = boundsHeight,
        editMode = editMode,
        onDragBy = onDragBy,
        onDragEnd = onDragEnd,
    ) {
        MbeTapButton(
            text = text,
            description = description,
            modifier = Modifier.fillMaxSize(),
            interactive = interactive,
            style = MbeTopStyle,
            fontSize = fontSize,
            onTap = onTap,
        )
    }
}

/**
 * Places one control at `(safeArea - size) * normalized` and, in edit mode,
 * turns the whole control into a drag handle (the control itself stops taking
 * input while editing). A white outline marks what can be dragged. Outside
 * edit mode the slot carries the shared drag-to-camera observer while the game
 * holds the pointer, unless [dragLook] disables it (the movement D-pad is a
 * movement-only control).
 */
@Composable
private fun TouchSlot(
    item: TouchItem,
    position: TouchPoint,
    width: Dp,
    height: Dp,
    boundsWidth: Dp,
    boundsHeight: Dp,
    editMode: Boolean,
    onDragBy: (TouchItem, Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    dragCursor: Boolean = false,
    dragLook: Boolean = true,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val offsetX = (boundsWidth - width) * position.x
    val offsetY = (boundsHeight - height) * position.y
    val spanX = with(density) { (boundsWidth - width).toPx() }.coerceAtLeast(1f)
    val spanY = with(density) { (boundsHeight - height).toPx() }.coerceAtLeast(1f)
    val currentDragBy by rememberUpdatedState(onDragBy)
    val currentDragEnd by rememberUpdatedState(onDragEnd)
    // Read through state so a rotation/inset change between drags (which only
    // recomposes, it does not restart this pointerInput node) normalizes by the
    // span the control is actually in now.
    val liveSpanX by rememberUpdatedState(spanX)
    val liveSpanY by rememberUpdatedState(spanY)

    val editorModifier = if (editMode) {
        Modifier
            .border(1.dp, Color(0xD9FFFFFF), RoundedCornerShape(6.dp))
            .pointerInput(item) {
                detectDragGestures(
                    onDragEnd = { currentDragEnd() },
                    onDragCancel = { currentDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentDragBy(item, dragAmount.x / liveSpanX, dragAmount.y / liveSpanY)
                    },
                )
            }
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .offset(x = offsetX, y = offsetY)
            .size(width, height)
            .then(editorModifier)
            .then(if (dragCursor) Modifier.cursorDragObserver() else Modifier)
            .then(if (dragLook) Modifier.lookDragObserver() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Dimmed, input-swallowing layer under the controls while the layout editor is
 * open. The MBE function panels do NOT use it: they are non-modal overlays with
 * no scrim, so the game and the HUD controls stay live underneath them.
 */
@Composable
private fun EditBackdrop() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
    )
}

/** Fixed Save/Reset/Layer bar of the layout editor; it is never part of the saved layout. */
@Composable
private fun EditPanel(
    modifier: Modifier,
    editingCursorLayer: Boolean,
    onToggleLayer: () -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xE61C1C1F))
            .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = if (editingCursorLayer) "拖动调整布局（光标键）" else "拖动调整布局（游戏键）",
            style = TextStyle(
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        Spacer(Modifier.width(8.dp))
        MbeTapButton(
            text = "切换",
            description = "在游戏按键与光标按键的布局之间切换",
            modifier = Modifier.size(width = 48.dp, height = 30.dp),
            style = MbePanelStyle,
            fontSize = 11.sp,
            onTap = onToggleLayer,
        )
        Spacer(Modifier.width(6.dp))
        MbeTapButton(
            text = "复位",
            description = "恢复 MBE 默认按键布局",
            modifier = Modifier.size(width = 56.dp, height = 30.dp),
            style = MbePanelStyle,
            fontSize = 12.sp,
            onTap = onReset,
        )
        Spacer(Modifier.width(6.dp))
        MbeTapButton(
            text = "完成",
            description = "保存布局并退出编辑",
            modifier = Modifier.size(width = 56.dp, height = 30.dp),
            style = MbePanelStyle,
            fontSize = 12.sp,
            onTap = onDone,
        )
    }
}

private data class MbeButtonStyle(
    val shape: RoundedCornerShape,
    val idleFill: Color,
    val pressedFill: Color,
    val idleBorder: Color,
    val pressedBorder: Color,
    val idleContent: Color,
    val pressedContent: Color,
)

// Colours follow MBE's "基岩版触控" and "背包" button styles.
private val MbeActionStyle = MbeButtonStyle(
    shape = RoundedCornerShape(6.dp),
    idleFill = Color(0x7A9A9A9A),
    pressedFill = Color(0x8FA0A0A0),
    idleBorder = Color(0x66929292),
    pressedBorder = Color(0x7CBABABA),
    idleContent = Color(0xC0000000),
    pressedContent = Color(0xF0FFFFFF),
)

private val MbeTopStyle = MbeButtonStyle(
    shape = RoundedCornerShape(4.dp),
    idleFill = Color(0x7A9A9A9A),
    pressedFill = Color(0x8F868686),
    idleBorder = Color(0x66000000),
    pressedBorder = Color(0x7CBABABA),
    idleContent = Color(0xC1000000),
    pressedContent = Color(0xF0FFFFFF),
)

private val MbeItemStyle = MbeButtonStyle(
    shape = RoundedCornerShape(0.dp),
    idleFill = Color(0x9E242424),
    pressedFill = Color(0xB3037F02),
    idleBorder = Color(0xFF575757),
    pressedBorder = Color(0xFF575757),
    idleContent = Color.White,
    pressedContent = Color.White,
)

private val MbePanelStyle = MbeButtonStyle(
    shape = RoundedCornerShape(5.dp),
    idleFill = Color(0xCC44444A),
    pressedFill = Color(0xCC8F8D8D),
    idleBorder = Color(0x66FFFFFF),
    pressedBorder = Color(0x99FFFFFF),
    idleContent = Color.White,
    pressedContent = Color.White,
)

// MBE "游戏外" (基岩版新触控) look for the cursor-mode Shift/Ctrl/Tab/F3 keys:
// rounded dark tiles with white glyphs so they stay readable over the game.
private val MbeCursorKeyStyle = MbeButtonStyle(
    shape = RoundedCornerShape(5.dp),
    idleFill = Color(0x8A535254),
    pressedFill = Color(0xCC9A9A9A),
    idleBorder = Color(0x78000000),
    pressedBorder = Color(0x78000000),
    idleContent = Color(0xF0FFFFFF),
    pressedContent = Color(0xFF1E1E1E),
)

// The MBE mouse pad square ("┼" in group 游戏外) is a real relative touchpad.
// Its drag is amplified so a comfortable swipe inside the 250‰ square still
// crosses a useful part of the screen; a quick tap sends the left button.
private const val CURSOR_PAD_GAIN = 2f
private const val CURSOR_PAD_TAP_MS = 150L
private val MbePadFill = Color(0x66535254)
private val MbePadPressedFill = Color(0x8F8D8D8D)
private val MbePadBorder = Color(0xA0000000)
private val MbePadGlyph = Color(0xB3FFFFFF)

// MBE direction style "基岩版方向键—" (BUTTON type, interval 50): the 30% keys
// are separated by 5% gaps, so the left/top column is 0..30%, the centre key
// 35..65% and the right/bottom key 70..100% of the D-pad box.
private const val MbeDpadKeyFraction = 0.30f
private const val MbeDpadNearFraction = 0.35f
private const val MbeDpadFarFraction = 0.70f
private const val MbeDpadHitFarFraction = 0.65f

private val MbeDpadFill = Color(0x7839393C)
private val MbeDpadBorder = Color(0x78000000)
private val MbeDpadContent = Color(0xA5000000)
private val MbeDpadPressedFill = Color(0x8F8D8D8D)
private val MbeDpadPressedBorder = Color(0x7C000000)
private val MbeDpadPressedContent = Color(0x9CFFFFFF)

@Composable
private fun MbeButtonChrome(
    modifier: Modifier,
    style: MbeButtonStyle,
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
private fun MbeGlyph(
    text: String,
    style: MbeButtonStyle,
    pressed: Boolean,
    fontSize: TextUnit,
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = if (pressed) style.pressedContent else style.idleContent,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
        ),
    )
}

@Composable
private fun MbeHoldButton(
    text: String,
    description: String,
    modifier: Modifier,
    sink: GameInputSink,
    onFocusInput: () -> Unit,
    interactive: Boolean = true,
    style: MbeButtonStyle = MbeActionStyle,
    fontSize: TextUnit = 25.sp,
    releaseKey: Int = 0,
    keyCode: Int? = null,
    mouseButton: Int? = null,
) {
    var pressed by remember { mutableStateOf(false) }
    val gesture = if (interactive) {
        // releaseKey is part of the key on purpose: bumping it (opening a function
        // panel) cancels a hold in progress, so its finally block sends the key-up.
        Modifier.pointerInput(sink, keyCode, mouseButton, releaseKey) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                onFocusInput()
                pressed = true
                if (keyCode != null) {
                    sink.key(keyCode, keyCode, true)
                } else {
                    sink.mouseButton(mouseButton ?: GameSurfaceView.BUTTON_LEFT, true)
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                    }
                } finally {
                    pressed = false
                    if (keyCode != null) {
                        sink.key(keyCode, keyCode, false)
                    } else {
                        sink.mouseButton(mouseButton ?: GameSurfaceView.BUTTON_LEFT, false)
                    }
                }
            }
        }
    } else {
        Modifier
    }
    MbeButtonChrome(
        modifier = modifier
            .semantics { contentDescription = description }
            .then(gesture),
        style = style,
        pressed = pressed,
    ) {
        MbeGlyph(text, style, pressed, fontSize)
    }
}

@Composable
private fun MbeTapButton(
    text: String,
    description: String,
    modifier: Modifier,
    onTap: () -> Unit,
    interactive: Boolean = true,
    style: MbeButtonStyle = MbeActionStyle,
    fontSize: TextUnit = 20.sp,
) {
    val tap by rememberUpdatedState(onTap)
    val gesture = if (interactive) {
        Modifier.pointerInput(Unit) {
            detectTapGestures { tap() }
        }
    } else {
        Modifier
    }
    MbeButtonChrome(
        modifier = modifier
            .semantics { contentDescription = description }
            .then(gesture),
        style = style,
        pressed = false,
    ) {
        MbeGlyph(text, style, false, fontSize)
    }
}

/**
 * MBE's mouse pad square ("┼" in group 游戏外): the whole tile is a relative
 * touchpad. Finger drags call [CursorTouchpadHooks.move] on the hooks installed
 * by GameTouchArea — the same cursor state that draws the CursorMark and feeds
 * the game pointer — and a quick tap calls [CursorTouchpadHooks.tap] for a left
 * click. It holds no key, so nothing can stick if the pad disappears mid-gesture.
 */
@Composable
private fun MbeCursorPad(
    hooks: CursorTouchpadHooks,
    onFocusInput: () -> Unit,
    modifier: Modifier,
    interactive: Boolean,
) {
    var pressed by remember { mutableStateOf(false) }
    val gesture = if (interactive) {
        Modifier.pointerInput(hooks) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                onFocusInput()
                pressed = true
                val slop = viewConfiguration.touchSlop
                var moved = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        val delta = change.position - change.previousPosition
                        if (delta != Offset.Zero) {
                            hooks.move(delta.x * CURSOR_PAD_GAIN, delta.y * CURSOR_PAD_GAIN)
                        }
                        if ((change.position - down.position).getDistance() > slop) moved = true
                        if (!change.pressed) {
                            if (!moved && change.uptimeMillis - down.uptimeMillis <= CURSOR_PAD_TAP_MS) {
                                hooks.tap()
                            }
                            break
                        }
                    }
                } finally {
                    pressed = false
                }
            }
        }
    } else {
        Modifier
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .semantics { contentDescription = "鼠标触控板：拖动相对移动光标，轻点左键" }
            .clip(shape)
            .background(if (pressed) MbePadPressedFill else MbePadFill)
            .border(1.5.dp, MbePadBorder, shape)
            .then(gesture),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = "┼",
            style = TextStyle(
                color = MbePadGlyph,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

/**
 * MBE's "方向键" cross D-pad: up, left, right and down keys laid out in the
 * 3x3 grid of the MbeDpadKeyFraction/MbeDpadNearFraction/MbeDpadFarFraction
 * MBE geometry, with the decorative centre diamond. Any finger on the pad maps
 * to the W/A/S/D keys of the cell it is in, so corners (and two arrows held by
 * two fingers) move diagonally. One gesture block owns the whole pad: it sends
 * only key transitions through [MovementKeys] and releases every key when the
 * gesture ends, is cancelled, the pad loses interactivity (edit mode), the
 * cursor mode hides it, or the composable is disposed.
 */
@Composable
private fun MbeDpad(
    movement: MovementKeys,
    onFocusInput: () -> Unit,
    modifier: Modifier,
    interactive: Boolean,
    releaseKey: Int = 0,
) {
    var held by remember { mutableStateOf(emptySet<Int>()) }

    val gesture = if (interactive) {
        // Keying on releaseKey lets opening a function panel cancel a held D-pad
        // gesture; its finally block releases every W/A/S/D key it pressed.
        Modifier.pointerInput(movement, releaseKey) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                onFocusInput()
                val span = size
                val width = span.width.toFloat()
                val height = span.height.toFloat()
                val pointers = HashMap<PointerId, Set<Int>>()

                fun publish() {
                    val codes = HashSet<Int>()
                    for (keys in pointers.values) codes += keys
                    held = codes
                    movement.hold(codes)
                }

                pointers[down.id] = dpadDirectionsAt(down.position, width, height)
                publish()
                try {
                    while (pointers.isNotEmpty()) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            change.consume()
                            if (change.pressed) {
                                pointers[change.id] =
                                    dpadDirectionsAt(change.position, width, height)
                            } else {
                                pointers.remove(change.id)
                            }
                        }
                        publish()
                    }
                } finally {
                    pointers.clear()
                    held = emptySet()
                    movement.releaseAll()
                }
            }
        }
    } else {
        Modifier
    }

    BoxWithConstraints(
        modifier = modifier
            .semantics {
                contentDescription = "方向键：上 W、下 S、左 A、右 D，按在斜角可斜向移动"
            }
            .then(gesture),
    ) {
        val keySize = maxWidth * MbeDpadKeyFraction
        val near = maxWidth * MbeDpadNearFraction
        val far = maxWidth * MbeDpadFarFraction

        // Pure visuals: the gesture block above owns all input for the pad.
        DpadKey(
            glyph = "▲",
            modifier = Modifier
                .offset(x = near, y = 0.dp)
                .size(keySize),
            pressed = HudKeys.W in held,
        )
        DpadKey(
            glyph = "◀",
            modifier = Modifier
                .offset(x = 0.dp, y = near)
                .size(keySize),
            pressed = HudKeys.A in held,
        )
        DpadKey(
            glyph = "◆",
            modifier = Modifier
                .offset(x = near, y = near)
                .size(keySize),
            pressed = false,
        )
        DpadKey(
            glyph = "▶",
            modifier = Modifier
                .offset(x = far, y = near)
                .size(keySize),
            pressed = HudKeys.D in held,
        )
        DpadKey(
            glyph = "▼",
            modifier = Modifier
                .offset(x = near, y = far)
                .size(keySize),
            pressed = HudKeys.S in held,
        )
    }
}

/** Which axis-aligned W/A/S/D keys a touch at [position] inside the D-pad holds. */
private fun dpadDirectionsAt(position: Offset, width: Float, height: Float): Set<Int> {
    if (width <= 0f || height <= 0f) return emptySet()
    val x = position.x / width
    val y = position.y / height
    val keys = HashSet<Int>(2)
    if (y < MbeDpadNearFraction) {
        keys += HudKeys.W
    } else if (y > MbeDpadHitFarFraction) {
        keys += HudKeys.S
    }
    if (x < MbeDpadNearFraction) {
        keys += HudKeys.A
    } else if (x > MbeDpadHitFarFraction) {
        keys += HudKeys.D
    }
    return keys
}

@Composable
private fun DpadKey(
    glyph: String,
    modifier: Modifier,
    pressed: Boolean,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (pressed) MbeDpadPressedFill else MbeDpadFill)
            .border(
                2.7.dp,
                if (pressed) MbeDpadPressedBorder else MbeDpadBorder,
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = glyph,
            style = TextStyle(
                color = if (pressed) MbeDpadPressedContent else MbeDpadContent,
                fontSize = if (pressed) 20.sp else 25.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

private fun tapKey(sink: GameInputSink, code: Int) {
    sink.key(code, code, true)
    sink.key(code, code, false)
}

/**
 * Holds the movement keys W/A/S/D through the same input queue as the rest of
 * the controls. [hold] takes the complete set the D-pad currently wants held
 * and sends only the press/release transitions, so diagonals are simply two
 * keys in the set and a finger moving between cells never leaves a key stuck.
 */
internal class MovementKeys(private val sink: GameInputSink) {
    private val down = HashSet<Int>()

    fun hold(codes: Set<Int>) {
        for (code in down.toList()) {
            if (code !in codes) {
                down -= code
                sink.key(code, code, false)
            }
        }
        for (code in codes) {
            if (down.add(code)) {
                sink.key(code, code, true)
            }
        }
    }

    fun releaseAll() {
        if (down.isEmpty()) return
        down.toList().forEach { code ->
            sink.key(code, code, false)
        }
        down.clear()
    }
}
