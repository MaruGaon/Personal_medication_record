package com.example.personal_medication_record.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.MedicationEditException
import com.example.personal_medication_record.data.local.entity.IntakeRecordEntity
import com.example.personal_medication_record.data.local.entity.IntakeRecordItemEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupItemEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupTimeEntity
import com.example.personal_medication_record.data.local.entity.MedicationGroupWeekdayEntity
import com.example.personal_medication_record.domain.medication.DoseUnits
import com.example.personal_medication_record.domain.medication.GroupRemainingPeriod
import com.example.personal_medication_record.domain.medication.MedicationDateBounds
import com.example.personal_medication_record.domain.medication.MedicationNameHistory
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.domain.medication.MedicationSchedule
import com.example.personal_medication_record.domain.medication.MedicationScheduleOverview
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow

/** 현재 약 묶음과 구성약을 묶은 조회 결과다. 회차를 직접 생성할 때 사용할 설정을 제공한다. */
data class MedicationGroupWithItems(
    // 복용 설정과 목표 회차를 저장하는 부모 묶음 행.
    @Embedded val group: MedicationGroupEntity,
    // 부모 키로 읽은 구성약 행. 해당 관계의 설정 또는 회차 스냅샷을 담는다.
    @Relation(parentColumn = "id", entityColumn = "groupId") val items: List<MedicationGroupItemEntity>,
)

/** 편집 화면의 값 복원과 자동 예정 생성·보충에 필요한 현재 설정을 한 번에 읽는 관계 모델이다. */
data class MedicationGroupWithSchedule(
    // 복용 설정과 목표 회차를 저장하는 부모 묶음 행.
    @Embedded val group: MedicationGroupEntity,
    // 부모 키로 읽은 구성약 행. 해당 관계의 설정 또는 회차 스냅샷을 담는다.
    @Relation(parentColumn = "id", entityColumn = "groupId") val items: List<MedicationGroupItemEntity>,
    // 묶음에서 복약이 가능한 ISO 요일 집합. 회차 슬롯 생성기를 제한한다.
    @Relation(parentColumn = "id", entityColumn = "groupId") val weekdays: List<MedicationGroupWeekdayEntity>,
    // 묶음에 등록된 하루의 복용 시각. 시간순으로 정렬해 회차를 만든다.
    @Relation(parentColumn = "id", entityColumn = "groupId") val times: List<MedicationGroupTimeEntity>,
)

/** 홈과 최근 기록에서 회차와 당시 구성약 스냅샷을 함께 표시하기 위한 Room 조회 결과다. */
data class IntakeRecordWithItems(
    // 회차 상태 또는 묶음 연결을 확인하기 위해 읽은 부모 회차 행.
    @Embedded val record: IntakeRecordEntity,
    // 부모 키로 읽은 구성약 행. 해당 관계의 설정 또는 회차 스냅샷을 담는다.
    @Relation(parentColumn = "id", entityColumn = "recordId") val items: List<IntakeRecordItemEntity>,
    // 삭제된 묶음의 회차는 기록으로 표시하되 복용 상태를 바꿀 수 없다.
    val isArchived: Boolean = false,
)

private const val INTAKE_WITH_ARCHIVE_STATUS_SQL = """
    SELECT r.*, g.deletedAt IS NOT NULL AS isArchived
    FROM intake_records AS r
    JOIN medication_groups AS g ON g.id = r.groupId
"""

/** 날짜별 SQL 집계 결과다. Repository가 기록 화면에서 사용할 요약 모델로 변환한다. */
data class DailyDoseCounts(/* 회차를 묶는 현지 예정 날짜 키 */ val date: String, /* 쿼리 범위의 활성 예정 회차 수 */ val scheduledDoses: Int, /* 실제 복용 시각이 저장된 회차 수 */ val takenDoses: Int)

/** 완료 기록은 한 예정당 한 행이므로 재체크해도 횟수가 중복 차감되지 않는다. */
data class GroupIntakeProgress(
    // 약 묶음과 하위 일정·복용 회차를 연결하는 ID
    val groupId: Long,
    // 해당 약 묶음에서 채워야 할 총 복용 횟수
    val totalIntakeCount: Int?,
    // 이미 복용 완료한 회차 수
    val completedIntakeCount: Int,
) {
    /** 반복 복용 또는 구버전 미설정 값은 남은 목표가 없으며, 0회와 구분한다. */
    val remainingIntakeCount: Int? get() = totalIntakeCount?.let { (it - completedIntakeCount).coerceAtLeast(0) }
    // 현재 작업 또는 복약 회차가 완료됐는지 여부
    val isCompleted: Boolean get() = remainingIntakeCount == 0
}

// 완료 회차만 LEFT JOIN한다. 완료가 0건인 약 묶음도 목표 회차와 함께 반환한다.
private const val GROUP_INTAKE_PROGRESS_SQL = """
    SELECT g.id AS groupId, g.totalIntakeCount, COUNT(r.id) AS completedIntakeCount
    FROM medication_groups AS g
    LEFT JOIN intake_records AS r ON r.groupId = g.id AND r.takenAt IS NOT NULL AND r.cancelledAt IS NULL
    WHERE g.id = :groupId
    GROUP BY g.id
"""

/**
 * 개인 복약 DB의 쓰기 규칙과 화면용 조회를 관리한다.
 * 약 등록·편집·상태 변경은 부모 설정, 회차, 구성약 스냅샷이 함께 성공하거나 되돌아가도록 트랜잭션으로 묶는다.
 */
@Dao
abstract class MedicationDao {
    // insertGroup이 검증을 마친 묶음 행을 INSERT하고 새 groupId를 받는 Room 생성 메서드다.
    @Insert
    protected abstract suspend fun insertGroupRow(
        // DB에 삽입할 약 묶음 엔티티
        group: MedicationGroupEntity,
    ): Long

    /** 기간을 지정한 신규 등록에는 총 횟수가 필수다. */
    // registerMedication에서 검증한 반복 복용 또는 총 목표를 저장하고 관계에 쓸 groupId를 반환한다.
    open suspend fun insertGroup(
        // 검증 후 저장할 약 묶음 엔티티
        group: MedicationGroupEntity,
    ): Long {
        require(group.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS || group.totalIntakeCount != null) {
            "기간을 지정한 약 묶음에는 총 복용 횟수가 필요합니다."
        }
        return insertGroupRow(group)
    }

    // insertGroupItems에서 검증한 구성약을 같은 groupId로 한꺼번에 저장한다.
    @Insert
    protected abstract suspend fun insertGroupItemRows(
        // DB에 일괄 삽입할 구성약 엔티티 목록
        items: List<MedicationGroupItemEntity>,
    )

    // 등록·수정 트랜잭션에서 선택 요일을 저장한다. groupId와 ISO 요일이 복합키다.
    @Insert
    protected abstract suspend fun insertWeekdayRows(
        // 약 묶음에 연결할 복용 요일 엔티티 목록
        weekdays: List<MedicationGroupWeekdayEntity>,
    )

    // 등록·수정 트랜잭션에서 선택 시각을 저장한다. groupId와 HH:mm 값이 복합키다.
    @Insert
    protected abstract suspend fun insertTimeRows(
        // 약 묶음에 연결할 복용 시각 엔티티 목록
        times: List<MedicationGroupTimeEntity>,
    )

    /**
     * 약 추가 저장에서 호출한다. 새 묶음 ID에 구성약·요일·시간을 연결하고 등록 시각 이후의 슬롯을 만든다.
     * 3일 치에 하루 세 번이면 첫날에 지난 시간을 건너뛰어 총 아홉 회차를 저장한다.
     * 각 회차는 실제 복용 시각이 null로 시작한다. 어느 단계든 실패하면 묶음과 하위 행이 함께 롤백된다.
     *
     * @param registration 화면에서 제출해 검증한 대표 이름, 기간, 복용 요일·시각 및 구성약.
     * @param createdAt 최초 슬롯의 시간 경계로 쓰는 등록 시각(ms).
     * @return 새 약 묶음의 PK.
     */
    @Transaction
    open suspend fun registerMedication(
        // 화면에서 검증된 신규 약 등록 정보
        registration: MedicationRegistration,
        // 최초 예정 슬롯의 시작 경계로 사용하는 등록 시각(ms)
        createdAt: Long,
    ): Long {
        val initialSupplyDays = requireNotNull(registration.supplyDays)
        require(initialSupplyDays >= MedicationRegistration.ONGOING_SUPPLY_DAYS) {
            "신규 등록의 복용 일수는 0 이상이어야 합니다."
        }
        // 현재 처리하는 항목을 구분하는 식별자
        val id = insertGroup(MedicationGroupEntity(
            name = registration.name.trim(), supplyDays = initialSupplyDays,
            totalIntakeCount = registration.totalIntakeCount, createdAt = createdAt, updatedAt = createdAt,
        ))
        insertGroupItems(registration.items.map { item ->
            MedicationGroupItemEntity(groupId = id, medicineName = item.name.trim(),
                doseAmount = item.doseAmount, doseUnit = item.doseUnit, catalogItemId = item.catalogItemId)
        })
        insertWeekdayRows(registration.weekdays.sorted().map { MedicationGroupWeekdayEntity(id, it) })
        insertTimeRows(registration.times.sorted().map { MedicationGroupTimeEntity(id, it) })
        reconcileGroupSchedule(requireNotNull(getGroupWithSchedule(id)), createdAt)
        return id
    }

    // 기간 지정 약의 생성 시각을 기록하고, 반복 복용이면 새 기간을 만들기 위해 이전 기간 경계를 비운다.
    @Query("""
        UPDATE medication_groups SET name = :name, supplyDays = :supplyDays,
            totalIntakeCount = :total, updatedAt = :now,
            scheduleInitializedAt = CASE WHEN :supplyDays = 0 THEN NULL
                WHEN :supplyDays IS NULL THEN scheduleInitializedAt ELSE :now END
        WHERE id = :id AND deletedAt IS NULL
    """)
    protected abstract suspend fun updateGroupForEdit(
        // 수정할 약 묶음 ID
        id: Long,
        // 변경할 약 묶음 대표 이름
        name: String,
        // 변경할 복용 일수 (0이면 계속 복용, null이면 기존 유지)
        supplyDays: Int?,
        // 변경할 총 목표 복용 횟수
        total: Int?,
        // 수정 시각(ms)
        now: Long,
    ): Int

    // 수정 트랜잭션에서 현재 구성약을 교체하기 전에 묶음 설정 행만 제거한다. 기존 회차의 구성약 스냅샷은 별도 테이블에 남는다.
    @Query("DELETE FROM medication_group_items WHERE groupId = :groupId")
    protected abstract suspend fun deleteGroupItemsForEdit(
        // 구성약을 비울 약 묶음 ID
        groupId: Long,
    )

    // 수정 트랜잭션에서 선택 요일 전체를 새 설정으로 교체하기 위해 이전 관계 행을 지운다.
    @Query("DELETE FROM medication_group_weekdays WHERE groupId = :groupId")
    protected abstract suspend fun deleteWeekdaysForEdit(
        // 복용 요일을 비울 약 묶음 ID
        groupId: Long,
    )

    // 수정 트랜잭션에서 선택 시간 전체를 새 설정으로 교체하기 위해 이전 관계 행을 지운다.
    @Query("DELETE FROM medication_group_times WHERE groupId = :groupId")
    protected abstract suspend fun deleteTimesForEdit(
        // 복용 시각을 비울 약 묶음 ID
        groupId: Long,
    )

    /**
     * 약 수정 저장에서 호출한다. 선택 회차의 현재 묶음 설정과 미래 미복용 예정만 교체한다.
     * 완료 회차와 이미 지난 미복용 회차는 당시 스냅샷을 보존한다. 오늘 이미 지난 미복용은 오늘 예정 수에 포함한다.
     * 기존 목표에 추가 일수에 해당하는 회차를 더한다. 추가 일수가 없으면 기존 목표를 유지한다.
     *
     * @param recordId 홈에서 수정 대상으로 선택한 회차의 PK. 연결된 약 묶음을 찾는 데 사용한다.
     * @param registration 수정 양식의 복약 설정과 추가 일수.
     * @param now 이미 지난 회차와 다시 만들 예정 회차를 나누는 수정 시각(ms).
     */
    @Transaction
    open suspend fun updateMedicationFromRecord(
        // 수정할 약 묶음을 식별하는 기준 회차 ID
        recordId: Long,
        // 수정 양식에서 제출한 복약 설정과 변경 일수
        registration: MedicationRegistration,
        // 과거 회차와 재생성할 미래 예정을 구분하는 수정 시각(ms)
        now: Long,
    ) {
        // 사용자가 누른 카드에 해당하는 복약 회차
        val clicked = getIntake(recordId)?.record ?: throw MedicationEditException(R.string.edit_record_missing)
        if (clicked.cancelledAt != null) throw MedicationEditException(R.string.edit_record_cancelled)
        // 약 묶음과 하위 복약 설정을 함께 조회한 원본 데이터
        val source = getGroupWithSchedule(clicked.groupId) ?: throw MedicationEditException(R.string.edit_group_missing)
        if (source.group.deletedAt != null) throw MedicationEditException(R.string.edit_group_deleted)
        // 약 묶음의 날짜·시간순 회차 이력. 설정 수정, 목표 계산 및 보충 날짜 결정에 사용한다.
        val records = getGroupRecords(source.group.id)
        // 당일과 과거의 회차를 구분하는 현지 날짜 키.
        val today = MedicationSchedule.dateAt(now)
        // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }
        // 수정 시 제거하고 새 설정으로 다시 만들 예정. 완료·취소된 회차와 수정 시각보다 지난 회차는 제외한다.
        val future = records.filter { it.takenAt == null && it.cancelledAt == null &&
            requireNotNull(format.parse("${it.scheduledDate} ${it.scheduledTime}")).time >= now }
        // 이후 예정 식별자 목록
        val futureIds = future.map { it.id }.toHashSet()
        // 수정 후에도 기록으로 보존할 회차 목록
        val kept = records.filterNot { it.id in futureIds }
        // 취소되지 않고 실제 복용 시각이 있는 회차 수. 목표에서 차감해 새로 필요한 회차 수를 계산한다.
        val completed = kept.count { it.takenAt != null && it.cancelledAt == null }
        // 오늘 이미 시간이 지난 미복용도 그대로 남겨 기존 연장 계산과 맞춘다.
        val pendingToday = kept.count { it.scheduledDate == today && it.takenAt == null && it.cancelledAt == null }
        // DB의 최신 설정을 기준으로 더해 수정 화면을 열어 둔 사이의 기간 변경도 보존한다.
        val wasOngoing = source.group.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS
        // 수정 폼에서 입력한 변경 일수(미입력 시 0일, 양수는 추가 또는 기간 전환, 음수는 차감).
        val deltaDays = registration.supplyDays ?: 0
        if (wasOngoing && deltaDays < 0) {
            throw MedicationEditException(R.string.edit_ongoing_schedule)
        }
        // 계속 복용 약에 양수 일수를 입력하면 기간 지정 약으로 전환한다.
        val isOngoingAfterEdit = wasOngoing && deltaDays == 0
        // 기존 복용 일수에 변경 일수를 반영해 갱신할 총 복용 일수.
        val supplyDays = when {
            wasOngoing && deltaDays > 0 -> deltaDays
            deltaDays > 0 -> Math.addExact(source.group.supplyDays ?: 0, deltaDays)
            deltaDays < 0 -> ((source.group.supplyDays ?: 0) + deltaDays).coerceAtLeast(1)
            else -> source.group.supplyDays
        }
        if (!isOngoingAfterEdit && supplyDays != null && supplyDays > MedicationRegistration.MAX_SUPPLY_DAYS) {
            throw MedicationEditException(R.string.edit_intake_limit)
        }
        // 변경 일수 반영 후 약 묶음 전체에 적용할 목표 복용 회차 수.
        val target = when {
            wasOngoing && deltaDays > 0 -> Math.addExact(completed + pendingToday, requireNotNull(registration.totalIntakeCount))
            deltaDays > 0 -> {
                // 구버전에서 목표가 없으면 이미 완료하거나 예정된 회차도 새 목표에 포함한다.
                val existing = source.group.totalIntakeCount ?: (completed + pendingToday + future.size)
                Math.addExact(existing, requireNotNull(registration.totalIntakeCount))
            }
            deltaDays < 0 -> {
                val existing = source.group.totalIntakeCount ?: (completed + pendingToday + future.size)
                val subtractCount = Math.multiplyExact(-deltaDays, registration.times.size)
                (existing - subtractCount).coerceAtLeast(maxOf(1, completed + pendingToday))
            }
            else -> source.group.totalIntakeCount
        }
        // 오늘 보존한 미복용과 완료를 제외한 뒤 이후 일정에 적용할 회차 수.
        val remaining = target?.let { (it - completed - pendingToday).coerceAtLeast(0) } ?: future.size
        // 저장 전 MAX_INTAKE_COUNT 상한 검증에 사용할 예정 회차 수.
        val plannedCount = if (isOngoingAfterEdit) {
            MedicationRegistration.plannedIntakeUpperBound(
                MedicationRegistration.ONGOING_SUPPLY_DAYS, registration.weekdays.size, registration.times.size,
            )
        } else {
            remaining
        }
        if (plannedCount > MedicationRegistration.MAX_INTAKE_COUNT) {
            throw MedicationEditException(R.string.edit_intake_limit)
        }
        check(updateGroupForEdit(source.group.id, registration.name.trim(), supplyDays,
            target, now) == 1)
        deleteGroupItemsForEdit(source.group.id)
        deleteWeekdaysForEdit(source.group.id)
        deleteTimesForEdit(source.group.id)
        insertGroupItems(registration.items.map {
            MedicationGroupItemEntity(groupId = source.group.id, medicineName = it.name.trim(),
                doseAmount = it.doseAmount, doseUnit = it.doseUnit, catalogItemId = it.catalogItemId)
        })
        insertWeekdayRows(registration.weekdays.sorted().map { MedicationGroupWeekdayEntity(source.group.id, it) })
        insertTimeRows(registration.times.sorted().map { MedicationGroupTimeEntity(source.group.id, it) })
        future.forEach { record ->
            deletePendingRecordItems(record.id)
            check(deletePendingRecord(record.id, today) == 1)
        }
        // 수정한 부모·구성약·요일·시각을 다시 읽은 결과. 새 회차를 만들 때 사용한다.
        val updated = requireNotNull(getGroupWithSchedule(source.group.id))
        if (isOngoingAfterEdit) {
            reconcileOngoingSchedule(updated, registration.weekdays, registration.times, now, firstStart = now)
            return
        }
        // 다른 회차가 이미 사용하는 예정 날짜·시각 집합
        val occupied = kept.map { "${it.scheduledDate}:${it.scheduledTime}" }.toHashSet()
        // 수정 전 설정으로 만들어 둔 이후 복약 일정
        val oldFuture = future.associateBy { "${it.scheduledDate}:${it.scheduledTime}" }
        MedicationSchedule.slotsFrom(registration.weekdays, registration.times, now)
            .filter { it.key !in occupied }.take(remaining).forEach { slot ->
                insertScheduledRecord(updated.group, updated.items, slot.date, slot.time,
                    oldFuture[slot.key]?.isExtension ?: false)
            }
    }

    /** 제품 함량 대신 정/포/캡슐 개수만 신규 저장한다. */
    // 약 등록·수정에서 호출한다. 각 약의 1회 복용량과 단위를 확인한 뒤 구성약 행을 저장한다.
    open suspend fun insertGroupItems(
        // 용량·단위 검증 후 저장할 구성약 엔티티 목록
        items: List<MedicationGroupItemEntity>,
    ) {
        items.forEach { DoseUnits.requireValidCount(it.doseAmount, it.doseUnit) }
        insertGroupItemRows(items)
    }

    // insertScheduledRecord와 scheduleIntake가 한 복용 시각에 해당하는 회차 행을 넣고 recordId를 얻는다.
    @Insert
    protected abstract suspend fun insertRecord(
        // DB에 삽입할 복약 회차 엔티티
        record: IntakeRecordEntity,
    ): Long

    // 회차 생성 직후 호출한다. 새 recordId에 복용 당시 기준의 약 이름과 용량을 복사한다.
    @Insert
    protected abstract suspend fun insertRecordItems(
        // 회차에 연결해 저장할 구성약 스냅샷 목록
        items: List<IntakeRecordItemEntity>,
    )

    // scheduleIntake가 묶음과 현재 구성약을 한 트랜잭션에서 읽을 때 사용한다.
    @Transaction
    @Query("SELECT * FROM medication_groups WHERE id = :id")
    abstract suspend fun getGroupWithItems(
        // 조회할 약 묶음 ID
        id: Long,
    ): MedicationGroupWithItems?

    // 활성 묶음과 구성약을 묶어 관찰하는 조회다. 현재 화면은 회차 중심 조회를 사용한다.
    @Transaction
    @Query("SELECT * FROM medication_groups WHERE deletedAt IS NULL ORDER BY id")
    abstract fun observeActiveGroups(): Flow<List<MedicationGroupWithItems>>

    // 등록 직후 일정 계산, 수정 양식 로딩, 복용 상태 변경 후 일정 재계산에 사용한다.
    @Transaction
    @Query("SELECT * FROM medication_groups WHERE id = :id")
    abstract suspend fun getGroupWithSchedule(
        // 스케줄과 함께 조회할 약 묶음 ID
        id: Long,
    ): MedicationGroupWithSchedule?

    // 전체 일정 보충에서 삭제되지 않은 약 묶음과 그 설정을 한 번에 읽는다.
    @Transaction
    @Query("SELECT * FROM medication_groups WHERE deletedAt IS NULL ORDER BY id")
    protected abstract suspend fun getActiveGroupSchedules(): List<MedicationGroupWithSchedule>

    // 다음 기간까지 예정 회차가 없는 날에도 자정 갱신이 필요한지 확인한다.
    @Query("SELECT EXISTS(SELECT 1 FROM medication_groups WHERE deletedAt IS NULL AND supplyDays = 0)")
    abstract suspend fun hasActiveOngoingSchedules(): Boolean

    // 편집과 보충 과정에서 그룹의 완료·미복용·취소 내역을 모두 읽는다. 마지막 예정일과 이미 점유한 슬롯을 계산하는 데 사용한다.
    @Query("SELECT * FROM intake_records WHERE groupId = :groupId ORDER BY scheduledDate, scheduledTime, id")
    abstract suspend fun getGroupRecords(
        // 회차 이력을 조회할 약 묶음 ID
        groupId: Long,
    ): List<IntakeRecordEntity>

    // 기간 지정 약의 최초 생성 시각 또는 반복 복용의 다음 기간 시작일을 저장해 중복 생성을 막는다.
    @Query("UPDATE medication_groups SET scheduleInitializedAt = :initializedAt WHERE id = :groupId")
    protected abstract suspend fun markScheduleInitialized(
        // 초기화 시각을 기록할 약 묶음 ID
        groupId: Long,
        // 기록할 최초 생성 시각 또는 다음 기간 시작 시각(ms)
        initializedAt: Long,
    )

    // 반복 기간 안에서 보존한 회차와 새 일정이 같은 날짜·시각을 쓰지 않게 한다.
    @Query("""
        SELECT scheduledDate || ':' || scheduledTime AS slotKey FROM intake_records
        WHERE groupId = :groupId AND scheduledDate >= :fromDate AND scheduledDate < :untilDate
    """)
    protected abstract suspend fun getGroupSlotKeys(
        // 점유 슬롯을 조회할 약 묶음 ID
        groupId: Long,
        // 조회 시작 날짜(포함, yyyy-MM-dd)
        fromDate: String,
        // 조회 종료 날짜(미포함, yyyy-MM-dd)
        untilDate: String,
    ): List<String>

    // 수정 및 보충 조정에서 미복용 부모 회차를 지우기 전에 연결된 자식 스냅샷을 제거한다. FK가 RESTRICT이므로 순서를 지킨다.
    @Query("DELETE FROM intake_record_items WHERE recordId = :recordId")
    protected abstract suspend fun deletePendingRecordItems(
        // 스냅샷을 삭제할 미복용 회차 ID
        recordId: Long,
    )

    // 수정 또는 보충 감소에서 당일 이후의 활성 미복용 회차만 물리 삭제한다. 삭제 수를 호출자가 확인해 예상과 다르면 롤백한다.
    @Query("""
        DELETE FROM intake_records WHERE id = :recordId
        AND takenAt IS NULL AND cancelledAt IS NULL AND scheduledDate >= :today
    """)
    protected abstract suspend fun deletePendingRecord(
        // 삭제할 미복용 회차 ID
        recordId: Long,
        // 삭제 허용 하한이 되는 오늘 날짜(yyyy-MM-dd)
        today: String,
    ): Int

    /** 반복 호출해도 같은 회차를 중복 생성하거나 완료/지난 기록을 삭제하지 않는다. */
    // 홈 범위 구독과 알림 갱신에서 호출한다. 활성 묶음마다 전체 회차와 현재 시각을 비교해 부족하거나 남는 미복용 예정을 조정한다.
    @Transaction
    open suspend fun reconcileSchedules(
        // 일정 보충·회수의 기준이 되는 현재 시각(ms)
        now: Long,
    ) {
        getActiveGroupSchedules().forEach { reconcileGroupSchedule(it, now) }
    }

    /**
     * 등록·자정 보충·상태 변경 트랜잭션에서 한 약 묶음의 예정 수를 조정한다.
     * 초기화된 묶음은 목표에서 완료를 빼고 당일 이후의 활성 미복용 예정과 비교한다.
     * 부족하면 마지막 기존 회차 다음이면서 오늘 시작 이후인 슬롯부터 추가한다.
     * 여분이 있으면 보충 회차를 우선해 먼 예정부터 제거하며, 지난 미복용과 완료 이력은 유지한다.
     */
    private suspend fun reconcileGroupSchedule(
        // 일정을 조정할 약 묶음과 요일·시각·구성약 정보
        source: MedicationGroupWithSchedule,
        // 일정 보충·회수의 기준이 되는 현재 시각(ms)
        now: Long,
    ) {
        // 복용 설정과 목표 회차를 저장하는 부모 묶음 행.
        val group = source.group
        // 묶음에서 복약이 가능한 ISO 요일 집합. 회차 슬롯 생성기를 제한한다.
        val weekdays = source.weekdays.map { it.isoDay }.toSet()
        // 묶음에 등록된 하루의 복용 시각. 시간순으로 정렬해 회차를 만든다.
        val times = source.times.map { it.time }.sorted()
        if (group.deletedAt != null || group.supplyDays == null || weekdays.isEmpty() || times.isEmpty() || source.items.isEmpty()) return
        if (group.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS) {
            reconcileOngoingSchedule(source, weekdays, times, now)
            return
        }
        // 이 약 묶음에서 채워야 할 총 복용 횟수
        val target = group.totalIntakeCount ?: return
        // 당일과 과거의 회차를 구분하는 현지 날짜 키.
        val today = MedicationSchedule.dateAt(now)
        // 약 묶음의 날짜·시간순 회차 이력. 설정 수정, 목표 계산 및 보충 날짜 결정에 사용한다.
        var records = getGroupRecords(group.id)
        if (group.scheduleInitializedAt == null) {
            // 기존 데이터에서 이미 사용 중인 키 또는 항목
            val existing = records.map { "${it.scheduledDate}:${it.scheduledTime}" }.toHashSet()
            // 등록 시 이미 지난 시간은 제외하고 일수 × 시간 수만큼 다음 슬롯을 채운다.
            MedicationSchedule.slotsFrom(weekdays, times, group.createdAt).take(target).forEach { slot ->
                if (existing.add(slot.key)) insertScheduledRecord(group, source.items, slot.date, slot.time, false)
            }
            markScheduleInitialized(group.id, now)
            records = getGroupRecords(group.id)
        }
        // 취소되지 않고 실제 복용 시각이 있는 회차 수. 목표에서 차감해 새로 필요한 회차 수를 계산한다.
        val completed = records.count { it.takenAt != null && it.cancelledAt == null }
        // 전체 목표 중 실제 완료하지 않은 회차 수. 현재 예정 수와 비교한다.
        val needed = (target - completed).coerceAtLeast(0)
        // 아직 완료되지 않아 다음 처리 대상으로 남은 항목
        val pending = records.filter { it.takenAt == null && it.cancelledAt == null && it.scheduledDate >= today }
        // 여분이 생기면 연장분부터, 가장 먼 미래 회차부터 줄인다.
        val remove = pending.sortedWith(compareByDescending<IntakeRecordEntity> { it.isExtension }
            .thenByDescending { it.scheduledDate }.thenByDescending { it.scheduledTime })
            .take((pending.size - needed).coerceAtLeast(0))
        remove.forEach { record ->
            deletePendingRecordItems(record.id)
            check(deletePendingRecord(record.id, today) == 1)
        }
        // 이미 남아 있는 예정까지 빼고도 모자란 회차 수. 새 보충 슬롯을 만들 때 사용한다.
        val missing = needed - (pending.size - remove.size)
        if (missing <= 0) return
        records = getGroupRecords(group.id)
        // 현재 DB에서 가장 늦은 회차. 보충을 시작할 다음 슬롯을 계산하는 기준이다.
        val last = records.lastOrNull()
        // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }
        // 마지막 기존 회차와 겹치지 않도록 그 시각에서 1분 뒤를 보충 후보의 하한으로 잡는다.
        val afterLast = last?.let { requireNotNull(format.parse("${it.scheduledDate} ${it.scheduledTime}")).time + 60_000 }
        // 자정 갱신이 늦어져도 당일의 첫 보충 회차를 생성하고, 지난 날짜는 다시 채우지 않는다.
        val startOfToday = MedicationSchedule.startOfDay(now)
        // 기존 회차 다음이면서 오늘 이후인 시점에서 새 보충 슬롯을 찾는다.
        val extensionStart = maxOf(startOfToday, afterLast ?: startOfToday)
        MedicationSchedule.slotsFrom(weekdays, times, extensionStart).take(missing).forEach { slot ->
            insertScheduledRecord(group, source.items, slot.date, slot.time, true)
        }
    }

    // 반복 복용은 기간이 끝났을 때만 선택 요일·시간으로 다음 365일을 채운다.
    private suspend fun reconcileOngoingSchedule(
        // 반복 복용 일정을 생성할 약 묶음과 하위 설정
        source: MedicationGroupWithSchedule,
        // 복용 가능한 ISO 요일 집합(1=월..7=일)
        weekdays: Set<Int>,
        // 하루 중 정렬된 복용 시각 목록(HH:mm)
        times: List<String>,
        // 현재 시각(ms)
        now: Long,
        // 최초 구간 생성 시 시작 경계 시각(ms)
        firstStart: Long = source.group.createdAt,
    ) {
        // 시간대가 바뀌어도 이미 정한 기간 경계의 날짜가 이동하지 않도록 UTC로 해석한다.
        val boundaryFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        // 다음 기간 시작일을 저장하는 반복 복용 묶음.
        val group = source.group
        // 최초 등록이나 수정 후에는 아직 다음 기간 시작일이 없다.
        val nextStart = group.scheduleInitializedAt?.let { boundaryFormat.format(Date(it)) }
        // 기기 기준 오늘의 날짜 키.
        val today = MedicationSchedule.dateAt(now)
        if (nextStart != null && today < nextStart) return

        // 기존 기준이 되는 시작 날짜.
        val initialStart = nextStart ?: MedicationSchedule.dateAt(firstStart)
        // 이미 정한 날짜를 기준으로 365일 단위로 이동할 달력.
        val boundary = Calendar.getInstance(boundaryFormat.timeZone, Locale.ROOT).apply {
            time = requireNotNull(boundaryFormat.parse(initialStart))
        }
        // 장기 미실행이나 시계 점프 시에도 과거 여러 구간을 한꺼번에 만들지 않고 오늘이 속한 365일 구간만 준비한다.
        var fromDate: String
        do {
            fromDate = boundaryFormat.format(boundary.time)
            boundary.add(Calendar.DAY_OF_MONTH, MedicationRegistration.ONGOING_WINDOW_DAYS)
        } while (boundaryFormat.format(boundary.time) <= today)
        // 이번 생성에 포함하지 않는 첫 날짜.
        val untilDate = boundaryFormat.format(boundary.time)
        // 최초 기간은 등록 시각부터, 갱신되거나 건너뛴 기간은 해당 구간 시작일의 현지 자정부터 만든다.
        val fromTime = if (nextStart == null && fromDate == initialStart) {
            firstStart
        } else {
            requireNotNull(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(fromDate)).time
        }
        // 이미 저장된 회차의 날짜·시간 조합.
        val occupied = getGroupSlotKeys(group.id, fromDate, untilDate).toHashSet()
        MedicationSchedule.slotsFrom(weekdays, times, fromTime).takeWhile { it.date < untilDate }
            .filter { it.key !in occupied }
            .take(MedicationRegistration.MAX_INTAKE_COUNT)
            .forEach { slot ->
                insertScheduledRecord(group, source.items, slot.date, slot.time, false)
            }
        markScheduleInitialized(group.id, boundary.timeInMillis)
    }

    // 등록·수정·미복용 보충에서 예정 한 건을 만든다. 묶음 이름 및 구성약의 스냅샷을 함께 저장해 설정 변경 이후에도 당시 기록을 표시할 수 있다.
    private suspend fun insertScheduledRecord(
        // 예정 회차가 속한 약 묶음 엔티티
        group: MedicationGroupEntity,
        // 회차 스냅샷으로 복사할 현재 구성약 목록
        items: List<MedicationGroupItemEntity>,
        // 예정 날짜(yyyy-MM-dd)
        date: String,
        // 예정 시각(HH:mm)
        time: String,
        // 미복용 보충으로 추가된 연장 회차 여부
        isExtension: Boolean,
    ): Long {
        // DB에 저장된 복약 회차의 고유 ID
        val recordId = insertRecord(IntakeRecordEntity(groupId = group.id, groupNameSnapshot = group.name,
            scheduledDate = date, scheduledTime = time, isExtension = isExtension))
        insertRecordItems(items.map {
            IntakeRecordItemEntity(recordId = recordId, medicineNameSnapshot = it.medicineName,
                doseAmountSnapshot = it.doseAmount, doseUnitSnapshot = it.doseUnit)
        })
        return recordId
    }

    // scheduleIntake가 추가 회차를 만들기 전에 완료 회차 수와 남은 목표를 한 번 조회한다.
    @Query(GROUP_INTAKE_PROGRESS_SQL)
    abstract suspend fun getGroupIntakeProgress(
        // 복용 진행률을 조회할 약 묶음 ID
        groupId: Long,
    ): GroupIntakeProgress?

    // 복용 진행률을 관찰할 수 있는 DAO 진입점이다. 현재 기록 화면은 별도의 날짜별 집계를 사용한다.
    @Query(GROUP_INTAKE_PROGRESS_SQL)
    abstract fun observeGroupIntakeProgress(
        // 복용 진행률을 관찰할 약 묶음 ID
        groupId: Long,
    ): Flow<GroupIntakeProgress?>

    /** 총 횟수를 명시적으로 바꿀 때만 사용한다. 완료 횟수보다 작은 값으로는 변경하지 않는다. */
    // 총 목표만 바꾸는 DAO 쿼리다. 목표가 완료 건수보다 작아지지 않도록 UPDATE 조건에서 확인한다.
    // 일반 편집은 목표와 함께 이후 예정도 바꾸는 전체 수정 트랜잭션을 사용한다.
    @Query("""
        UPDATE medication_groups SET totalIntakeCount = :totalIntakeCount, updatedAt = :updatedAt
        WHERE id = :id AND deletedAt IS NULL AND :totalIntakeCount > 0
          AND (supplyDays IS NULL OR supplyDays > 0)
          AND :totalIntakeCount >= (SELECT COUNT(*) FROM intake_records
              WHERE groupId = :id AND takenAt IS NOT NULL AND cancelledAt IS NULL)
    """)
    abstract suspend fun setTotalIntakeCount(
        // 목표 횟수를 변경할 약 묶음 ID
        id: Long,
        // 새로 설정할 총 복용 목표 횟수
        totalIntakeCount: Int,
        // 수정 시각(ms)
        updatedAt: Long,
    ): Int

    // 특정 날짜의 활성 회차와 스냅샷을 예정 시각 순으로 관찰한다. 홈의 기본 로딩은 별도 범위 쿼리를 사용한다.
    @Transaction
    @Query("""
        $INTAKE_WITH_ARCHIVE_STATUS_SQL
        WHERE r.scheduledDate = :date AND r.cancelledAt IS NULL
        ORDER BY r.scheduledTime, r.id
    """)
    abstract fun observeIntakes(
        // 조회할 예정 날짜(yyyy-MM-dd)
        date: String,
    ): Flow<List<IntakeRecordWithItems>>

    /** 홈에 표시할 앞뒤 한 달을 한 번에 읽고, 범위 안의 DB 변경을 계속 관찰한다. */
    // 홈 범위 캐시용이다. 취소되지 않은 회차와 관련 스냅샷을 날짜·예정 시각 순으로 읽고 Room 변경을 관찰한다.
    @Transaction
    @Query("""
        $INTAKE_WITH_ARCHIVE_STATUS_SQL
        WHERE r.scheduledDate >= :fromDate AND r.scheduledDate < :toDateExclusive AND r.cancelledAt IS NULL
        ORDER BY r.scheduledDate, r.scheduledTime, r.id
    """)
    abstract fun observeIntakesInRange(
        // 조회 시작 날짜(포함, yyyy-MM-dd)
        fromDate: String,
        // 조회 종료 날짜(미포함, yyyy-MM-dd)
        toDateExclusive: String,
    ): Flow<List<IntakeRecordWithItems>>

    // 알림 스케줄러가 기준일에 남은 알림 대상을 찾는다. 삭제된 묶음, 취소된 회차, 이미 복용한 회차는 조회에서 제외한다.
    @Query("""
        SELECT r.* FROM intake_records AS r
        JOIN medication_groups AS g ON g.id = r.groupId AND g.deletedAt IS NULL
        WHERE r.scheduledDate = :date AND r.takenAt IS NULL AND r.cancelledAt IS NULL
        ORDER BY r.scheduledTime, r.id
    """)
    abstract suspend fun getPendingReminders(
        // 미복용 알림을 조회할 기준 날짜(yyyy-MM-dd)
        date: String,
    ): List<IntakeRecordEntity>

    // 알림 스케줄러가 오늘 이후의 가장 빠른 미복용 회차를 별도로 예약하기 위해 사용한다.
    @Query("""
        SELECT r.* FROM intake_records AS r
        JOIN medication_groups AS g ON g.id = r.groupId AND g.deletedAt IS NULL
        WHERE r.scheduledDate > :date AND r.takenAt IS NULL AND r.cancelledAt IS NULL
        ORDER BY r.scheduledDate, r.scheduledTime, r.id LIMIT 1
    """)
    abstract suspend fun getNextDayReminder(
        // 이후 날짜를 탐색할 기준 날짜(yyyy-MM-dd)
        date: String,
    ): IntakeRecordEntity?

    // 알림 완료 처리 직전에 회차가 눌린 날짜의 활성 미복용 대상인지 확인한다. 중복 알림 동작을 걸러내는 조건이다.
    @Query("""
        SELECT r.* FROM intake_records AS r
        JOIN medication_groups AS g ON g.id = r.groupId AND g.deletedAt IS NULL
        WHERE r.id = :id AND r.scheduledDate = :date AND r.takenAt IS NULL AND r.cancelledAt IS NULL
    """)
    protected abstract suspend fun findPendingReminder(
        // 확인할 회차 ID
        id: Long,
        // 알림이 눌린 기준 날짜(yyyy-MM-dd)
        date: String,
    ): IntakeRecordEntity?

    // 알림 수신기 또는 복구 Worker에서 호출한다. 아직 완료 가능한 회차일 때만 실제 탭 시각으로 반영한다.
    @Transaction
    open suspend fun completeFromReminder(
        // 완료 처리할 회차 ID
        id: Long,
        // 사용자가 알림 완료 버튼을 누른 시각(ms)
        tappedAt: Long,
        // 사용자가 알림 완료 버튼을 누른 현지 날짜(yyyy-MM-dd)
        tappedDate: String,
        // 보충·회수 일정 재계산의 기준이 되는 현재 시각(ms)
        now: Long,
    ) {
        val record = findPendingReminder(id, tappedDate) ?: return
        // 완료 가능한 목표가 남지 않은 경우 동일 요청을 계속 재시도하지 않는다.
        if (setTakenAt(id, tappedAt) == 0) return
        // 복용 시각은 탭 당시 값이지만, 미복용 보충과 회수는 실제 처리일을 기준으로 한다.
        getGroupWithSchedule(record.groupId)?.let { reconcileGroupSchedule(it, now) }
    }

    // 홈 날짜 줄과 날짜 직접 선택에 사용한다. 취소되지 않은 첫·마지막 회차 날짜를 집계하고 비어 있으면 두 값 모두 null이다.
    @Query("""
        SELECT MIN(scheduledDate) AS firstDate, MAX(scheduledDate) AS lastDate
        FROM intake_records WHERE cancelledAt IS NULL
    """)
    abstract fun observeIntakeDateBounds(): Flow<MedicationDateBounds>

    // 약 수정·삭제 및 상태 전환에서 ID로 회차와 그 당시 구성약 스냅샷을 함께 읽는다.
    @Transaction
    @Query("$INTAKE_WITH_ARCHIVE_STATUS_SQL WHERE r.id = :id")
    abstract suspend fun getIntake(
        // 조회할 복약 회차 ID
        id: Long,
    ): IntakeRecordWithItems?

    // 홈 상세를 열 때만 같은 약 묶음의 첫 완료 시각과 마지막 남은 예정일을 조회한다.
    @Query("""
        SELECT MIN(history.takenAt) AS firstTakenAt,
               MAX(CASE WHEN history.takenAt IS NULL AND history.scheduledDate >= :today
                        THEN history.scheduledDate END) AS lastPendingDate,
               g.supplyDays, g.totalIntakeCount, COUNT(history.takenAt) AS completedIntakeCount, g.deletedAt
        FROM intake_records AS selected
        JOIN medication_groups AS g ON g.id = selected.groupId
        LEFT JOIN intake_records AS history ON history.groupId = g.id AND history.cancelledAt IS NULL
        WHERE selected.id = :recordId AND selected.cancelledAt IS NULL
        GROUP BY g.id
    """)
    abstract suspend fun getScheduleOverview(
        // 상세 정보를 조회할 기준 회차 ID
        recordId: Long,
        // 남은 예정일 계산 기준이 되는 오늘 날짜(yyyy-MM-dd)
        today: String,
    ): MedicationScheduleOverview?

    // 홈 카드의 남은 일수 표시에 사용하는 활성 약 묶음별 기준일 이후 실제 남은 복용 예정 일수를 관찰한다.
    @Query("""
        SELECT g.id AS groupId,
               g.supplyDays,
               g.totalIntakeCount,
               COUNT(r.takenAt) AS completedIntakeCount,
               COUNT(DISTINCT CASE WHEN r.takenAt IS NULL AND r.scheduledDate >= :fromDate
                                   THEN r.scheduledDate END) AS remainingScheduledDays
        FROM medication_groups AS g
        LEFT JOIN intake_records AS r ON r.groupId = g.id AND r.cancelledAt IS NULL
        WHERE g.deletedAt IS NULL
        GROUP BY g.id
    """)
    abstract fun observeActiveGroupRemainingPeriods(
        // 남은 예정일 집계 시작 기준 날짜(yyyy-MM-dd)
        fromDate: String,
    ): Flow<List<GroupRemainingPeriod>>

    /** 현재 약 정보와 당시 구성 스냅샷을 같은 트랜잭션에서 조회·저장한다. */
    // 특정 날짜와 시각에 한 회차를 직접 만드는 DAO 진입점이다. 자동 등록에서는 별도의 일정 생성 흐름을 사용한다.
    @Transaction
    open suspend fun scheduleIntake(
        // 회차를 추가할 약 묶음 ID
        groupId: Long,
        // 예정 날짜(yyyy-MM-dd)
        date: String,
        // 예정 시각(HH:mm)
        time: String,
    ): Long {
        requireDateTime(date, time)
        // 약 묶음과 하위 복약 설정을 함께 조회한 원본 데이터
        val source = requireNotNull(getGroupWithItems(groupId)) { "약 묶음을 찾을 수 없습니다." }
        require(source.group.deletedAt == null && source.items.isNotEmpty())
        source.items.forEach { DoseUnits.requireValidCount(it.doseAmount, it.doseUnit) }
        check(!requireNotNull(getGroupIntakeProgress(groupId)).isCompleted) { "총 복용 횟수를 모두 완료했습니다." }
        // DB에 저장된 복약 회차의 고유 ID
        val recordId = insertRecord(IntakeRecordEntity(
            groupId = groupId, groupNameSnapshot = source.group.name, scheduledDate = date, scheduledTime = time,
        ))
        insertRecordItems(source.items.map {
            IntakeRecordItemEntity(recordId = recordId, medicineNameSnapshot = it.medicineName,
                doseAmountSnapshot = it.doseAmount, doseUnitSnapshot = it.doseUnit)
        })
        return recordId
    }

    /** 활성 묶음의 회차만 상태를 바꾸고 새 완료는 총 목표 이내에서 저장한다. */
    @Query("""
        UPDATE intake_records SET takenAt = :takenAt
        WHERE id = :id AND cancelledAt IS NULL
          AND EXISTS (
              SELECT 1 FROM medication_groups AS g WHERE g.id = intake_records.groupId
                AND g.deletedAt IS NULL
                AND (:takenAt IS NULL OR intake_records.takenAt IS NOT NULL
                    OR g.totalIntakeCount IS NULL OR g.totalIntakeCount > (
                    SELECT COUNT(*) FROM intake_records AS completed
                    WHERE completed.groupId = g.id AND completed.takenAt IS NOT NULL AND completed.cancelledAt IS NULL
                ))
          )
    """)
    abstract suspend fun setTakenAt(
        // 복용 시각을 갱신할 회차 ID
        id: Long,
        // 저장할 복용 완료 시각(ms, null이면 미복용으로 해제)
        takenAt: Long?,
    ): Int

    /** 오늘(양방향) 또는 어제(미복용→복용 완료) 복용 상태와 연장 회차를 원자적으로 변경한다. */
    // 홈 버튼에서 활성 묶음의 오늘·어제 회차인지 검증하고 상태와 보충 일정을 함께 반영한다.
    @Transaction
    open suspend fun setTakenAndReconcile(
        // 복용 상태를 변경할 회차 ID
        id: Long,
        // 복용 완료 여부 (false면 미복용으로 되돌림)
        taken: Boolean,
        // 상태 변경 및 일정 재계산의 기준 시각(ms)
        now: Long,
    ) {
        // 복용 회차와 묶음의 삭제 상태.
        val intake = requireNotNull(getIntake(id))
        require(!intake.isArchived)
        val record = intake.record
        require(record.cancelledAt == null)
        val today = MedicationSchedule.dateAt(now)
        val yesterday = MedicationSchedule.yesterdayAt(now)
        val isToday = record.scheduledDate == today
        val isYesterdayMarkTaken = record.scheduledDate == yesterday && taken
        require(isToday || isYesterdayMarkTaken) {
            if (record.scheduledDate == yesterday) "어제 회차는 미복용에서 복용 완료로만 변경할 수 있습니다."
            else "오늘 또는 어제 회차만 복용 상태를 바꿀 수 있습니다."
        }
        // 이전 화면 상태에서 같은 버튼 요청이 반복되어도 처음 완료 시각을 보존한다.
        if ((record.takenAt != null) == taken) return
        check(setTakenAt(id, if (taken) now else null) == 1) { "복용 횟수를 확인해 주세요." }
        getGroupWithSchedule(record.groupId)?.let { reconcileGroupSchedule(it, now) }
    }

    // 묶음 이름만 바꾸는 DAO 쿼리다. 이후 예정까지 수정하는 일반 편집은 updateMedicationFromRecord를 사용한다.
    @Query("UPDATE medication_groups SET name = :name, updatedAt = :updatedAt WHERE id = :id AND deletedAt IS NULL")
    abstract suspend fun renameGroup(
        // 이름을 변경할 약 묶음 ID
        id: Long,
        // 새로 저장할 약 묶음 이름
        name: String,
        // 수정 시각(ms)
        updatedAt: Long,
    ): Int

    // archiveGroup에서 묶음의 deletedAt을 기록한다. 이후 새 예정 생성과 알림 대상에서 제외할 기준이다.
    @Query("UPDATE medication_groups SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id AND deletedAt IS NULL")
    protected abstract suspend fun markGroupDeleted(
        // 삭제(보관) 표시할 약 묶음 ID
        id: Long,
        // 삭제 처리 시각(ms)
        deletedAt: Long,
    ): Int

    // archiveGroup에서 날짜·시간 경계 이후의 미완료 회차에 cancelledAt을 기록한다. 완료된 회차는 보존한다.
    @Query("""
        UPDATE intake_records SET cancelledAt = :cancelledAt
        WHERE groupId = :groupId AND takenAt IS NULL AND cancelledAt IS NULL
        AND (scheduledDate > :date OR (scheduledDate = :date AND scheduledTime >= :time))
    """)
    protected abstract suspend fun cancelUpcoming(
        // 미완료 예정을 취소할 약 묶음 ID
        groupId: Long,
        // 취소 경계 기준 날짜(yyyy-MM-dd)
        date: String,
        // 취소 경계 기준 시각(HH:mm)
        time: String,
        // 취소 처리 시각(ms)
        cancelledAt: Long,
    )

    // 홈에서 오늘의 미복용 카드를 직접 삭제한 경우에만 선택된 회차를 별도로 취소한다. 그날 이미 시간이 지났어도 선택한 회차에는 적용한다.
    @Query("""
        UPDATE intake_records SET cancelledAt = :cancelledAt
        WHERE id = :id AND scheduledDate = :today AND takenAt IS NULL AND cancelledAt IS NULL
    """)
    protected abstract suspend fun cancelSelectedToday(
        // 별도로 취소할 당일 회차 ID
        id: Long,
        // 오늘 날짜(yyyy-MM-dd)
        today: String,
        // 취소 처리 시각(ms)
        cancelledAt: Long,
    )

    // archiveMedicationFromRecord가 사용한다. 묶음의 비활성화와 이후 미복용 예정 취소를 한 트랜잭션으로 실행한다.
    @Transaction
    open suspend fun archiveGroup(
        // 보관 처리할 약 묶음 ID
        id: Long,
        // 미복용 취소 경계 날짜(yyyy-MM-dd)
        date: String,
        // 미복용 취소 경계 시각(HH:mm)
        time: String,
        // 삭제(보관) 시각(ms)
        deletedAt: Long,
    ) {
        requireDateTime(date, time)
        markGroupDeleted(id, deletedAt)
        cancelUpcoming(id, date, time, deletedAt)
    }

    /**
     * 홈에서 삭제를 확인했을 때 해당 묶음에 삭제 시각을 남기고 이후의 미복용 예정을 취소한다.
     * 취소 경계는 분 단위로 올림해 이미 시간이 지난 다른 회차를 보존한다.
     * 직접 고른 회차가 당일 미복용이면 별도로 취소한다. 완료 회차와 당시 구성약 스냅샷은 이력에 남긴다.
     */
    @Transaction
    open suspend fun archiveMedicationFromRecord(
        // 삭제할 약 묶음을 식별하는 기준 회차 ID
        recordId: Long,
        // 삭제(보관) 확인 시각(ms)
        deletedAt: Long,
    ) {
        // 회차 상태 또는 묶음 연결을 확인하기 위해 읽은 부모 회차 행.
        val record = requireNotNull(getIntake(recordId)) { "삭제할 약 정보를 찾을 수 없습니다." }.record
        // 삭제 또는 수정 조건을 판단하는 기준 시각
        val cutoff = Calendar.getInstance().apply {
            timeInMillis = deletedAt
            // 예정은 분 단위다. 13:00:30에 삭제해도 이미 지난 13:00 기록은 보존한다.
            if (get(Calendar.SECOND) != 0 || get(Calendar.MILLISECOND) != 0) add(Calendar.MINUTE, 1)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // 삭제 경계 또는 현재 기준을 Room의 YYYY-MM-DD 키로 변환한 값.
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(cutoff.time)
        // 삭제 요청 시각을 분 단위로 올린 HH:mm 경계. 같은 날의 취소 범위를 제한한다.
        val time = SimpleDateFormat("HH:mm", Locale.ROOT).format(cutoff.time)
        archiveGroup(record.groupId, date, time, deletedAt)
        cancelSelectedToday(recordId, MedicationSchedule.dateAt(deletedAt), deletedAt)
    }

    /** 실제 복용 완료한 기록만 월 제한 없이 복용 시각의 최신순으로 조회한다. */
    // 기록 화면의 최근 목록에 사용한다. 실제 복용 완료 시각 내림차순으로 읽고 같은 시각이면 회차 ID가 큰 행을 먼저 보여 준다.
    @Transaction
    @Query("""
        $INTAKE_WITH_ARCHIVE_STATUS_SQL
        WHERE r.cancelledAt IS NULL AND r.takenAt IS NOT NULL
        ORDER BY r.takenAt DESC, r.id DESC
        LIMIT :limit
    """)
    abstract fun observeRecentIntakes(
        // 조회할 최근 복용 완료 회차 최대 개수
        limit: Int,
    ): Flow<List<IntakeRecordWithItems>>

    // 남은 회차, 반복 복용 설정, 실제 복용 완료 회차에서 구성약 이름을 읽어 하나로 합친다.
    @Query("""
        WITH usage AS (
            SELECT TRIM(item.medicineNameSnapshot) AS name,
                   CASE WHEN r.takenAt IS NULL THEN 1 ELSE 0 END AS pending,
                   r.takenAt
            FROM intake_records AS r
            JOIN intake_record_items AS item ON item.recordId = r.id
            JOIN medication_groups AS g ON g.id = r.groupId
            WHERE r.cancelledAt IS NULL
              AND (r.takenAt IS NOT NULL OR (g.deletedAt IS NULL AND r.scheduledDate >= :today))
            UNION ALL
            SELECT TRIM(item.medicineName), 1, NULL
            FROM medication_group_items AS item
            JOIN medication_groups AS g ON g.id = item.groupId
            WHERE g.deletedAt IS NULL AND g.supplyDays = 0
        )
        SELECT name, MAX(pending) AS isCurrent
        FROM usage
        WHERE name <> ''
        GROUP BY name
        ORDER BY MAX(pending) DESC,
                 CASE WHEN MAX(pending) = 0 THEN MAX(takenAt) END DESC,
                 name COLLATE NOCASE, name
    """)
    abstract fun observeMedicationNames(
        // 현재 복용 중 여부를 판단할 기준 날짜(yyyy-MM-dd)
        today: String,
    ): Flow<List<MedicationNameHistory>>

    /** 캘린더 완료 여부는 오늘을 포함한 각 날짜의 전체 예정 회차를 기준으로 판단한다. */
    // 기록 캘린더와 월별 현황에서 사용한다. 기준일까지 날짜별 전체 예정과 완료 횟수를 집계해 전부·일부·미복용 판정에 사용한다.
    @Query("""
        SELECT scheduledDate AS date, COUNT(*) AS scheduledDoses,
               SUM(CASE WHEN takenAt IS NOT NULL THEN 1 ELSE 0 END) AS takenDoses
        FROM intake_records
        WHERE cancelledAt IS NULL AND scheduledDate >= :fromDate AND scheduledDate < :toDateExclusive
          AND scheduledDate <= :asOfDate
        GROUP BY scheduledDate ORDER BY scheduledDate
    """)
    abstract fun observeDailyCalendarCounts(
        // 집계 시작 날짜(포함, yyyy-MM-dd)
        fromDate: String,
        // 집계 종료 날짜(미포함, yyyy-MM-dd)
        toDateExclusive: String,
        // 집계 상한 기준 날짜(yyyy-MM-dd)
        asOfDate: String,
    ): Flow<List<DailyDoseCounts>>

    /** 시간이 지난 회차의 통계용 집계. 캘린더의 하루 전체 완료 판정과 구분한다. */
    // 현재 시각까지 도래한 일정과 미리 완료한 회차의 집계용 쿼리다. 현재 기록 화면의 월별 캘린더는 하루 전체를 세는 쿼리를 사용한다.
    @Query("""
        SELECT scheduledDate AS date, COUNT(*) AS scheduledDoses,
               SUM(CASE WHEN takenAt IS NOT NULL THEN 1 ELSE 0 END) AS takenDoses
        FROM intake_records
        WHERE cancelledAt IS NULL AND scheduledDate >= :fromDate AND scheduledDate < :toDateExclusive
          AND (scheduledDate < :asOfDate OR (scheduledDate = :asOfDate AND
               (scheduledTime <= :asOfTime OR takenAt IS NOT NULL)))
        GROUP BY scheduledDate ORDER BY scheduledDate
    """)
    abstract fun observeDailyDoseCounts(
        // 집계 시작 날짜(포함, yyyy-MM-dd)
        fromDate: String,
        // 집계 종료 날짜(미포함, yyyy-MM-dd)
        toDateExclusive: String,
        // 집계 기준 날짜(yyyy-MM-dd)
        asOfDate: String,
        // 기준 날짜의 도래 여부 판정 시각(HH:mm)
        asOfTime: String,
    ): Flow<List<DailyDoseCounts>>
}

// 직접 회차를 만들거나 삭제 경계를 적용하기 전에 날짜와 시간을 엄격히 파싱한다. 문자열 뒤의 잘못된 입력도 거른다.
private fun requireDateTime(
    // 형식을 검증할 예정 날짜(yyyy-MM-dd)
    date: String,
    // 형식을 검증할 예정 시각(HH:mm)
    time: String,
) {
    require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(date))
    // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
    // 현재 읽거나 처리 중인 위치
    val position = ParsePosition(0)
    require(format.parse(date, position) != null && position.index == date.length) { "유효하지 않은 예정 날짜입니다." }
    require(Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(time))
}
