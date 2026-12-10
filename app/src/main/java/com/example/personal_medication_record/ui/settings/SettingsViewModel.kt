package com.example.personal_medication_record.ui.settings

import androidx.lifecycle.ViewModel
import com.example.personal_medication_record.data.reminder.MedicationReminderScheduler
import com.example.personal_medication_record.data.settings.AppSettings
import com.example.personal_medication_record.data.settings.AppSettingsRepository
import com.example.personal_medication_record.data.settings.AppThemeMode
import com.example.personal_medication_record.data.settings.HomeMedicationSortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** 옵션 화면의 설정 상태를 노출하고 변경 시 알림·아이콘 갱신을 요청한다. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val reminderScheduler: MedicationReminderScheduler,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = settingsRepository.settings

    fun setRepeatIntervalMinutes(
        // 새로 저장할 재알림 간격(분 단위, 0이면 재알림 사용 안 함)
        minutes: Int,
    ) {
        settingsRepository.setRepeatIntervalMinutes(minutes)
        reminderScheduler.requestRefresh()
    }

    fun setLowSupplyAlertDays(
        // 남은 기간 안내 알림을 보낼 기준일 집합(14·7·5·3·1 중 선택, 비어 있으면 끄기)
        days: Set<Int>,
    ) {
        settingsRepository.setLowSupplyAlertDays(days)
    }

    fun setHideMedicationNameInNotification(
        // 알림에서 약 이름을 숨길지 여부(프라이버시 모드)
        enabled: Boolean,
    ) {
        settingsRepository.setHideMedicationNameInNotification(enabled)
        reminderScheduler.requestRefresh(restoreNotifications = true)
    }

    fun prepareNotificationChannel() {
        reminderScheduler.ensureChannel()
    }

    fun setHomeMedicationSortOrder(
        // 홈 화면 약 목록에 적용할 정렬 방식(미복용순 / 시간순)
        order: HomeMedicationSortOrder,
    ) {
        settingsRepository.setHomeMedicationSortOrder(order)
    }

    fun setThemeMode(
        // 앱 전체에 적용할 화면 테마 모드(시스템 설정 / 라이트 / 다크)
        mode: AppThemeMode,
    ) {
        settingsRepository.setThemeMode(mode)
    }
}
