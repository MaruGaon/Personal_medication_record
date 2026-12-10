package com.example.personal_medication_record.domain.medication

/** 등록·수정 양식의 복약 설정을 저장 계층에 전달한다. */
data class MedicationRegistration(
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 등록의 복용 일수 또는 수정의 변경 일수. 0은 반복 등록, null은 수정 시 기간 유지, 음수는 일수 차감이다.
    val supplyDays: Int?,
    // 등록한 약의 복용 가능한 ISO 요일. Room 일정 생성에 사용한다.
    val weekdays: Set<Int>,
    // 복약 가능한 날에 반복할 HH:mm 목록. 복용 일수에 이 개수를 곱해 목표를 만든다.
    val times: List<String>,
    // 한 회차에 함께 복용하는 개별 약과 각각의 1회 복용량.
    val items: List<MedicationRegistrationItem>,
) {
    init {
        require(name.isNotBlank())
        require(supplyDays == null || supplyDays in -MAX_SUPPLY_DAYS..MAX_SUPPLY_DAYS)
        require(weekdays.isNotEmpty() && weekdays.all { it in 1..7 })
        require(times.isNotEmpty() && times.distinct().size == times.size)
        require(times.all { Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(it) })
        require(items.isNotEmpty())
        require(supplyDays == null || supplyDays < ONGOING_SUPPLY_DAYS ||
            plannedIntakeUpperBound(supplyDays, weekdays.size, times.size) <= MAX_INTAKE_COUNT) {
            "총 복용 횟수가 너무 큽니다."
        }
    }

    /** 입력 일수 × 하루 복용 시간 수. 반복 복용이나 기간 유지에는 별도 회차 수가 없다. */
    val totalIntakeCount: Int? get() = supplyDays?.takeIf { it > ONGOING_SUPPLY_DAYS }?.times(times.size)

    companion object {
        // 복용 일수가 비어 있을 때 저장하는 반복 복용 표시
        const val ONGOING_SUPPLY_DAYS = 0
        // 반복 복용 일정을 한 번에 만드는 달력 일수
        const val ONGOING_WINDOW_DAYS = 365
        // 하나의 약 묶음에 입력할 수 있는 최대 복용 일수
        const val MAX_SUPPLY_DAYS = 365
        // 한 번의 저장에서 생성할 수 있는 최대 복약 회차 수
        const val MAX_INTAKE_COUNT = 3_000

        // 양식과 저장 계층에서 같은 회차 상한을 적용한다. 반복 기간은 52주와 하루로 구성된다.
        fun plannedIntakeUpperBound(
            // 설정한 복용 일수(0이면 반복 복용 기준 365일 적용)
            supplyDays: Int,
            // 일주일 중 복용하기로 선택한 요일 수(1~7)
            weekdayCount: Int,
            // 하루에 복용하기로 설정한 복약 시각 개수
            timeCount: Int,
        ): Int {
            val days = if (supplyDays == ONGOING_SUPPLY_DAYS) {
                (ONGOING_WINDOW_DAYS / 7) * weekdayCount + minOf(ONGOING_WINDOW_DAYS % 7, weekdayCount)
            } else {
                supplyDays
            }
            return days * timeCount
        }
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
