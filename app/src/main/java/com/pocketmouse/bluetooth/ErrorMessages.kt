package com.pocketmouse.bluetooth

/**
 * 错误码到用户提示文案的映射（docs/03 §6、docs/06 §6）。
 */
object ErrorMessages {

    fun messageFor(code: String?): String? = when (code) {
        ErrorCodes.API_UNSUPPORTED -> "Android 版本不满足要求（需 API 28 及以上）"
        ErrorCodes.NO_BLUETOOTH -> "设备没有可用蓝牙"
        ErrorCodes.PERMISSION_DENIED -> "需要“附近设备”权限才能连接蓝牙电脑"
        ErrorCodes.BT_DISABLED -> "请先打开手机蓝牙"
        ErrorCodes.HID_PROXY_UNAVAILABLE -> "HID 蓝牙服务暂不可用，请返回前台重试或运行兼容性检测"
        ErrorCodes.HID_REGISTER_FAILED -> "HID 注册失败，可重试"
        ErrorCodes.DISCOVERABILITY_CANCELLED -> "可发现性已取消，可重新发起连接"
        ErrorCodes.BOND_TIMEOUT -> "请在电脑蓝牙设置中重试"
        ErrorCodes.HID_NOT_CONNECTED -> "已完成配对，正在等待电脑建立鼠标连接"
        ErrorCodes.SEND_REPORT_FAILED -> "输入发送失败，请检查连接并重试"
        ErrorCodes.APP_BACKGROUND_UNREGISTERED -> "App 退到后台被系统注销，返回前台会自动恢复；若未连上请点「重新连接」"
        ErrorCodes.UNKNOWN -> "发生未知错误，可在设备页查看诊断信息"
        else -> null
    }
}
