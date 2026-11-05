package com.example.personal_medication_record.domain.medication

/** 약 추가 화면에서 수집한 값을 저장 계층에 전달한다. UI/Room 타입에 의존하지 않는다. */
data class MedicationRegistration(
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 처방받은 약이 며칠 치인지 나타내는 일수
    val supplyDays: Int,
    // 등록한 약의 복용 가능한 ISO 요일. Room 일정 생성에 사용한다.
    val weekdays: Set<Int>,
    // 복약 가능한 날에 반복할 HH:mm 목록. 복용 일수에 이 개수를 곱해 목표를 만든다.
    val times: List<String>,
    // 한 회차에 함께 복용하는 개별 약과 각각의 1회 복용량.
    val items: List<MedicationRegistrationItem>,
) {
    init {
        require(name.isNotBlank())
        require(supplyDays in 1..MAX_SUPPLY_DAYS)
        require(weekdays.isNotEmpty() && weekdays.all { it in 1..7 })
        require(times.isNotEmpty() && times.distinct().size == times.size)
        require(times.all { Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(it) })
        require(items.isNotEmpty())
        require(supplyDays * times.size <= MAX_INTAKE_COUNT) { "총 복용 횟수가 너무 큽니다." }
    }

    /** 선택한 요일에 먹는 복용일 수 × 하루 복용 시간 수. 약 종류 수는 곱하지 않는다. */
    val totalIntakeCount: Int get() = supplyDays * times.size

    companion object {
        // 하나의 약 묶음에 입력할 수 있는 최대 복용 일수
        const val MAX_SUPPLY_DAYS = 365
        // 한 번의 저장에서 생성할 수 있는 최대 복약 회차 수
        const val MAX_INTAKE_COUNT = 3_000
    }
}

data class MedicationRegistrationItem(
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 한 번에 복용하는 약의 개수
    val doseAmount: Double,
    // 복용 개수의 저장 단위. 정·포·캡슐 중 하나
    val doseUnit: String,
    // 연결한 약품 사전의 품목코드. 직접 입력한 약은 null
    val catalogItemId: String? = null,
) {
    init {
        require(name.isNotBlank())
        DoseUnits.requireValidCount(doseAmount, doseUnit)
        require(catalogItemId == null || catalogItemId.isNotBlank())
    }
}
