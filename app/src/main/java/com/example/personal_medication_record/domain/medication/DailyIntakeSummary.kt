package com.example.personal_medication_record.domain.medication

/** 오늘까지 취소되지 않은 하루 전체 예정 회차의 집계. 구성약 개수와 구분한다. */
data class DailyIntakeSummary(/* 복약에서 사용하는 날짜 */ val date: String, /* 집계 범위에 포함되는 전체 복약 회차 수 */ val scheduledDoses: Int, /* 집계 범위에서 복용 완료한 회차 수 */ val takenDoses: Int)

/** 개별 약 이름과 남은 복용 일정이 있는지 여부를 기록 탭에 전달한다. */
data class MedicationNameHistory(val name: String, val isCurrent: Boolean)
