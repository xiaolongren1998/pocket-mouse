package com.pocketmouse.input

/**
 * 命令消费端。由 HidDeviceManager 实现，避免 input/ 层反向依赖蓝牙层。
 */
interface MouseCommandSink {
    fun accept(command: MouseCommand)
}
