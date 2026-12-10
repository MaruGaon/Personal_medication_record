package com.example.personal_medication_record.data.local

import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.dao.IntakeRecordWithItems
import com.example.personal_medication_record.data.local.dao.MedicationDao
import com.example.personal_medication_record.data.reminder.MedicationReminderScheduler
import com.example.personal_medication_record.domain.medication.DailyIntakeSummary
import com.example.personal_medication_record.domain.medication.GroupRemainingPeriod
import com.example.personal_medication_record.domain.medication.MedicationDateBounds
import com.example.personal_medication_record.domain.medication.MedicationNameHistory
import com.example.personal_medication_record.domain.medication.MedicationEditDetails
import com.example.personal_medication_record.domain.medication.MedicationOccurrence
import com.example.personal_medication_record.domain.medication.MedicationOccurrenceItem
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.domain.medication.MedicationRegistrationItem
import com.example.personal_medication_record.domain.medication.MedicationScheduleOverview
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 홈·약 입력·기록 ViewModel과 알림 작업이 개인 복약 데이터에 접근하는 진입점이다.
 * Room 결과를 화면이 공유하는 도메인 모델로 변환하고, 쓰기가 성공하면 필요한 시스템 알림 갱신을 요청한다.
 */
@Singleton
class MedicationRepository @Inject constructor(
    // 복약 설정과 이력을 읽거나 트랜잭션으로 갱신하는 Room 진입점.
    private val dao: MedicationDao,
    // Room 쓰기 후 시스템 알림과 예약을 다시 계산하는 스케줄러.
    private val reminders: MedicationReminderScheduler,
) {
    // AddMedicationViewModel의 저장 요청을 DAO의 등록 트랜잭션에 전달한다. 성공 후 묶음 ID를 반환하고 알림을 다시 계산한다.
    suspend fun register(
        // 새로 등록할 약 묶음의 이름·기간·요일·시각·구성약 정보
        registration: MedicationRegistration,
    ): Long = writeSchedule {
        dao.registerMedication(registration, System.currentTimeMillis())
    }

    // EditMedicationViewModel이 선택한 카드의 회차 ID로 편집 양식을 채울 때 호출한다. 취소된 회차와 삭제된 묶음은 오류로 처리한다.
    // 양식에는 회차 생성 당시의 스냅샷 대신 현재 묶음의 요일·시간·구성약을 전달한다.
    suspend fun getMedicationForEdit(
        // 편집할 약 묶음을 찾기 위한 기준 회차 ID
        recordId: Long,
    ): MedicationEditDetails = withContext(Dispatchers.IO) {
        // 사용자가 선택했거나 Room 관계 조회에서 받은 복약 회차 행.
        val record = dao.getIntake(recordId)?.record ?: throw MedicationEditException(R.string.edit_record_missing)
        if (record.cancelledAt != null) throw MedicationEditException(R.string.edit_record_cancelled)
        // 약 묶음과 하위 복약 설정을 함께 조회한 원본 데이터
        val source = dao.getGroupWithSchedule(record.groupId) ?: throw MedicationEditException(R.string.edit_group_missing)
        if (source.group.deletedAt != null) throw MedicationEditException(R.string.edit_group_deleted)
        // 수정 시 기존 남은 회차를 UI에서도 동일하게 검증하기 위해 현재 이후 예정 회차 수를 계산한다.
        val now = System.currentTimeMillis()
        // 오늘 날짜의 미복용 경과 회차를 구분하기 위한 현지 날짜 키
        val today = com.example.personal_medication_record.domain.medication.MedicationSchedule.dateAt(now)
        // 예정 날짜·시각 문자열을 밀리초 시각으로 엄격하게 해석하는 포맷터
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }
        // 해당 약 묶음에 속한 전체 복약 회차 목록
        val records = dao.getGroupRecords(source.group.id)
        // 현재 시각 이후로 아직 복용·취소되지 않은 예정 회차 수
        val futureCount = records.count {
            it.takenAt == null && it.cancelledAt == null &&
                requireNotNull(format.parse("${it.scheduledDate} ${it.scheduledTime}")).time >= now
        }
        // 이미 복용 완료 처리된 유효 회차 수
        val completed = records.count { it.takenAt != null && it.cancelledAt == null }
        // 오늘 이미 예정 시각이 지났지만 아직 미복용 상태로 남아 있는 회차 수
        val pendingToday = records.count {
            it.scheduledDate == today && it.takenAt == null && it.cancelledAt == null &&
                requireNotNull(format.parse("${it.scheduledDate} ${it.scheduledTime}")).time < now
        }
        // 수정 폼의 회차 상한 검증에 전달할 남은 예정 회차 수
        val remainingIntakeCount = source.group.totalIntakeCount?.let { (it - completed - pendingToday).coerceAtLeast(0) } ?: futureCount
        MedicationEditDetails(source.group.name, source.group.supplyDays,
            source.weekdays.map { it.isoDay }.toSet(), source.times.map { it.time }.sorted(),
            source.items.sortedBy { it.id }.map {
                MedicationRegistrationItem(it.medicineName, it.doseAmount, it.doseUnit, it.catalogItemId)
            },
            remainingIntakeCount = remainingIntakeCount)
    }

    // EditMedicationViewModel의 저장 요청을 DAO에 전달한다. 트랜잭션이 성공하면 변경된 일정으로 알림을 갱신한다.
    suspend fun updateMedication(
        // 수정할 약 묶음을 식별하는 기준 회차 ID
        recordId: Long,
        // 수정 양식에서 제출한 복약 설정과 추가·차감 일수
        registration: MedicationRegistration,
    ) = writeSchedule {
        dao.updateMedicationFromRecord(recordId, registration, System.currentTimeMillis())
    }

    // 정기 WorkManager 및 복구 작업에서 호출한다. 스케줄러가 미복용 보충과 시스템 알림 재예약을 같은 갱신 흐름에서 처리한다.
    suspend fun reconcileSchedules(
        // 재부팅 복구 등에서 시스템 알림을 다시 표시할지 여부
        restoreNotifications: Boolean = false,
    ) =
        reminders.refresh(restoreNotifications = restoreNotifications, reconcile = true)

    // HomeViewModel이 오늘 카드의 복용 버튼을 누른 시각과 상태를 저장할 때 호출한다. DB 반영 후 알림을 갱신한다.
    suspend fun setTaken(
        // 복용 상태를 변경할 회차 ID
        recordId: Long,
        // 복용 완료로 표시할지 여부 (false면 미복용으로 되돌림)
        taken: Boolean,
        // 복용 상태를 변경한 시각(ms)
        changedAt: Long = System.currentTimeMillis(),
    ) {
        writeSchedule {
            dao.setTakenAndReconcile(recordId, taken, changedAt)
        }
        if (taken) {
            reminders.notifyLowSupplyIfNeeded(recordId, com.example.personal_medication_record.domain.medication.MedicationSchedule.dateAt(changedAt))
        }
    }

    // HomeViewModel의 삭제 확인 이후 호출한다. 회차를 기준으로 묶음을 보관 처리하고 취소된 일정의 알림을 제거한다.
    suspend fun archiveMedication(
        // 보관 처리할 약 묶음의 기준 회차 ID
        recordId: Long,
        // 삭제(보관) 요청이 확정된 시각(ms)
        deletedAt: Long,
    ) = writeSchedule {
        dao.archiveMedicationFromRecord(recordId, deletedAt)
    }

    // 알림의 실제 탭 시각을 저장한다. 필요한 경우 시스템 알림·알람·아이콘 갱신이 끝날 때까지 기다린다.
    internal suspend fun completeFromReminder(
        // 알림에서 완료 처리할 회차 ID
        recordId: Long,
        // 사용자가 알림 완료 버튼을 누른 시각(ms)
        tappedAt: Long,
        // 사용자가 알림 완료 버튼을 누른 현지 날짜(yyyy-MM-dd)
        tappedDate: String,
        // DB 반영 후 시스템 알림·알람·아이콘을 즉시 동기 갱신할지 여부
        requestRefresh: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        reminders.withScheduleLock {
            dao.completeFromReminder(recordId, tappedAt, tappedDate, System.currentTimeMillis())
        }
        reminders.notifyLowSupplyIfNeeded(recordId, tappedDate)
        // refresh()도 같은 refreshLock을 사용하므로 락을 해제한 뒤 동기적으로 완료까지 대기한다.
        if (requestRefresh) reminders.refresh()
    }

    // 앱 초기화 및 홈 범위 조회 전에 날짜가 지난 회차를 보충한다.
    internal suspend fun prepareSchedules() = writeSchedule {
        dao.reconcileSchedules(System.currentTimeMillis())
    }

    // DB를 변경하는 동안 알림 표시와 아이콘 전환을 기다리게 하고, 변경 결과를 다시 읽도록 요청한다.
    private suspend fun <T> writeSchedule(
        // 스케줄 락 안에서 실행할 DB 쓰기 작업
        change: suspend () -> T,
    ): T = withContext(Dispatchers.IO) {
        reminders.withScheduleLock {
            try {
                change()
            } finally {
                reminders.requestRefresh()
            }
        }
    }

    // HomeViewModel이 날짜 줄의 시작·끝 범위를 관찰할 때 사용한다. 같은 경계가 반복 전달되는 경우를 걸러낸다.
    fun observeHomeDateBounds(): Flow<MedicationDateBounds> =
        dao.observeIntakeDateBounds().distinctUntilChanged().flowOn(Dispatchers.IO)

    /** 현재 DB 경계만 읽는다. 화면의 초기 빈 상태로 범위를 판단하지 않는다. */
    // 홈 달력으로 날짜를 직접 고를 때 Room에서 현재 경계를 한 번 읽어 이동 대상을 보정한다.
    suspend fun getHomeDateBounds(): MedicationDateBounds = withContext(Dispatchers.IO) {
        dao.observeIntakeDateBounds().first()
    }

    // 홈 상세 팝업에 표시할 시작과 남은 기간을 읽는다.
    suspend fun getScheduleOverview(
        // 상세 정보를 조회할 회차 ID
        recordId: Long,
        // 남은 예정일 계산 기준이 되는 오늘 날짜(yyyy-MM-dd)
        today: String,
    ): MedicationScheduleOverview? =
        withContext(Dispatchers.IO) { dao.getScheduleOverview(recordId, today) }

    // 홈 카드의 남은 일수 표시에 사용할 활성 약 묶음별 기준일 이후 남은 복용 일수를 관찰한다.
    fun observeActiveGroupRemainingPeriods(
        // 남은 복용 예정일을 집계할 시작 기준 날짜(yyyy-MM-dd)
        fromDate: String,
    ): Flow<List<GroupRemainingPeriod>> =
        dao.observeActiveGroupRemainingPeriods(fromDate).distinctUntilChanged().flowOn(Dispatchers.IO)

    // HistoryViewModel의 월 변경·날짜 갱신에서 호출한다. 월 시작일 이상, 다음 달 시작일 미만 범위에서 기준일 이하 날짜의 예정·완료 회차 수를 관찰한다.
    fun observeMonthlyIntakeSummaries(
        // 조회할 연도
        year: Int,
        // 조회할 월(1..12)
        month: Int,
        // 집계 상한이 되는 기준 날짜(yyyy-MM-dd)
        asOfDate: String,
    ): Flow<List<DailyIntakeSummary>> {
        // from은 선택 월 첫날이며 until은 월별 집계에서 제외할 배타적 종료일이다.
        val (from, until) = monthDateRange(year, month)
        return dao.observeDailyCalendarCounts(from, until, asOfDate)
            .map { rows -> rows.map { DailyIntakeSummary(it.date, it.scheduledDoses, it.takenDoses) } }
            .flowOn(Dispatchers.IO)
    }

    // HistoryViewModel의 최근 복용 목록용이다. 선택 월과 별개로 실제 복용을 마친 최신 다섯 회차를 관찰한다.
    fun observeRecentIntakes(): Flow<List<MedicationOccurrence>> =
        dao.observeRecentIntakes(limit = 5).map(::toOccurrences).flowOn(Dispatchers.IO)

    // 선택한 달에 상관없이 현재 복용 중인 약과 과거 복용 약을 관찰한다.
    fun observeMedicationNames(
        // 현재 복용 중 여부를 판단할 기준 날짜(yyyy-MM-dd)
        today: String,
    ): Flow<List<MedicationNameHistory>> =
        dao.observeMedicationNames(today).distinctUntilChanged().flowOn(Dispatchers.IO)

    // HomeViewModel이 날짜 전후의 약 목록 캐시를 구독할 때 호출한다. 날짜 키를 검증하고 미복용을 보충한 뒤 Room 범위 Flow를 연결한다.
    fun observeHomeMedicationsInRange(
        // 조회 범위 시작 날짜(포함, yyyy-MM-dd)
        fromDate: String,
        // 조회 범위 종료 날짜(미포함, yyyy-MM-dd)
        toDateExclusive: String,
    ): Flow<List<MedicationOccurrence>> = flow {
        // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
        listOf(fromDate, toDateExclusive).forEach { date ->
            // 현재 읽거나 처리 중인 위치
            val position = ParsePosition(0)
            require(format.parse(date, position) != null && position.index == date.length) { "유효하지 않은 조회 날짜입니다." }
        }
        require(fromDate < toDateExclusive)
        prepareSchedules()
        emitAll(dao.observeIntakesInRange(fromDate, toDateExclusive).map(::toOccurrences))
    }.flowOn(Dispatchers.IO)

    // 홈과 기록 화면이 공통으로 사용하는 도메인 모델을 만든다. 표시 이름과 복용량은 회차와 구성약에 저장된 스냅샷에서 읽는다.
    private fun toOccurrences(
        // 도메인 모델로 변환할 회차 및 구성약 스냅샷 목록
        records: List<IntakeRecordWithItems>,
    ): List<MedicationOccurrence> = records.map { source ->
        // 사용자가 선택했거나 Room 관계 조회에서 받은 복약 회차 행.
        val record = source.record
        MedicationOccurrence(record.groupId, record.id, record.scheduledDate, record.scheduledTime,
            record.groupNameSnapshot, record.takenAt != null, source.items.sortedBy { it.id }.map {
                MedicationOccurrenceItem(it.medicineNameSnapshot, it.doseAmountSnapshot, it.doseUnitSnapshot)
            }, takenAt = record.takenAt, isArchived = source.isArchived)
    }
}

// 월별 집계에서 사용할 시작일과 배타적 종료일을 만든다. 연말에는 다음 해 1월을 상한으로 사용한다.
private fun monthDateRange(
    // 조회할 연도(1..9999)
    year: Int,
    // 조회할 월(1..12)
    month: Int,
): Pair<String, String> {
    require(year in 1..9999 && month in 1..12)
    // 선택 월의 첫 날짜. Room 월별 집계의 포함 범위 시작이다.
    val from = String.format(Locale.ROOT, "%04d-%02d-01", year, month)
    // 다음 달의 첫 날짜 또는 최대 지원 월의 상한. 해당 날짜 자체는 집계에서 제외한다.
    val until = when {
        month < 12 -> String.format(Locale.ROOT, "%04d-%02d-01", year, month + 1)
        year < 9999 -> String.format(Locale.ROOT, "%04d-01-01", year + 1)
        // 지원하는 마지막 연월의 모든 유효 날짜보다 큰 SQL 상한 키.
        else -> "9999-12-32"
    }
    return from to until
}
