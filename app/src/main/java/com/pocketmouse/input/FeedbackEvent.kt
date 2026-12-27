package com.pocketmouse.input

/** 需要向用户确认的离散输入事件，由 UI 层转换为触觉/短音反馈。 */
enum class FeedbackEvent {
    BUTTON_DOWN,
    BUTTON_UP,
    SCROLL_NOTCH,
    DRAG_LOCKED,
    DRAG_UNLOCKED
}
