package com.pocketmouse.ui

import android.content.Context
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import com.pocketmouse.input.FeedbackEvent

/**
 * 应急鼠标的脱离视觉反馈：每个离散事件短震，可选系统短音。
 * 用户视线在电脑上，手机不能依赖屏幕提示来确认点击/滚动是否生效。
 * 按下与释放使用不同强度，接近实体按键触感；不做长震，避免连点拖沓。
 */
class FeedbackPlayer(context: Context) : AutoCloseable {

    private val appContext = context.applicationContext
    @Suppress("DEPRECATION")
    private val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var closed = false

    fun play(event: FeedbackEvent, hapticEnabled: Boolean, soundEnabled: Boolean) {
        if (closed) return
        if (hapticEnabled) vibrate(event)
        if (soundEnabled) {
            runCatching { audioManager?.playSoundEffect(soundEffect(event)) }
        }
    }

    private fun vibrate(event: FeedbackEvent) {
        val effect = vibrator ?: return
        if (!effect.hasVibrator()) return
        val (durationMs, amplitude) = when (event) {
            FeedbackEvent.BUTTON_DOWN -> 8L to 70
            FeedbackEvent.BUTTON_UP -> 5L to 35
            FeedbackEvent.SCROLL_NOTCH -> 4L to 25
            FeedbackEvent.DRAG_LOCKED -> 28L to 100
            FeedbackEvent.DRAG_UNLOCKED -> 14L to 55
        }
        runCatching {
            effect.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
        }
    }

    private fun soundEffect(event: FeedbackEvent): Int = when (event) {
        FeedbackEvent.BUTTON_DOWN, FeedbackEvent.BUTTON_UP -> AudioManager.FX_KEY_CLICK
        FeedbackEvent.SCROLL_NOTCH -> AudioManager.FX_KEY_CLICK
        FeedbackEvent.DRAG_LOCKED, FeedbackEvent.DRAG_UNLOCKED -> AudioManager.FX_KEYPRESS_STANDARD
    }

    override fun close() {
        closed = true
        runCatching { vibrator?.cancel() }
    }
}
