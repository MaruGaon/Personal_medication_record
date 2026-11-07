package com.example.personal_medication_record.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.personal_medication_record.domain.medication.MedicationRegistration

/**
 * 약 추가·수정에서 관리하는 현재 복약 설정의 부모 테이블이다.
 * 한 묶음은 여러 구성약·요일·시간·복용 회차를 가질 수 있다.
 */
@Entity(tableName = "medication_groups")
data class MedicationGroupEntity(
    // Room이 생성하는 묶음의 PK. 구성약·요일·시간·회차의 groupId가 참조한다.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // 홈 카드에 표시할 대표 이름. 새 회차를 만들 때 groupNameSnapshot으로 복사한다.
    val name: String,
    /** 복용 일수 × 하루 복용 시간 수. 반복 복용과 구버전 미설정 값에는 총 목표가 없다. */
    val totalIntakeCount: Int?,
    // 최초 등록 시각(ms). 첫 예정 생성에서 이 시각보다 앞선 슬롯을 건너뛴다.
    val createdAt: Long,
    // 묶음의 현재 설정을 마지막으로 변경한 시각(ms). 등록·수정·보관 처리에서 기록한다.
    val updatedAt: Long,
    // 삭제를 확인한 시각(ms). 값이 있으면 새 예정과 알림 대상에서 제외하되 기존 이력은 유지한다.
    val deletedAt: Long? = null,
    /** 복용 일수. 0은 반복 복용이며 구버전의 미설정 값은 null이다. */
    val supplyDays: Int? = null,
    /** 기간 지정 약의 최초 생성 시각. 반복 복용에서는 다음 기간 시작일을 UTC 자정으로 저장한다. */
    val scheduleInitializedAt: Long? = null,
) {
    init {
        require(totalIntakeCount == null || totalIntakeCount > 0)
        require(supplyDays == null || supplyDays >= MedicationRegistration.ONGOING_SUPPLY_DAYS)
        require(supplyDays != MedicationRegistration.ONGOING_SUPPLY_DAYS || totalIntakeCount == null)
    }
}

/** 묶음별 복용 가능한 요일을 저장한다. 복합 PK로 같은 묶음에 동일 요일이 중복되지 않는다. */
@Entity(
    tableName = "medication_group_weekdays",
    primaryKeys = ["groupId", "isoDay"],
    foreignKeys = [ForeignKey(
        entity = MedicationGroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"],
        onDelete = ForeignKey.RESTRICT,
    )],
)
data class MedicationGroupWeekdayEntity(
    // medication_groups.id를 참조하는 FK이자 복합 PK의 일부.
    val groupId: Long,
    /** 일정 생성과 수정 폼 복원에 쓰는 ISO 요일. 월요일은 1, 일요일은 7이다. */
    val isoDay: Int,
) {
    init { require(isoDay in 1..7) }
}

/** 묶음별 하루 복용 시간을 저장한다. 복합 PK로 같은 시각의 중복 등록을 막는다. */
@Entity(
    tableName = "medication_group_times",
    primaryKeys = ["groupId", "time"],
    foreignKeys = [ForeignKey(
        entity = MedicationGroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"],
        onDelete = ForeignKey.RESTRICT,
    )],
)
data class MedicationGroupTimeEntity(
    // medication_groups.id를 참조하는 FK이자 복합 PK의 일부.
    val groupId: Long,
    /** 일정 생성과 수정 폼 복원에 쓰는 24시간제 HH:mm 값. */
    val time: String,
) {
    init { require(Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(time)) }
}

/** 묶음의 현재 구성약을 저장한다. 수정할 수 있으며 과거 회차별 구성약은 별도의 스냅샷에 남는다. */
@Entity(
    tableName = "medication_group_items",
    foreignKeys = [ForeignKey(
        entity = MedicationGroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("groupId")],
)
data class MedicationGroupItemEntity(
    // 개별 구성약 행의 PK. 수정 화면에서 등록 순서를 복원할 때 사용한다.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // 현재 구성약이 속한 medication_groups.id. 묶음별 구성약 조회에 사용한다.
    val groupId: Long,
    // 사용자가 입력하거나 자동완성·OCR에서 고른 약 이름. 새 회차의 약 이름 스냅샷으로 복사한다.
    val medicineName: String,
    /** 한 회차에 먹는 개수. 수정 폼과 새 회차의 복용량 스냅샷에 사용한다. */
    val doseAmount: Double,
    /** 1회 복용량에 붙일 단위. 신규 저장은 정·포·캡슐을 지원한다. */
    val doseUnit: String,
    /** 사전에서 고른 제품의 ITEM_SEQ. 수정 폼으로 전달한다. 직접 입력과 구버전 데이터에서는 null이며 별도 DB의 값이라 FK는 없다. */
    val catalogItemId: String? = null,
)

/**
 * 날짜와 시각별 복용 예정 및 실제 완료를 한 행으로 저장한다.
 * 묶음·날짜·시간 고유 인덱스로 중복 회차를 방지하며, 날짜·시간 인덱스는 홈과 기간 조회에 사용한다.
 */
@Entity(
    tableName = "intake_records",
    foreignKeys = [ForeignKey(
        entity = MedicationGroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [
        Index(value = ["groupId", "scheduledDate", "scheduledTime"], unique = true),
        Index(value = ["scheduledDate", "scheduledTime"]),
    ],
)
data class IntakeRecordEntity(
    // 한 복용 회차의 PK. 홈 카드 동작과 알림의 복용 완료 버튼이 같은 ID를 전달한다.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // 원래 약 묶음의 medication_groups.id. 일정 보충·삭제와 묶음별 완료 집계에 사용한다.
    val groupId: Long,
    // 회차 생성 당시의 대표 이름. 홈과 기록에서 당시 복약 내역을 표시한다.
    val groupNameSnapshot: String,
    /** 현지 예정 날짜 YYYY-MM-DD. 홈 날짜 목록, 월별 집계와 알림 대상 조회에서 사용한다. */
    val scheduledDate: String,
    /** 현지 예정 시각 HH:mm. 알림 예약과 같은 날짜의 시간순 정렬에 사용한다. */
    val scheduledTime: String,
    /** 실제 복용 완료 시각(ms). null이면 미완료다. 최근 복용순 정렬, 캘린더 집계와 완료 시간 표시에 사용한다. */
    val takenAt: Long? = null,
    // 삭제 처리로 회차가 취소된 시각(ms). 값이 있으면 홈·기록·알림의 활성 회차에서 제외한다.
    val cancelledAt: Long? = null,
    /** 지난 미복용을 보충해 만든 회차인지 여부. 예정이 남으면 이 회차부터 제거한다. */
    @ColumnInfo(defaultValue = "0") val isExtension: Boolean = false,
)

/** 회차에 속한 구성약의 당시 이름과 용량을 보존한다. 홈과 최근 기록이 원래 복용 정보를 표시하는 데 사용한다. */
@Entity(
    tableName = "intake_record_items",
    foreignKeys = [ForeignKey(
        entity = IntakeRecordEntity::class, parentColumns = ["id"], childColumns = ["recordId"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("recordId")],
)
data class IntakeRecordItemEntity(
    // 회차 구성약 행의 PK. 홈과 기록에서 구성약 표시 순서를 정한다.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // 부모 intake_records.id를 참조한다. 회차와 그 구성약 스냅샷을 함께 읽을 때 사용한다.
    val recordId: Long,
    // 복약 회차가 만들어질 당시의 개별 약 이름
    val medicineNameSnapshot: String,
    // 회차 생성 당시 기록된 약의 1회 복용 개수
    val doseAmountSnapshot: Double,
    // 회차 생성 당시 기록된 복용 개수의 단위
    val doseUnitSnapshot: String,
)
