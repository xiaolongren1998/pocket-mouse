package com.pocketmouse.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "mouse_settings")

object MouseSettingsCodec {
    fun accelerationFromString(value: String?): AccelerationMode = when (value) {
        "OFF" -> AccelerationMode.OFF
        "ENHANCED" -> AccelerationMode.ENHANCED
        else -> AccelerationMode.STANDARD
    }

    fun accelerationToString(mode: AccelerationMode): String = mode.name

    fun handednessFromString(value: String?): Handedness =
        if (value == "LEFT") Handedness.LEFT else Handedness.RIGHT

    fun handednessToString(handedness: Handedness): String = handedness.name

    fun inputModeFromString(value: String?): InputMode =
        if (value == "AIR_MOUSE") InputMode.AIR_MOUSE else InputMode.TOUCHPAD

    fun inputModeToString(mode: InputMode): String = mode.name
}

/**
 * 本地设置约束（docs/06）：数值范围合法，且长按拖拽与锁定拖拽至少保留一项开启。
 */
object MouseSettingsValidator {
    fun clamp(input: MouseSettings): MouseSettings {
        val longPress = input.longPressDragEnabled
        val locked = input.lockedDragEnabled
        val (effectiveLongPress, effectiveLocked) = if (!longPress && !locked) {
            true to false
        } else {
            longPress to locked
        }
        return input.copy(
            sensitivity = input.sensitivity.coerceIn(0.4f, 2.5f),
            scrollSensitivity = input.scrollSensitivity.coerceIn(0.5f, 2.0f),
            longPressDragEnabled = effectiveLongPress,
            lockedDragEnabled = effectiveLocked
        )
    }
}

interface SettingsRepository {
    val settings: Flow<MouseSettings>
    suspend fun update(transform: (MouseSettings) -> MouseSettings)
    suspend fun reset()
}

class DataStoreSettingsRepository(context: Context) : SettingsRepository {

    private val dataStore = context.applicationContext.settingsDataStore

    override val settings: Flow<MouseSettings> = dataStore.data.map { prefs ->
        val defaults = MouseSettings()
        MouseSettingsValidator.clamp(
            MouseSettings(
                inputMode = MouseSettingsCodec.inputModeFromString(prefs[KEY_INPUT_MODE]),
                sensitivity = prefs[KEY_SENSITIVITY]?.coerceIn(0.4f, 2.5f) ?: defaults.sensitivity,
                accelerationMode = MouseSettingsCodec.accelerationFromString(prefs[KEY_ACCELERATION]),
                scrollSensitivity = prefs[KEY_SCROLL_SENSITIVITY]?.coerceIn(0.5f, 2.0f)
                    ?: defaults.scrollSensitivity,
                tapToClickEnabled = prefs[KEY_TAP_TO_CLICK] ?: defaults.tapToClickEnabled,
                hapticFeedbackEnabled = prefs[KEY_HAPTIC_FEEDBACK] ?: defaults.hapticFeedbackEnabled,
                soundFeedbackEnabled = prefs[KEY_SOUND_FEEDBACK] ?: defaults.soundFeedbackEnabled,
                keepScreenOnInMousePage = prefs[KEY_KEEP_SCREEN_ON] ?: defaults.keepScreenOnInMousePage,
                handedness = MouseSettingsCodec.handednessFromString(prefs[KEY_HANDEDNESS]),
                longPressDragEnabled = prefs[KEY_LONG_PRESS_DRAG] ?: defaults.longPressDragEnabled,
                lockedDragEnabled = prefs[KEY_LOCKED_DRAG] ?: defaults.lockedDragEnabled
            )
        )
    }

    override suspend fun update(transform: (MouseSettings) -> MouseSettings) {
        val current = settings.first()
        val next = MouseSettingsValidator.clamp(transform(current))
        dataStore.edit { prefs ->
            prefs[KEY_INPUT_MODE] = MouseSettingsCodec.inputModeToString(next.inputMode)
            prefs[KEY_SENSITIVITY] = next.sensitivity
            prefs[KEY_ACCELERATION] = MouseSettingsCodec.accelerationToString(next.accelerationMode)
            prefs[KEY_SCROLL_SENSITIVITY] = next.scrollSensitivity
            prefs[KEY_TAP_TO_CLICK] = next.tapToClickEnabled
            prefs[KEY_HAPTIC_FEEDBACK] = next.hapticFeedbackEnabled
            prefs[KEY_SOUND_FEEDBACK] = next.soundFeedbackEnabled
            prefs[KEY_KEEP_SCREEN_ON] = next.keepScreenOnInMousePage
            prefs[KEY_HANDEDNESS] = MouseSettingsCodec.handednessToString(next.handedness)
            prefs[KEY_LONG_PRESS_DRAG] = next.longPressDragEnabled
            prefs[KEY_LOCKED_DRAG] = next.lockedDragEnabled
        }
    }

    override suspend fun reset() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val KEY_INPUT_MODE = stringPreferencesKey("input_mode")
        val KEY_SENSITIVITY = floatPreferencesKey("sensitivity")
        val KEY_ACCELERATION = stringPreferencesKey("acceleration_mode")
        val KEY_SCROLL_SENSITIVITY = floatPreferencesKey("scroll_sensitivity")
        val KEY_TAP_TO_CLICK = booleanPreferencesKey("tap_to_click_enabled")
        val KEY_HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback_enabled")
        val KEY_SOUND_FEEDBACK = booleanPreferencesKey("sound_feedback_enabled")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_HANDEDNESS = stringPreferencesKey("handedness")
        val KEY_LONG_PRESS_DRAG = booleanPreferencesKey("long_press_drag_enabled")
        val KEY_LOCKED_DRAG = booleanPreferencesKey("locked_drag_enabled")
    }
}
