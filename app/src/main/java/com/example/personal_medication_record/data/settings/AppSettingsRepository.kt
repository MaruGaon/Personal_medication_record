package com.example.personal_medication_record.data.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 사용자가 옵션 화면에서 변경할 수 있는 앱 설정 값. */
data class AppSettings(
    // 미복용 재알림 간격(분). 0이면 재알림을 사용하지 않는다.
    val repeatIntervalMinutes: Int = DEFAULT_REPEAT_INTERVAL_MINUTES,
    // 복용 완료 시 남은 기간(7·3·1일) 안내 알림 사용 여부
    val lowSupplyAlertEnabled: Boolean = true,
) {
    companion object {
        const val DEFAULT_REPEAT_INTERVAL_MINUTES = 5
        val SUPPORTED_REPEAT_MINUTES = listOf(5, 10, 15, 30, 0)
    }
}

/** SharedPreferences 기반으로 앱 옵션을 저장하고 실시간 StateFlow로 공개한다. */
@Singleton
class AppSettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableSettings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = mutableSettings.asStateFlow()

    fun current(): AppSettings = mutableSettings.value

    fun setRepeatIntervalMinutes(
        // 저장할 미복용 재알림 간격(분, 0이면 재알림 꺼짐)
        minutes: Int,
    ) {
        val sanitized = if (minutes in AppSettings.SUPPORTED_REPEAT_MINUTES) {
            minutes
        } else {
            AppSettings.DEFAULT_REPEAT_INTERVAL_MINUTES
        }
        preferences.edit { putInt(KEY_REPEAT_INTERVAL_MINUTES, sanitized) }
        mutableSettings.value = mutableSettings.value.copy(repeatIntervalMinutes = sanitized)
    }

    fun setLowSupplyAlertEnabled(
        // 남은 복용 일수(7·3·1일) 안내 알림 사용 여부
        enabled: Boolean,
    ) {
        preferences.edit { putBoolean(KEY_LOW_SUPPLY_ALERT_ENABLED, enabled) }
        mutableSettings.value = mutableSettings.value.copy(lowSupplyAlertEnabled = enabled)
    }

    private fun readSettings(): AppSettings {
        val rawMinutes = preferences.getInt(KEY_REPEAT_INTERVAL_MINUTES, AppSettings.DEFAULT_REPEAT_INTERVAL_MINUTES)
        val minutes = if (rawMinutes in AppSettings.SUPPORTED_REPEAT_MINUTES) {
            rawMinutes
        } else {
            AppSettings.DEFAULT_REPEAT_INTERVAL_MINUTES
        }
        return AppSettings(
            repeatIntervalMinutes = minutes,
            lowSupplyAlertEnabled = preferences.getBoolean(KEY_LOW_SUPPLY_ALERT_ENABLED, true),
        )
    }

    private companion object {
        const val PREFS_NAME = "app_settings"
        const val KEY_REPEAT_INTERVAL_MINUTES = "repeat_interval_minutes"
        const val KEY_LOW_SUPPLY_ALERT_ENABLED = "low_supply_alert_enabled"
    }
}
