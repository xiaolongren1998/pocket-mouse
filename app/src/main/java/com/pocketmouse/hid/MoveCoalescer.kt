package com.pocketmouse.hid

/**
 * 约 60Hz 上报合帧器：把同一时间窗内的多个相对位移合并为一次 HID 报告，
 * 降低 BLE 发送队列深度与抖动，不丢失任何位移计数。
 *
 * 窗口到期即冲刷，不额外平滑坐标；离散事件（按键/滚轮/释放）发送前先冲刷，
 * 保证位移与按钮状态的先后顺序。
 * 非线程安全，须由单线程发送执行器串行调用。
 */
class MoveCoalescer(
    private val intervalMs: Long = DEFAULT_INTERVAL_MS,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private var pendingX = 0
    private var pendingY = 0
    private var windowStartMs = -1L

    val hasPending: Boolean get() = pendingX != 0 || pendingY != 0

    /**
     * 追加位移并返回处理方式：
     * - `delayMs == 0` 且 `(dx != 0 || dy != 0)`：立即发送返回的合并位移
     * - `delayMs > 0`：已累积，调用方需在 delayMs 后调用 [drain] 冲刷
     * - `delayMs == 0` 且 `dx == 0 && dy == 0`：无需发送
     */
    fun accumulate(dx: Int, dy: Int): MoveFlush {
        if (dx == 0 && dy == 0) return MoveFlush.EMPTY
        pendingX += dx
        pendingY += dy
        val now = clockMs()
        if (windowStartMs < 0) windowStartMs = now
        val elapsed = now - windowStartMs
        return if (elapsed >= intervalMs) drain() else MoveFlush(0, 0, intervalMs - elapsed)
    }

    /** 取出并清空当前挂起位移；离散事件发送前调用以保证顺序。 */
    fun drain(): MoveFlush {
        val result = if (hasPending) MoveFlush(pendingX, pendingY, 0L) else MoveFlush.EMPTY
        pendingX = 0
        pendingY = 0
        windowStartMs = -1L
        return result
    }

    fun clear() {
        drain()
    }

    data class MoveFlush(val dx: Int, val dy: Int, val delayMs: Long) {
        companion object {
            val EMPTY = MoveFlush(0, 0, 0L)
        }
    }

    companion object {
        /** 约 60Hz，与常见 BLE 连接间隔匹配，避免发送队列堆积。 */
        const val DEFAULT_INTERVAL_MS = 16L
    }
}
