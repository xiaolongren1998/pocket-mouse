package com.pocketmouse.hid

/**
 * 报告发送通道。由蓝牙层实现（BluetoothHidDevice.sendReport）。
 * 实现必须同步返回本次发送是否被系统接受。
 */
interface ReportTransport {
    val isReady: Boolean
    fun sendRaw(report: ByteArray): Boolean
}

/**
 * 维护按键状态并生成/发送报告。
 * - 移动与滚轮报告保留当前按下的按键位，避免拖拽中移动释放按钮。
 * - 按键状态变更总是发送完整的 down/up 报告。
 * - 发送失败时不推进按键状态；releaseAll 无论发送结果如何都会清理本地按键状态。
 *
 * 本类非线程安全，调用方需保证串行访问（当前由 HidDeviceManager 的单线程发送器保证）。
 */
class MouseReportSender(private val transport: ReportTransport) {

    var heldButtons: Int = 0
        private set

    fun move(dx: Int, dy: Int): Boolean {
        val reports = HidReportBuilder.splitMove(heldButtons, dx, dy)
        return sendAll(reports)
    }

    fun scroll(wheel: Int): Boolean {
        val reports = HidReportBuilder.splitWheel(heldButtons, wheel)
        return sendAll(reports)
    }

    fun buttonDown(button: MouseButton): Boolean {
        val nextMask = heldButtons or button.mask
        if (nextMask == heldButtons) return true
        val sent = send(HidReportBuilder.build(buttons = nextMask))
        if (sent) heldButtons = nextMask
        return sent
    }

    fun buttonUp(button: MouseButton): Boolean {
        val nextMask = heldButtons and button.mask.inv()
        if (nextMask == heldButtons) return true
        val sent = send(HidReportBuilder.build(buttons = nextMask))
        if (sent) heldButtons = nextMask
        return sent
    }

    fun click(button: MouseButton): Boolean {
        if (!buttonDown(button)) return false
        return buttonUp(button)
    }

    /**
     * 发送全释放报告（best effort），并强制清理本地按键状态。
     */
    fun releaseAll(): Boolean {
        val sent = send(HidReportBuilder.build(buttons = 0))
        heldButtons = 0
        return sent
    }

    /**
     * 连接已断开时清理本地按键状态，不再尝试发送。
     */
    fun reset() {
        heldButtons = 0
    }

    private fun sendAll(reports: List<MouseReport>): Boolean {
        for (report in reports) {
            if (!send(HidReportBuilder.encode(report))) return false
        }
        return true
    }

    private fun send(report: ByteArray): Boolean {
        check(report.size == HidReportBuilder.REPORT_SIZE) { "Report must be 4 bytes" }
        if (!transport.isReady) return false
        return transport.sendRaw(report)
    }
}
