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

    fun setRepeatIntervalMinutes(minutes: Int) {
        settingsRepository.setRepeatIntervalMinutes(minutes)
        reminderScheduler.requestRefresh()
    }

    fun setLowSupplyAlertEnabled(enabled: Boolean) {
        settingsRepository.setLowSupplyAlertEnabled(enabled)
    }
}
