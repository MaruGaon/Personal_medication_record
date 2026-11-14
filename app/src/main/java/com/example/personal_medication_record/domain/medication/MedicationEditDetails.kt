package com.example.personal_medication_record.domain.medication

/** 선택한 복약 회차가 속한 약 묶음의 현재 편집 값. 과거 스냅샷과 구분한다. */
data class MedicationEditDetails(
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 처방받은 약이 며칠 치인지 나타내는 일수
    val supplyDays: Int?,
    // 수정 화면에서 체크 상태로 복원할 ISO 요일 집합.
    val weekdays: Set<Int>,
    // 수정 화면에서 복원할 현재 묶음의 반복 복약 시간.
    val times: List<String>,
    // 수정 화면을 채울 현재 구성약 이름·용량·품목코드 목록.
    val medicines: List<MedicationRegistrationItem>,
    // 기간 지정 약 수정 시 UI의 최대 회차 검증을 DAO와 맞추기 위한 기존 남은 회차 수.
    val remainingIntakeCount: Int = 0,
)
