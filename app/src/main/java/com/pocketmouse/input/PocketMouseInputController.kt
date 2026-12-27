package com.pocketmouse.input

import com.pocketmouse.data.InputMode
import com.pocketmouse.data.MouseSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 输入总控：把触控事件/语义输入转换为 MouseCommand 并派发到 MouseCommandSink。
 * 实现 docs/03 的 MouseInputController 接口，同时支持 Compose 触控流水线的 handle(TouchEvent)。
 *
 * 冲突优先级（docs/06）：
 * 1. 未连接：不发送任何输入；断连时强制释放并清理拖拽状态
 * 2. 锁定拖拽：移动优先，屏蔽 tap
 * 3. 双指滚动：优先于单指光标移动
 * 4. 长按拖拽识别：超过阈值后不再触发 tap
 * 5. tap/double tap 在手势结束后统一判定
 */
class PocketMouseInputController(
    private val sink: MouseCommandSink,
    initialSettings: MouseSettings = MouseSettings(),
    gestureConfig: GestureConfig = GestureConfig(),
    private val feedbackListener: (FeedbackEvent) -> Unit = {}
) : MouseInputController {

    private var settings: MouseSettings = initialSettings
    private var connected = true
    private var gestureDetector = GestureDetector(
        gestureConfig.copy(longPressDragEnabled = initialSettings.longPressDragEnabled)
    )
    private val motionEngine = CursorMotionEngine(initialSettings)
    private val scrollController = ScrollController(initialSettings)
    private val dragController = DragController()

    private val _dragMode = MutableStateFlow(DragMode.IDLE)
    val dragModeState: StateFlow<DragMode> = _dragMode.asStateFlow()

    private val _leftButtonDown = MutableStateFlow(false)
    val leftButtonDown: StateFlow<Boolean> = _leftButtonDown.asStateFlow()

    val isLocked: Boolean get() = dragController.isLocked
    val dragMode: DragMode get() = dragController.mode

    fun setSettings(newSettings: MouseSettings) {
        settings = newSettings
        gestureDetector = GestureDetector(
            GestureConfig(longPressDragEnabled = newSettings.longPressDragEnabled)
        )
        motionEngine.updateSettings(newSettings)
        scrollController.updateSettings(newSettings)
    }

    fun setConnected(isConnected: Boolean) {
        if (connected == isConnected) return
        connected = isConnected
        resetTransientState()
        if (!isConnected) forceRelease()
    }

    fun handle(event: TouchEvent): List<MouseCommand> {
        if (!connected) return emptyList()
        val commands = process(gestureDetector.handle(event))
        dispatch(commands)
        return commands
    }

    fun onTimeTick(timeMs: Long): List<MouseCommand> {
        if (!connected) return emptyList()
        val commands = process(gestureDetector.onTimeTick(timeMs))
        dispatch(commands)
        return commands
    }

    /** 断连、页面离开或取消时调用：释放按键并清理所有手势/拖拽状态。 */
    fun forceRelease(): List<MouseCommand> {
        val commands = dragController.forceRelease() + MouseCommand.ReleaseAll
        resetTransientState()
        dispatch(commands)
        return commands
    }

    override fun onTouchMove(dxPx: Float, dyPx: Float, deltaTimeMs: Long) {
        if (connected) dispatch(moveCommands(dxPx, dyPx, deltaTimeMs))
    }

    /**
     * 原生模式传感器输入：把相对旋转角度换算为虚拟像素，复用同一套灵敏度/加速度/余数逻辑。
     * 仅当操作模式为 [InputMode.AIR_MOUSE] 时生效。
     */
    fun onAirMouseRotation(delta: AirRotationDelta, deltaTimeMs: Long) {
        if (!connected || settings.inputMode != InputMode.AIR_MOUSE) return
        if (delta.isZero) return
        val dxPx = delta.horizontalDeg * AIR_MOUSE_PIXELS_PER_DEGREE
        val dyPx = delta.verticalDeg * AIR_MOUSE_PIXELS_PER_DEGREE
        dispatch(moveCommands(dxPx, dyPx, deltaTimeMs))
    }

    companion object {
        /** 1° 转动对应的虚拟像素；配合 BASE_GAIN 与灵敏度得到最终 HID 位移。 */
        const val AIR_MOUSE_PIXELS_PER_DEGREE = 16f
    }

    override fun onTap() {
        if (connected && settings.tapToClickEnabled) {
            dispatch(clickCommands(MouseButton.LEFT))
        }
    }

    override fun onRightClick() {
        if (connected) dispatch(clickCommands(MouseButton.RIGHT))
    }

    /** 独立左右键按钮的按下/释放，用于按真实按下时长输出按钮状态。 */
    fun onButtonDown(button: MouseButton) {
        if (connected) dispatch(listOf(MouseCommand.ButtonDown(button)))
    }

    fun onButtonUp(button: MouseButton) {
        if (connected) dispatch(listOf(MouseCommand.ButtonUp(button)))
    }

    override fun onScroll(delta: Float) {
        if (!connected) return
        val wheel = scrollController.toWheel(delta)
        if (wheel != 0) dispatch(listOf(MouseCommand.Scroll(wheel)))
    }

    override fun onLongPressDragStart() {
        if (!connected) return
        dispatch(dragController.onLongPressCandidate() + dragController.onDragStart())
    }

    override fun onDragMove(dxPx: Float, dyPx: Float, deltaTimeMs: Long) {
        if (!connected || !dragController.isDragMoveAllowed) return
        dispatch(moveCommands(dxPx, dyPx, deltaTimeMs))
    }

    override fun onDragEnd() {
        if (connected) dispatch(dragController.onDragEnd())
    }

    override fun onLockedDragToggle() {
        if (!connected || !settings.lockedDragEnabled) return
        val previousLocked = dragController.isLocked
        dispatch(dragController.toggleLockedDrag())
        if (dragController.isLocked != previousLocked) {
            feedbackListener(
                if (dragController.isLocked) FeedbackEvent.DRAG_LOCKED else FeedbackEvent.DRAG_UNLOCKED
            )
        }
    }

    override fun releaseAll() {
        forceRelease()
    }

    private fun process(gestures: List<Gesture>): List<MouseCommand> {
        val commands = mutableListOf<MouseCommand>()
        for (gesture in gestures) {
            // 锁定拖拽时屏蔽 tap，避免移动过程被普通点击处理器干扰
            if (dragController.isLocked && (gesture is Gesture.Tap || gesture is Gesture.DoubleTap)) {
                continue
            }
            when (gesture) {
                is Gesture.CursorMove -> commands += moveCommands(
                    gesture.dxPx, gesture.dyPx, gesture.deltaTimeMs
                )

                is Gesture.DragMove -> {
                    if (dragController.isDragMoveAllowed) {
                        commands += moveCommands(gesture.dxPx, gesture.dyPx, gesture.deltaTimeMs)
                    }
                }

                is Gesture.Scroll -> {
                    val wheel = scrollController.toWheel(gesture.deltaPx)
                    if (wheel != 0) commands += MouseCommand.Scroll(wheel)
                }

                Gesture.Tap -> {
                    if (settings.tapToClickEnabled) commands += clickCommands(MouseButton.LEFT)
                }

                // 第一次 Tap 已发出第一下点击，DoubleTap 只补发第二下，构成一次双击；
                // 关闭触控区单击时双击同样不触发点击
                Gesture.DoubleTap -> if (settings.tapToClickEnabled) {
                    commands += clickCommands(MouseButton.LEFT)
                }

                Gesture.LongPressDragCandidate -> commands += dragController.onLongPressCandidate()
                Gesture.DragStart -> commands += dragController.onDragStart()
                Gesture.DragEnd -> commands += dragController.onDragEnd()
                Gesture.LongPressDragCancelled -> commands += dragController.onLongPressCancelled()
            }
        }
        return commands
    }

    private fun moveCommands(dxPx: Float, dyPx: Float, deltaTimeMs: Long): List<MouseCommand> {
        val delta = motionEngine.map(dxPx, dyPx, deltaTimeMs)
        return if (delta.dx != 0 || delta.dy != 0) {
            listOf(MouseCommand.Move(delta.dx, delta.dy))
        } else {
            emptyList()
        }
    }

    private fun clickCommands(button: MouseButton): List<MouseCommand> = listOf(
        MouseCommand.ButtonDown(button),
        MouseCommand.ButtonUp(button)
    )

    private fun resetTransientState() {
        gestureDetector.reset()
        motionEngine.reset()
        scrollController.reset()
    }

    private fun dispatch(commands: List<MouseCommand>) {
        for (command in commands) {
            when (command) {
                is MouseCommand.ButtonDown -> {
                    if (command.button == MouseButton.LEFT) _leftButtonDown.value = true
                    feedbackListener(FeedbackEvent.BUTTON_DOWN)
                }
                is MouseCommand.ButtonUp -> {
                    if (command.button == MouseButton.LEFT) _leftButtonDown.value = false
                    feedbackListener(FeedbackEvent.BUTTON_UP)
                }
                is MouseCommand.Scroll -> feedbackListener(FeedbackEvent.SCROLL_NOTCH)
                MouseCommand.ReleaseAll -> _leftButtonDown.value = false
                else -> Unit
            }
            sink.accept(command)
        }
        _dragMode.value = dragController.mode
    }
}
