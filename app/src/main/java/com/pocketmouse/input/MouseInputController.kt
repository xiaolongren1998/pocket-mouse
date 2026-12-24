package com.pocketmouse.input

/**
 * 文档 docs/03 定义的输入控制器接口。
 * 语义事件由手势/按钮层产生，转换为 MouseCommand 后经 MouseCommandSink 发出。
 */
interface MouseInputController {
    fun onTouchMove(dxPx: Float, dyPx: Float, deltaTimeMs: Long)
    fun onTap()
    fun onRightClick()
    fun onScroll(delta: Float)
    fun onLongPressDragStart()
    fun onDragMove(dxPx: Float, dyPx: Float, deltaTimeMs: Long)
    fun onDragEnd()
    fun onLockedDragToggle()
    fun releaseAll()
}
