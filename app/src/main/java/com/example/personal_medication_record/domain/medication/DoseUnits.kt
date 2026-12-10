package com.example.personal_medication_record.domain.medication

/** UI와 개인 기록 DB에서 공통으로 사용하는 복용 개수 단위. */
object DoseUnits {
    // 약 추가·수정의 단위 선택과 저장 검증에서 허용하는 단위 목록.
    val values: List<String> = listOf("정", "포", "캡슐")

    // 약 등록 도메인과 Room 쓰기에서 1회 복용량의 수치·단위를 검증한다.
    fun requireValidCount(
        // 0보다 큰 유한한 값인지 검증할 1회 복용 개수
        amount: Double,
        // 허용 단위 목록(정·포·캡슐)에 속하는지 검증할 복용 단위
        unit: String,
    ) {
        require(amount.isFinite() && amount > 0) { "복용 개수는 0보다 커야 합니다." }
        require(unit in values) { "복용 단위는 정, 포, 캡슐만 사용할 수 있습니다." }
    }
}
