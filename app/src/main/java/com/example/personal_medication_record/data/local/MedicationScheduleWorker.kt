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
    // WorkManager가 일일 보충 또는 수신 실패 복구 시 실행한다. 복용 버튼 요청이 있으면 먼저 반영하고 일정과 알림을 다시 계산한다.
    override suspend fun doWork(): Result = try {
        // WorkManager 실행 중 복약 상태와 일정 갱신을 호출할 앱 전역 저장소.
        val repository = EntryPointAccessors.fromApplication(applicationContext, MedicationScheduleDependencies::class.java)
            .medicationRepository()
        // DB에 저장된 복약 회차의 고유 ID
        val recordId = inputData.getLong(RecordId, 0)
        if (recordId > 0) {
            repository.completeFromReminder(recordId, inputData.getLong(TappedAt, 0))
        }
        repository.reconcileSchedules(inputData.getBoolean(RestoreNotifications, false))
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.e("MedicationSchedule", "Could not reconcile medication schedules", error)
        Result.retry()
    }

    companion object {
        // 복구 작업에 전달할 복약 회차 ID의 입력 키
        private const val RecordId = "record_id"
        // 복용 완료 버튼을 누른 시각의 입력 키
        private const val TappedAt = "tapped_at"
        // 재부팅 복구에서 알림을 다시 표시할지 전달하는 입력 키
        private const val RestoreNotifications = "restore_notifications"

        // 알림 갱신이나 수신기 처리가 실패했을 때 호출한다. 회차별 또는 갱신 종류별 고유 작업으로 중복 예약을 줄인다.
        internal fun enqueueRecovery(
            context: Context,
            recordId: Long? = null,
            tappedAt: Long = 0,
            restoreNotifications: Boolean = false,
        ) {
            // WorkManager에 등록할 복구 또는 정기 일정 작업 사양.
            val request = OneTimeWorkRequestBuilder<MedicationScheduleWorker>().setInputData(workDataOf(
                RecordId to (recordId ?: 0L),
                TappedAt to tappedAt,
                RestoreNotifications to restoreNotifications,
            )).build()
            // 복구 작업 중복을 막기 위한 고유 작업 키
            val key = recordId?.toString() ?: if (restoreNotifications) "boot" else "refresh"
            WorkManager.getInstance(context).enqueueUniqueWork(
                "medication-reminder-recovery:$key", ExistingWorkPolicy.KEEP, request,
            )
        }

        // 앱 초기화에서 호출한다. 다음 현지 자정을 첫 실행 기준으로 잡고 하루 간격의 보충 작업을 등록한다.
        fun enqueue(context: Context) {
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
