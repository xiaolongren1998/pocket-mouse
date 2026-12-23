package com.pocketmouse.hid

/**
 * 构造 4 字节基础鼠标报告：Buttons、X、Y、Wheel。
 * 无 Report ID，sendReport 的 id 参数固定为 0。
 * 超出 int8 合法范围（-127..127）的位移/滚轮必须拆分为多个报告。
 */
object HidReportBuilder {

    const val REPORT_ID = 0
    const val REPORT_SIZE = 4
    val VALUE_RANGE = -127..127

    fun build(buttons: Int, x: Int = 0, y: Int = 0, wheel: Int = 0): ByteArray {
        require(buttons in 0x00..0x07) { "Invalid buttons mask: $buttons" }
        require(x in VALUE_RANGE) { "x out of range: $x" }
        require(y in VALUE_RANGE) { "y out of range: $y" }
        require(wheel in VALUE_RANGE) { "wheel out of range: $wheel" }
        return byteArrayOf(
            buttons.toByte(),
            x.toByte(),
            y.toByte(),
            wheel.toByte()
        )
    }

    fun encode(report: MouseReport): ByteArray =
        build(report.buttons, report.x, report.y, report.wheel)

    /**
     * 将位移拆分为每个轴都在 -127..127 内的多个相对移动报告，保留当前按键位。
     */
    fun splitMove(buttons: Int, dx: Int, dy: Int): List<MouseReport> {
        require(buttons in 0x00..0x07) { "Invalid buttons mask: $buttons" }
        val reports = ArrayList<MouseReport>()
        var remainingX = dx
        var remainingY = dy
        while (remainingX != 0 || remainingY != 0) {
            val stepX = remainingX.coerceIn(VALUE_RANGE)
            val stepY = remainingY.coerceIn(VALUE_RANGE)
            reports += MouseReport(buttons = buttons, x = stepX, y = stepY, wheel = 0)
            remainingX -= stepX
            remainingY -= stepY
        }
        return reports
    }

    /**
     * 将滚轮位移拆分为多个报告，保留当前按键位。
     */
    fun splitWheel(buttons: Int, wheel: Int): List<MouseReport> {
        require(buttons in 0x00..0x07) { "Invalid buttons mask: $buttons" }
        val reports = ArrayList<MouseReport>()
        var remaining = wheel
        while (remaining != 0) {
            val step = remaining.coerceIn(VALUE_RANGE)
            reports += MouseReport(buttons = buttons, x = 0, y = 0, wheel = step)
            remaining -= step
        }
        return reports
    }
}
