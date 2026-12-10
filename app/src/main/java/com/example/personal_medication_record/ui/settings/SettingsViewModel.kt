package com.example.personal_medication_record.ui.settings

import androidx.lifecycle.ViewModel
import com.example.personal_medication_record.data.reminder.MedicationReminderScheduler
import com.example.personal_medication_record.data.settings.AppSettings
import com.example.personal_medication_record.data.settings.AppSettingsRepository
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

    fun setLowSupplyAlertEnabled(
        // 남은 기간 알림(7·3·1일) 기능을 활성화할지 여부
        enabled: Boolean,
    ) {
        settingsRepository.setLowSupplyAlertEnabled(enabled)
    }
}
