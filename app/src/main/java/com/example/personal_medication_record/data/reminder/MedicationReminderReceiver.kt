package com.example.personal_medication_record.data.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.personal_medication_record.data.local.MedicationRepository
import com.example.personal_medication_record.data.local.MedicationScheduleWorker
import com.example.personal_medication_record.domain.medication.MedicationSchedule
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

@AndroidEntryPoint
class MedicationReminderReceiver : BroadcastReceiver() {
    // 수신 이벤트 뒤 Room 일정과 시스템 알림의 예약을 맞추는 스케줄러.
    @Inject lateinit var reminders: MedicationReminderScheduler
    // 알림 버튼으로 넘어온 실제 복용 시각을 Room에 반영하는 저장소.
    @Inject lateinit var repository: MedicationRepository

    // AlarmManager·재부팅·시간 변경·알림 버튼 이벤트를 받는다. 복용 완료 요청은 Room에 먼저 반영한 뒤 시스템 예약을 다시 계산한다.
    override fun onReceive(
        // 브로드캐스트를 전달받은 컨텍스트
        context: Context,
        // 수신된 알람·재부팅·알림 완료 액션이 담긴 인텐트
        intent: Intent,
    ) {
        // 수신한 인텐트의 동작 이름. 복용 완료, 일반 예약 갱신, 재부팅 등을 구분한다.
        val action = intent.action ?: return
        // DB에 저장된 복약 회차의 고유 ID
        val recordId = when (action) {
            MedicationReminderScheduler.ActionTaken -> intent.data?.lastPathSegment?.toLongOrNull() ?: return
            MedicationReminderScheduler.ActionRefresh, MedicationReminderScheduler.ActionNextDay,
            MedicationReminderScheduler.ActionMidnight,
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> null
            else -> return
        }
        // 알림에서 복용 완료를 누른 실제 시각(ms)
        val tappedAt = System.currentTimeMillis()
        // 재시도가 자정이나 시간대 변경 뒤에 실행되어도 버튼을 누른 날짜를 사용한다.
        val tappedDate = MedicationSchedule.dateAt(tappedAt)
        // 재부팅 뒤 당일 미복용 알림을 다시 보여 줄지 여부
        val restore = action == Intent.ACTION_BOOT_COMPLETED
        // 화면 수명과 분리해 사용하는 애플리케이션 컨텍스트
        val app = context.applicationContext
        // 처리가 끝나면 완료해야 할 비동기 브로드캐스트 토큰
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            // 저장이 끝난 뒤 알림 갱신만 실패한 경우 완료 요청을 다시 보내지 않는다.
            var completionHandled = recordId == null
            try {
                withTimeout(8.seconds) {
                    if (recordId != null) {
                        repository.completeFromReminder(recordId, tappedAt, tappedDate)
                        completionHandled = true
                    }
                    reminders.refresh(restoreNotifications = restore)
                }
            } catch (error: Exception) {
                if (recordId != null && !completionHandled) {
                    Log.w("MedicationReminder", "Completion was interrupted; requesting a retry", error)
                    try {
                        MedicationScheduleWorker.enqueueReminderCompletion(app, recordId, tappedAt, tappedDate)
                    } catch (enqueueError: Exception) {
                        Log.e("MedicationReminder", "Could not enqueue reminder completion", enqueueError)
                    }
                } else {
                    Log.w("MedicationReminder", "Reminder refresh failed; requesting schedule recovery", error)
                    MedicationScheduleWorker.enqueueRecovery(app, restoreNotifications = restore)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
