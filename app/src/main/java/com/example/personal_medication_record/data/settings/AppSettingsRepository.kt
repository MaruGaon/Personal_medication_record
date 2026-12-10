package com.example.personal_medication_record.data.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 앱 전체 화면 테마 모드. */
enum class AppThemeMode {
    // 기기의 시스템 다크 모드 설정을 따른다.
    SYSTEM,
    // 항상 밝은(라이트) 테마를 사용한다.
    LIGHT,
    // 항상 어두운(다크) 테마를 사용한다.
    DARK,
}

/** 홈 화면 약 목록의 정렬 기준. */
enum class HomeMedicationSortOrder {
    // 아직 복용하지 않은 약을 위에, 복용 완료한 약을 아래에 배치한다(같은 상태끼리는 예정 시각순).
    UNTAKEN_FIRST,
    // 복용 여부와 관계없이 예정 시각순으로 배치한다.
    SCHEDULED_TIME,
}

/** 사용자가 옵션 화면에서 변경할 수 있는 앱 설정 값. */
data class AppSettings(
    // 미복용 재알림 간격(분). 0이면 재알림을 사용하지 않는다.
    val repeatIntervalMinutes: Int = DEFAULT_REPEAT_INTERVAL_MINUTES,
    // 복용 완료 시 안내 알림을 띄울 남은 기간 기준일 집합(비어 있으면 알림 사용 안 함)
    val lowSupplyAlertDays: Set<Int> = DEFAULT_LOW_SUPPLY_ALERT_DAYS,
    // 알림에 약 이름을 숨기고 일반 문구로 표시할지 여부(프라이버시 모드)
    val hideMedicationNameInNotification: Boolean = false,
    // 홈 화면 약 목록 정렬 방식(미복용순 / 시간순)
    val homeMedicationSortOrder: HomeMedicationSortOrder = HomeMedicationSortOrder.UNTAKEN_FIRST,
    // 앱 화면 테마 모드(시스템 설정 / 라이트 / 다크)
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
) {
    companion object {
        const val DEFAULT_REPEAT_INTERVAL_MINUTES = 5
        val SUPPORTED_REPEAT_MINUTES = listOf(5, 10, 15, 30, 0)
        val SUPPORTED_LOW_SUPPLY_ALERT_DAYS = listOf(14, 7, 5, 3, 1)
        val DEFAULT_LOW_SUPPLY_ALERT_DAYS = setOf(7, 3, 1)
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

    fun setLowSupplyAlertDays(
        // 남은 기간 안내 알림을 보낼 기준일 집합(14·7·5·3·1 중 선택, 비어 있으면 끄기)
        days: Set<Int>,
    ) {
        val sanitized = AppSettings.SUPPORTED_LOW_SUPPLY_ALERT_DAYS.filter { it in days }.toSet()
        preferences.edit {
            putString(KEY_LOW_SUPPLY_ALERT_DAYS, sanitized.sortedDescending().joinToString(","))
            putBoolean(KEY_LOW_SUPPLY_ALERT_ENABLED, sanitized.isNotEmpty())
        }
        mutableSettings.value = mutableSettings.value.copy(lowSupplyAlertDays = sanitized)
    }

    fun setHideMedicationNameInNotification(
        // 알림에서 약 이름을 숨길지 여부(프라이버시 모드)
        enabled: Boolean,
    ) {
        preferences.edit { putBoolean(KEY_HIDE_MEDICATION_NAME_IN_NOTIFICATION, enabled) }
        mutableSettings.value = mutableSettings.value.copy(hideMedicationNameInNotification = enabled)
    }

    fun setHomeMedicationSortOrder(
        // 홈 화면 약 목록에 적용할 정렬 방식(미복용순 / 시간순)
        order: HomeMedicationSortOrder,
    ) {
        preferences.edit { putString(KEY_HOME_SORT_ORDER, order.name) }
        mutableSettings.value = mutableSettings.value.copy(homeMedicationSortOrder = order)
    }

    fun setThemeMode(
        // 앱 전체에 적용할 화면 테마 모드(시스템 설정 / 라이트 / 다크)
        mode: AppThemeMode,
    ) {
        preferences.edit { putString(KEY_THEME_MODE, mode.name) }
        mutableSettings.value = mutableSettings.value.copy(themeMode = mode)
    }

    private fun readSettings(): AppSettings {
        val rawMinutes = preferences.getInt(KEY_REPEAT_INTERVAL_MINUTES, AppSettings.DEFAULT_REPEAT_INTERVAL_MINUTES)
        val minutes = if (rawMinutes in AppSettings.SUPPORTED_REPEAT_MINUTES) {
            rawMinutes
        } else {
            AppSettings.DEFAULT_REPEAT_INTERVAL_MINUTES
        }
        val lowSupplyDays = if (preferences.contains(KEY_LOW_SUPPLY_ALERT_DAYS)) {
            preferences.getString(KEY_LOW_SUPPLY_ALERT_DAYS, "").orEmpty()
                .split(',')
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in AppSettings.SUPPORTED_LOW_SUPPLY_ALERT_DAYS }
                .toSet()
        } else if (preferences.getBoolean(KEY_LOW_SUPPLY_ALERT_ENABLED, true)) {
            AppSettings.DEFAULT_LOW_SUPPLY_ALERT_DAYS
        } else {
            emptySet()
        }
        val rawOrder = preferences.getString(KEY_HOME_SORT_ORDER, null)
        val sortOrder = HomeMedicationSortOrder.entries.firstOrNull { it.name == rawOrder }
            ?: HomeMedicationSortOrder.UNTAKEN_FIRST
        val rawTheme = preferences.getString(KEY_THEME_MODE, null)
        val themeMode = AppThemeMode.entries.firstOrNull { it.name == rawTheme }
            ?: AppThemeMode.SYSTEM
        return AppSettings(
            repeatIntervalMinutes = minutes,
            lowSupplyAlertDays = lowSupplyDays,
            hideMedicationNameInNotification = preferences.getBoolean(KEY_HIDE_MEDICATION_NAME_IN_NOTIFICATION, false),
            homeMedicationSortOrder = sortOrder,
            themeMode = themeMode,
        )
    }

    private companion object {
        const val PREFS_NAME = "app_settings"
        const val KEY_REPEAT_INTERVAL_MINUTES = "repeat_interval_minutes"
        const val KEY_LOW_SUPPLY_ALERT_ENABLED = "low_supply_alert_enabled"
        const val KEY_LOW_SUPPLY_ALERT_DAYS = "low_supply_alert_days"
        const val KEY_HIDE_MEDICATION_NAME_IN_NOTIFICATION = "hide_medication_name_in_notification"
        const val KEY_HOME_SORT_ORDER = "home_sort_order"
        const val KEY_THEME_MODE = "theme_mode"
    }
}
