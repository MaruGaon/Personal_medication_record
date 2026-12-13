package com.example.personal_medication_record.ui.home

import com.example.personal_medication_record.ui.home.components.DateSelectorItem
import com.example.personal_medication_record.ui.home.components.DateSelectorScrollRequest
import com.example.personal_medication_record.ui.medication.MedicationTime
import com.example.personal_medication_record.ui.medication.MedicationWeekday
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.domain.medication.MedicationRegistrationItem

/** DB Entity 대신 화면에 필요한 값만 전달한다. medications는 선택 날짜의 목록이다. */
data class HomeUiState(
    // 홈 가로 날짜 줄에 표시할 날짜와 요일.
    val dates: List<DateSelectorItem>,
    // 사용자가 선택한 날짜의 DB 조회 키
    val selectedDateKey: String,
    // 선택한 날짜를 화면에 보여 주는 문구
    val selectedDateLabel: String,
    // 홈의 선택 날짜에 표시할 약 회차 카드 목록.
    val medications: List<MedicationUiItem> = emptyList(),
    // 로딩 여부
    val isLoading: Boolean = false,
    // 조회 실패 시 사용자에게 보여 줄 메시지
    val loadError: String? = null,
    // 선택 날짜를 보정했을 때 보여 줄 안내
    val dateNotice: String? = null,
    // 날짜 선택 줄의 이동 대상과 요청 ID
    val dateScrollRequest: DateSelectorScrollRequest? = null,
    // 지정된 복약 회차의 카드로 스크롤하라는 요청
    val recordScrollRequest: HomeRecordScrollRequest? = null,
    // 선택 날짜가 오늘이어서 복용 상태를 양방향으로 바꿀 수 있는지 여부
    val canChangeIntakeStatus: Boolean = false,
    // 선택 날짜가 어제여서 미복용 회차를 복용 완료로만 변경할 수 있는지 여부
    val canMarkYesterdayTaken: Boolean = false,
    // 선택 날짜가 오늘 이후여서 약 일정을 수정·삭제할 수 있는지 여부
    val canModifyMedications: Boolean = false,
    // 복용 상태 저장 중이라 버튼을 잠시 비활성화할 회차 ID.
    val changingRecordIds: Set<Long> = emptySet(),
    // 선택한 날짜와 별개로 날짜 줄에서 오늘을 표시하는 기기 현지 날짜.
    val todayDateKey: String? = null,
)

/** 기록 화면에서 지정한 날짜의 특정 약 카드로 한 번 이동한다. */
data class HomeRecordScrollRequest(/* DB 조회와 화면 날짜 선택에 쓰는 YYYY-MM-DD 키 */ val dateKey: String, /* 화면에서 복약 카드를 구분하는 ID */ val medicationId: String, /* 요청 식별자 */ val requestId: Int)

data class MedicationUiItem(
    // 현재 처리하는 항목을 구분하는 식별자
    val id: String,
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 화면에 표시할 예정 시각
    val timeLabel: String,
    // 홈 카드에서 보여 줄 복용량 또는 약 종류 개수
    val doseLabel: String,
    // 회차가 복용 완료 상태인지 여부
    val isTaken: Boolean = false,
    // DB에 저장된 복약 회차의 고유 ID
    val recordId: Long? = null,
    // 화면에 표시할 실제 복용 완료 시각
    val takenTimeLabel: String? = null,
    // 길게 눌러 상세를 열었을 때 보여 주는 선택 회차의 구성 약
    val detailItems: List<MedicationDetailItem> = emptyList(),
    // 삭제한 약의 회차는 이력으로 표시하고 상태 변경은 막는다.
    val isArchived: Boolean = false,
    // 약 묶음 ID. 홈 카드에 묶음별 남은 기간을 연결할 때 사용한다.
    val groupId: Long? = null,
    // 홈 카드 하단 용량·종류 뒤에 표시할 남은 기간 문구(예: "5일 남음", "오늘까지").
    val remainingPeriodLabel: String? = null,
)

data class MedicationDetailItem(val name: String, val doseLabel: String)

/** 복약 상세 팝업에서 약 상세 정보 화면으로 연결할 사전 매칭 결과. */
data class MedicationDetailSearchTarget(val query: String, val itemSeq: String?)

/** 상세 팝업에서 조회가 끝난 뒤 표시할 복용 시작일과 남은 기간. */
data class MedicationScheduleDetails(val firstTakenDate: String, val remainingPeriod: String)

/** 입력 결과. 요일은 ISO 값, 시간은 시·분으로 유지해 이후 ViewModel/DB에 전달한다. */
data class MedicationForm(
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 양식에서 반복 복용일로 지정한 요일 집합.
    val weekdays: Set<MedicationWeekday>,
    // 양식에서 설정한 복용 시각 목록.
    val times: List<MedicationTime>,
    // 약 추가·수정에서 한 회차의 구성약으로 저장할 이름과 용량.
    val medicines: List<MedicationFormItem>,
    /** 등록의 복용 일수 또는 수정의 추가 일수. */
    val supplyDays: Int? = null,
) {
    // 약 추가·수정 ViewModel이 Compose 양식을 Room 저장용 도메인 값으로 검증하고 변환한다.
    fun toRegistration(
        // 기존 약 수정 모드인지 여부(true이면 추가 일수 미입력 시 null 유지, false이면 계속 복용 기본값 적용)
        isEditing: Boolean = false,
    ): MedicationRegistration = MedicationRegistration(
        name = name.trim(),
        supplyDays = if (isEditing) supplyDays?.takeUnless { it == MedicationRegistration.ONGOING_SUPPLY_DAYS }
            else supplyDays ?: MedicationRegistration.ONGOING_SUPPLY_DAYS,
        weekdays = weekdays.map { it.isoDay }.toSet(),
        times = times.map { it.storageValue },
        items = medicines.map { MedicationRegistrationItem(it.name.trim(), it.doseAmount, it.doseUnit, it.catalogItemId) },
    )
}

/** 약 이름과 1회 복용량을 함께 전달해 이후 DB 저장 시 서로 대응되도록 한다. */
data class MedicationFormItem(
    // 현재 복약 항목 또는 제품의 이름
    val name: String,
    // 한 번에 복용하는 약의 개수
    val doseAmount: Double,
    // 복용 개수의 저장 단위. 정·포·캡슐 중 하나
    val doseUnit: String = "정",
    // 연결한 약품 사전의 품목코드. 직접 입력한 약은 null
    val catalogItemId: String? = null,
)
