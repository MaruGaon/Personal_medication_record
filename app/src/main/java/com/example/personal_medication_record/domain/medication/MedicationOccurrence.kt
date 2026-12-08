package com.example.personal_medication_record.domain.medication

/** DB에 저장된 날짜별 예정 회차와 당시 약 정보. */
data class MedicationOccurrence(
    // 약 묶음과 하위 일정·복용 회차를 연결하는 ID
    val groupId: Long,
    // DB에 저장된 복약 회차의 고유 ID
    val recordId: Long?,
    // 홈과 기록에서 회차를 묶는 현지 예정 날짜 키.
    val date: String,
    // 홈과 기록에서 예정 시각을 표시할 HH:mm 원본 값.
    val time: String,
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 회차가 복용 완료 상태인지 여부
    val isTaken: Boolean,
    // 회차가 생성될 때 저장한 구성약 이름과 복용량 목록.
    val items: List<MedicationOccurrenceItem>,
    // 실제 복용 완료 시각(ms). 미복용이면 null
    val takenAt: Long? = null,
    // 회차가 속한 약 묶음의 삭제 여부
    val isArchived: Boolean = false,
) {
    // 약 묶음 ID와 예정 날짜·시각을 조합한 회차 키
    val key: String get() = "$groupId:$date:$time"
}

data class MedicationOccurrenceItem(/* 현재 복약 항목 또는 제품의 이름 */ val name: String, /* 복약에서 사용하는 개수 */ val amount: Double, /* 복약에서 사용하는 단위 */ val unit: String)

/** 홈 상세에서 선택한 회차가 속한 약 묶음의 복용 이력과 남은 일정. */
data class MedicationScheduleOverview(
    // 해당 약 묶음에서 가장 처음 복용 완료한 시각(ms). 복용 이력이 없으면 null
    val firstTakenAt: Long?,
    // 오늘 이후 남아 있는 미복용 예정 회차 중 가장 마지막 날짜(YYYY-MM-DD)
    val lastPendingDate: String?,
    // 약 묶음에 설정된 복용 일수(0은 반복 복용, 미설정은 null)
    val supplyDays: Int?,
    // 기간 지정 약의 총 목표 복용 회차 수
    val totalIntakeCount: Int?,
    // 지금까지 복용 완료한 누적 회차 수
    val completedIntakeCount: Int,
    // 약 묶음이 삭제(보관)된 시각(ms). 활성 약이면 null
    val deletedAt: Long?,
)

/** 홈 카드에 남은 복용 일수를 표시하기 위한 활성 약 묶음별 일정 요약. */
data class GroupRemainingPeriod(
    val groupId: Long,
    val supplyDays: Int?,
    val totalIntakeCount: Int?,
    val completedIntakeCount: Int,
    val remainingScheduledDays: Int,
)

/** 취소되지 않은 실제 복약 회차의 첫 날짜와 마지막 날짜. */
data class MedicationDateBounds(/* 첫 날짜 */ val firstDate: String? = null, /* 마지막 날짜 */ val lastDate: String? = null)
