package com.example.personal_medication_record.data.local

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.example.personal_medication_record.domain.medication.MedicationSchedule
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface MedicationScheduleDependencies {
    // WorkManager가 직접 생성한 Worker가 Hilt의 앱 전역 Repository를 가져오는 진입점이다.
    fun medicationRepository(): MedicationRepository
}

class MedicationScheduleWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    // WorkManager가 복용 완료를 재시도하거나 현재 DB 기준으로 일정과 알림을 갱신한다.
    override suspend fun doWork(): Result {
        // 완료 재시도 작업에만 회차 ID가 있다.
        val recordId = inputData.getLong(CompletionRecordId, 0)
        return try {
            // WorkManager 실행 중 복약 상태와 일정 갱신을 호출할 앱 전역 저장소.
            val repository = EntryPointAccessors.fromApplication(applicationContext, MedicationScheduleDependencies::class.java)
                .medicationRepository()
            if (recordId > 0) {
                // 재시도에서도 사용자가 버튼을 누른 시각과 날짜를 그대로 기록한다.
                val tappedAt = inputData.getLong(CompletionTappedAt, 0)
                val tappedDate = inputData.getString(CompletionTappedDate) ?: return Result.failure()
                if (tappedAt <= 0) return Result.failure()
                // DB 완료 반영 후 시스템 알림 제거·알람 재예약·아이콘 갱신이 끝난 뒤 Result.success()를 반환한다.
                repository.completeFromReminder(recordId, tappedAt, tappedDate, requestRefresh = true)
            } else {
                repository.reconcileSchedules(inputData.getBoolean(RestoreNotifications, false))
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("MedicationSchedule", "Could not process medication background work", error)
            Result.retry()
        }
    }

    companion object {
        // 재부팅 복구에서 알림을 다시 표시할지 전달하는 입력 키
        private const val RestoreNotifications = "restore_notifications"
        // 알림 완료 재시도에 필요한 회차 ID와 실제 탭 시각·날짜의 입력 키
        private const val CompletionRecordId = "completion_record_id"
        private const val CompletionTappedAt = "completion_tapped_at"
        private const val CompletionTappedDate = "completion_tapped_date"

        // 방송 처리를 마치기 전에 회차별 완료 재시도 요청이 WorkManager에 저장되도록 기다린다.
        internal suspend fun enqueueReminderCompletion(
            // WorkManager 인스턴스를 조회할 컨텍스트
            context: Context,
            // 알림에서 복용 완료로 처리할 회차 ID
            recordId: Long,
            // 사용자가 알림 완료 버튼을 누른 시각(ms)
            tappedAt: Long,
            // 사용자가 알림 완료 버튼을 누른 현지 날짜(yyyy-MM-dd)
            tappedDate: String,
        ) {
            // 재실행에 필요한 원래 탭 정보를 작업과 함께 보관한다.
            val request = OneTimeWorkRequestBuilder<MedicationScheduleWorker>()
                .setInputData(workDataOf(
                    CompletionRecordId to recordId,
                    CompletionTappedAt to tappedAt,
                    CompletionTappedDate to tappedDate,
                )).build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "medication-reminder-complete:$recordId", ExistingWorkPolicy.KEEP, request,
            ).await()
        }

        // 수신기나 스케줄러에서 갱신에 실패하면 고유 작업으로 현재 예약을 복구한다.
        internal fun enqueueRecovery(
            // WorkManager 인스턴스를 조회할 컨텍스트
            context: Context,
            // 재부팅 복구 시 알림을 다시 표시할지 여부
            restoreNotifications: Boolean = false,
        ) {
            // WorkManager에 등록할 복구 또는 정기 일정 작업 사양.
            val request = OneTimeWorkRequestBuilder<MedicationScheduleWorker>().setInputData(workDataOf(
                RestoreNotifications to restoreNotifications,
            )).build()
            // 복구 작업 중복을 막기 위한 고유 작업 키
            val key = if (restoreNotifications) "boot" else "refresh"
            try {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    "medication-reminder-recovery:$key", ExistingWorkPolicy.KEEP, request,
                )
            } catch (error: RuntimeException) {
                Log.e("MedicationSchedule", "Could not enqueue reminder recovery", error)
            }
        }

        // 앱 초기화에서 호출한다. 다음 현지 자정을 첫 실행 기준으로 잡고 하루 간격의 보충 작업을 등록한다.
        fun enqueue(
            // WorkManager 인스턴스를 조회할 컨텍스트
            context: Context,
        ) {
            // 정기 작업의 첫 실행 기준인 다음 자정을 계산할 현재 시각.
            val now = System.currentTimeMillis()
            // 첫 정기 일정 보충 작업을 시작할 다음 날 0시의 시각(ms)
            val midnight = MedicationSchedule.nextMidnightAfter(now)
            // WorkManager에 등록할 복구 또는 정기 일정 작업 사양.
            val request = PeriodicWorkRequestBuilder<MedicationScheduleWorker>(1, TimeUnit.DAYS)
                .setInitialDelay((midnight - now).coerceAtLeast(0), TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "medication-schedule-reconcile", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
