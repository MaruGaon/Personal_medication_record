package com.example.personal_medication_record.ui.medication

import android.content.Context
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.DrugNameText
import com.example.personal_medication_record.domain.medication.DoseUnits
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.ui.home.MedicationForm
import com.example.personal_medication_record.ui.home.MedicationFormItem
import java.util.Locale

/** UI 순서는 일~토, 저장용 값은 ISO 요일(월=1, 일=7)이다. */
enum class MedicationWeekday(/* 화면 표시 문구 리소스 ID */ val labelRes: Int, /* ISO 요일 번호. 월요일은 1, 일요일은 7 */ val isoDay: Int) {
    SUNDAY(R.string.sunday_short, 7), MONDAY(R.string.monday_short, 1),
    TUESDAY(R.string.tuesday_short, 2), WEDNESDAY(R.string.wednesday_short, 3),
    THURSDAY(R.string.thursday_short, 4), FRIDAY(R.string.friday_short, 5),
    SATURDAY(R.string.saturday_short, 6),
}

data class MedicationTime(/* 복약에서 사용하는 시 */ val hour: Int, /* 복약에서 사용하는 분 */ val minute: Int) {
    init { require(hour in 0..23 && minute in 0..59) }
    // 자정부터 복용 예정 시각까지의 분 수
    val minutesOfDay: Int get() = hour * 60 + minute
    // DB에 저장하는 24시간제 시·분 문자열
    val storageValue: String get() = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
    // 홈·기록·약 입력 화면에서 시·분 값을 현지화한 표시 시각으로 변환한다.
    fun displayLabel(
        // 현지화된 오전/오후 시각 포맷 문자열을 조회할 안드로이드 컨텍스트
        context: Context,
    ): String = context.getString(
        if (hour < 12) R.string.time_am else R.string.time_pm,
        if (hour % 12 == 0) 12 else hour % 12,
        minute,
    )
}

data class MedicationTimeInput(/* 입력 행을 구분하는 식별자 */ val id: Int, /* 복약에서 사용하는 시각 */ val time: MedicationTime)
// 복용량 선택 메뉴에 표시할 수 있는 저장 단위 목록
val MedicationDoseUnits: List<String> = DoseUnits.values

// 정·포·캡슐 단위에 대응하는 문자열 리소스를 찾는다.
internal fun doseUnitLabelRes(
    // 문자열 리소스로 변환할 복용량 단위 문자열(정·포·캡슐 등)
    unit: String,
): Int? = when (unit) {
    "정" -> R.string.dose_unit_tablet
    "포" -> R.string.dose_unit_packet
    "캡슐" -> R.string.dose_unit_capsule
    else -> null
}

// 홈과 기록에서 표시할 복용량 단위를 문자열로 반환한다.
internal fun Context.doseUnitLabel(
    // 화면에 표시할 문자열로 변환할 저장용 복용량 단위
    unit: String,
): String =
    doseUnitLabelRes(unit)?.let { getString(it) } ?: unit

data class MedicationNameInput(
    // 입력 행을 구분하는 식별자
    val id: Int,
    // 현재 복약 항목 또는 제품의 이름
    val name: String = "",
    // 한 번에 복용하는 약의 개수
    val doseAmount: String = "1",
    // 복용 개수의 저장 단위. 정·포·캡슐 중 하나
    val doseUnit: String = "정",
    // 연결한 약품 사전의 품목코드. 직접 입력한 약은 null
    val catalogItemId: String? = null,
) {
    // 유효한 복용량 여부
    val hasValidDose: Boolean get() = doseAmount.toDoubleOrNull()?.let { it.isFinite() && it > 0 } == true
}

/** UI 초안. Room Entity와 분리하며 입력이 끝나면 MedicationForm으로 전달한다. */
data class AddMedicationUiState(
    // 복약 목록에 표시할 약 묶음의 대표 이름
    val representativeName: String = "",
    // 현재 양식에서 선택한 반복 복용 요일.
    val weekdays: Set<MedicationWeekday> = emptySet(),
    // 약 등록·수정 초안에 담긴 복용 시각 입력 줄.
    val times: List<MedicationTimeInput> = listOf(MedicationTimeInput(0, MedicationTime(9, 50))),
    // 약 등록·수정 초안에 담긴 구성약 입력 줄.
    val medicines: List<MedicationNameInput> = listOf(MedicationNameInput(0)),
    // 같은 OCR 결과를 입력 폼에 두 번 반영하지 않도록 저장한 배치 ID
    val lastAppliedOcrBatch: String? = null,
    // 처방받은 약이 며칠 치인지 나타내는 일수
    val supplyDays: String = "",
    // 약 수정 화면에서 입력한 복용 일수를 기존 기간에서 뺄지 여부(false면 추가)
    val subtractSupplyDays: Boolean = false,
) {
    // 빈 입력은 반복 복용 표시로 바꾸고, 범위를 벗어난 숫자는 유효하지 않은 값으로 남긴다.
    val supplyDaysValue: Int? get() = if (supplyDays.isBlank()) MedicationRegistration.ONGOING_SUPPLY_DAYS
        else supplyDays.toIntOrNull()?.takeIf { it in 1..MedicationRegistration.MAX_SUPPLY_DAYS }

    // 기간 지정 약 수정에서 현재 남은 예정 회차를 기준으로 줄일 수 있는 최대 일수를 계산한다.
    fun maxSubtractDays(
        // 현재 남아 있는 예정 복약 회차 수
        existingRemainingCount: Int,
    ): Int {
        if (existingRemainingCount <= 0 || times.isEmpty()) return 0
        val approxDays = (existingRemainingCount + times.size - 1) / times.size
        return approxDays.coerceIn(1, MedicationRegistration.MAX_SUPPLY_DAYS)
    }

    // 현재 화면 모드(등록/수정, 계속 복용 전환, 추가/빼기)에서 입력 가능한 최대 일수를 반환한다.
    fun maxEditableSupplyDays(
        // 약 수정 모드 여부(false면 신규 등록)
        isEditing: Boolean,
        // 계속 복용 약을 수정 중인지 여부
        isOngoingEdit: Boolean = false,
        // 수정 대상 약에 기존 등록되어 있는 총 복용 일수
        existingSupplyDays: Int? = null,
        // 수정 대상 약의 현재 남아 있는 예정 복약 회차 수
        existingRemainingCount: Int = 0,
    ): Int = when {
        !isEditing || isOngoingEdit -> MedicationRegistration.MAX_SUPPLY_DAYS
        subtractSupplyDays -> maxSubtractDays(existingRemainingCount)
        existingSupplyDays != null -> (MedicationRegistration.MAX_SUPPLY_DAYS - existingSupplyDays).coerceAtLeast(0)
        else -> MedicationRegistration.MAX_SUPPLY_DAYS
    }

    // 추가·수정 시 예정 복약 회차 수가 최대 허용 상한(MAX_INTAKE_COUNT)을 초과하는지 확인한다.
    fun exceedsIntakeLimit(
        // 약 수정 모드 여부(false면 신규 등록)
        isEditing: Boolean,
        // 계속 복용 약을 기간 지정으로 수정 중인지 여부
        isOngoingEdit: Boolean = false,
        // 수정 대상 약의 현재 남아 있는 예정 복약 회차 수
        existingRemainingCount: Int = 0,
    ): Boolean {
        // 입력된 복용 일수(유효하지 않으면 상한 초과 판정을 건너뛴다)
        val days = supplyDaysValue ?: return false
        if (isEditing && isOngoingEdit) {
            return MedicationRegistration.plannedIntakeUpperBound(days, weekdays.size, times.size) >
                MedicationRegistration.MAX_INTAKE_COUNT
        }
        if (isEditing && days == MedicationRegistration.ONGOING_SUPPLY_DAYS) {
            return existingRemainingCount > MedicationRegistration.MAX_INTAKE_COUNT
        }
        if (isEditing && subtractSupplyDays) {
            val reduced = (existingRemainingCount - days * times.size).coerceAtLeast(0)
            return reduced > MedicationRegistration.MAX_INTAKE_COUNT
        }
        // 새로 생성될 예정 회차 수의 상한 추정치
        val planned = MedicationRegistration.plannedIntakeUpperBound(days, weekdays.size, times.size)
        return (if (isEditing) existingRemainingCount + planned else planned) > MedicationRegistration.MAX_INTAKE_COUNT
    }

    // 기간 지정 약 수정 시 추가·차감 일수가 허용 범위를 넘는지 확인한다.
    fun exceedsSupplyDaysLimit(
        // 약 수정 모드 여부(false면 신규 등록)
        isEditing: Boolean,
        // 계속 복용 약을 수정 중인지 여부
        isOngoingEdit: Boolean = false,
        // 수정 대상 약에 기존 등록되어 있는 총 복용 일수
        existingSupplyDays: Int? = null,
        // 수정 대상 약의 현재 남아 있는 예정 복약 회차 수
        existingRemainingCount: Int = 0,
    ): Boolean {
        if (!isEditing || isOngoingEdit) return false
        // 수정 폼에 입력된 변경 복용 일수
        val days = supplyDaysValue ?: return false
        if (days == MedicationRegistration.ONGOING_SUPPLY_DAYS) return false
        if (subtractSupplyDays) return days > maxSubtractDays(existingRemainingCount)
        return (existingSupplyDays ?: 0) + days > MedicationRegistration.MAX_SUPPLY_DAYS
    }
    // 동일한 시·분에 중복 입력된 복약 시간이 있는지 여부
    val hasDuplicateTimes: Boolean get() = times.map { it.time }.distinct().size != times.size

    // 폼의 필수값, 복용량, 중복 시각, 회차·일수 상한을 모두 검증해 저장 버튼 활성화 여부를 반환한다.
    fun canSubmit(
        // 약 수정 모드 여부(false면 신규 등록)
        isEditing: Boolean,
        // 계속 복용 약을 수정 중인지 여부
        isOngoingEdit: Boolean = false,
        // 수정 대상 약의 현재 남아 있는 예정 복약 회차 수
        existingRemainingCount: Int = 0,
        // 수정 대상 약에 기존 등록되어 있는 총 복용 일수
        existingSupplyDays: Int? = null,
    ): Boolean {
        // 실제 저장 대상에 포함되는 구성약 입력 행 목록
        val submittedMedicines = medicinesForSubmission(isEditing)
        return representativeName.isNotBlank() && supplyDaysValue != null && weekdays.isNotEmpty() &&
            times.isNotEmpty() && !hasDuplicateTimes &&
            !exceedsIntakeLimit(isEditing, isOngoingEdit, existingRemainingCount) &&
            !exceedsSupplyDaysLimit(isEditing, isOngoingEdit, existingSupplyDays, existingRemainingCount) &&
            submittedMedicines.isNotEmpty() &&
            submittedMedicines.all { it.name.isNotBlank() && it.hasValidDose && it.doseUnit in MedicationDoseUnits }
    }

    private fun medicinesForSubmission(
        // 약 수정 모드 여부(true면 빈 행도 검증 대상에 포함, false면 이름 있는 행만 추출)
        isEditing: Boolean,
    ): List<MedicationNameInput> =
        if (isEditing) medicines else medicines.filter { it.name.isNotBlank() }

    // 약 추가·수정에서 요일 버튼을 누를 때 해당 요일을 선택하거나 해제한다.
    fun toggleWeekday(
        // 선택 상태를 반전시킬 대상 복용 요일
        day: MedicationWeekday,
    ): AddMedicationUiState =
        copy(weekdays = if (day in weekdays) weekdays - day else weekdays + day)

    // 약 등록·수정에서 숫자로 이루어진 복용 일수 입력을 초안에 반영한다.
    fun updateSupplyDays(
        // 사용자가 새로 입력한 복용 일수 문자열
        value: String,
    ): AddMedicationUiState =
        if (value.all { it in '0'..'9' }) copy(supplyDays = value) else this

    // 약 수정에서 일수 추가·빼기 모드를 전환한다. 오입력을 막기 위해 모드 전환 시 입력 중이던 일수를 비운다.
    fun setSubtractSupplyDays(
        // 일수 빼기 모드로 전환할지 여부(false면 일수 추가 모드)
        subtract: Boolean,
    ): AddMedicationUiState =
        if (subtractSupplyDays == subtract) this else copy(subtractSupplyDays = subtract, supplyDays = "")

    // 지정한 시간 입력 줄의 시·분 값을 초안에서 바꾼다.
    fun updateTime(
        // 변경할 복용 시간 입력 행의 고유 ID
        id: Int,
        // 해당 행에 새로 반영할 복용 시각
        time: MedicationTime,
    ): AddMedicationUiState =
        copy(times = times.map { if (it.id == id) it.copy(time = time) else it })

    // 복용 시간 추가 버튼에서 아직 쓰지 않은 시각과 새 행을 만든다.
    fun addTime(): AddMedicationUiState {
        // 중복 시간을 추가하지 않도록 이미 지정한 복용 시각을 자정 기준 분으로 모은 집합
        val used = times.map { it.time.minutesOfDay }.toSet()
        // 마지막 입력 시각에서 한 시간 뒤를 새 복용 시간의 탐색 시작점으로 사용
        val start = ((times.lastOrNull()?.time?.minutesOfDay ?: 0) + 60) % 1440
        // 탐색 시작점부터 순서대로 찾아낸 첫 번째 비어 있는 복용 시각
        val next = (0 until 1440).asSequence().map { (start + it) % 1440 }.firstOrNull { it !in used } ?: return this
        return copy(times = times + MedicationTimeInput((times.maxOfOrNull { it.id } ?: -1) + 1,
            MedicationTime(next / 60, next % 60)))
    }

    // 시간 행을 삭제하되 입력 폼에 최소 한 개는 남긴다.
    fun removeTime(
        // 삭제할 복용 시간 입력 행의 고유 ID
        id: Int,
    ): AddMedicationUiState = if (times.size > 1) copy(times = times.filterNot { it.id == id }) else this

    // 개별 약 이름을 직접 편집할 때 선택했던 카탈로그 ID도 초기화한다.
    fun updateMedicine(
        // 이름을 수정할 개별 약 입력 행의 고유 ID
        id: Int,
        // 사용자가 입력한 새 약 이름 문자열
        name: String,
    ): AddMedicationUiState =
        copy(medicines = medicines.map { input -> if (input.id == id) input.copy(name = name,
            catalogItemId = input.catalogItemId.takeIf { input.name == name }) else input })

    // 자동완성 후보를 누르면 공식 이름과 품목코드를 해당 약 입력 줄에 함께 반영한다.
    fun selectMedicine(
        // 후보를 반영할 개별 약 입력 행의 고유 ID
        id: Int,
        // 자동완성 목록에서 선택한 약품 사전 항목
        medicine: CatalogMedication,
    ): AddMedicationUiState =
        copy(medicines = medicines.map { input ->
            if (input.id == id) input.copy(name = medicine.name, catalogItemId = medicine.itemSeq) else input
        })

    /** 이름만 반영한다. 기존 복용 개수는 덮어쓰지 않고 새 행도 기존 기본값을 사용한다. */
    // 카메라·갤러리 OCR에서 확정한 이름을 빈 입력 줄과 새 행에 넣고 이미 처리한 배치를 걸러낸다.
    fun appendDetectedNames(
        // 같은 OCR 결과가 중복 반영되지 않도록 구분하는 배치 ID
        batchId: String,
        // OCR 후보 선택에서 확정해 폼에 추가할 약품 목록
        detected: List<CatalogMedication>,
    ): AddMedicationUiState {
        if (batchId.isBlank() || batchId == lastAppliedOcrBatch) return this
        // OCR에서 확정한 이름을 기존 빈칸과 추가 행에 반영한 결과.
        val rows = medicines.toMutableList()
        // 복원할 약 입력이나 시간 행을 연결하는 ID 목록.
        val ids = rows.mapNotNull { it.catalogItemId }.toMutableSet()
        // 화면 재생성 뒤 복원할 약 이름 입력 목록.
        val names = rows.filter { it.catalogItemId == null && it.name.isNotBlank() }
            .map { DrugNameText.comparableName(it.name) }.toSet()
        // 다음 식별자
        var nextId = (rows.maxOfOrNull { it.id } ?: -1) + 1
        detected.forEach { medicine ->
            // 현재 항목을 표시하거나 조회할 때 사용하는 이름
            val name = medicine.name.trim()
            // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
            val key = DrugNameText.comparableName(name)
            if (name.isBlank() || medicine.itemSeq in ids || key in names) return@forEach
            // 항목이 비어 있는 경우를 확인하기 위한 입력
            val empty = rows.indexOfFirst { it.name.isBlank() &&
                it.doseAmount == "1" && it.doseUnit == "정" && it.catalogItemId == null }
            if (empty >= 0) {
                rows[empty] = rows[empty].copy(name = name, catalogItemId = medicine.itemSeq)
            } else {
                rows += MedicationNameInput(nextId++, name = name, catalogItemId = medicine.itemSeq)
            }
            ids += medicine.itemSeq
        }
        return copy(medicines = rows, lastAppliedOcrBatch = batchId)
    }

    // 개별 약의 복용량 입력을 검증 가능한 숫자 형태로 초안에 반영한다.
    fun updateDoseAmount(
        // 복용량을 변경할 개별 약 입력 행의 고유 ID
        id: Int,
        // 사용자가 새로 입력한 1회 복용량 문자열
        value: String,
    ): AddMedicationUiState =
        if (value.matches(Regex("[0-9]*\\.?[0-9]*"))) {
            copy(medicines = medicines.map { if (it.id == id) it.copy(doseAmount = value) else it })
        } else this

    // 복용량 단위 메뉴에서 고른 값을 해당 약 입력 줄에 반영한다.
    fun updateDoseUnit(
        // 복용량 단위를 변경할 개별 약 입력 행의 고유 ID
        id: Int,
        // 선택한 복용량 단위 문자열(정·포·캡슐 중 하나)
        unit: String,
    ): AddMedicationUiState =
        if (unit in MedicationDoseUnits) {
            copy(medicines = medicines.map { if (it.id == id) it.copy(doseUnit = unit) else it })
        } else this

    // 양식의 약 추가 버튼에서 고유 ID를 가진 빈 약 입력 줄을 만든다.
    fun addMedicine(): AddMedicationUiState =
        copy(medicines = medicines + MedicationNameInput((medicines.maxOfOrNull { it.id } ?: -1) + 1))

    // 개별 약 입력 줄을 제거하되 양식에는 최소 한 줄을 남긴다.
    fun removeMedicine(
        // 삭제할 개별 약 입력 행의 고유 ID
        id: Int,
    ): AddMedicationUiState =
        if (medicines.size > 1) copy(medicines = medicines.filterNot { it.id == id }) else this

    // 저장 버튼을 눌렀을 때 초안을 정리해 Repository로 전달할 복약 입력 모델로 바꾼다.
    fun toForm(
        // 약 수정 모드 여부(false면 신규 등록)
        isEditing: Boolean = false,
        // 계속 복용 약을 수정 중인지 여부
        isOngoingEdit: Boolean = false,
        // 수정 대상 약의 현재 남아 있는 예정 복약 회차 수
        existingRemainingCount: Int = 0,
        // 수정 대상 약에 기존 등록되어 있는 총 복용 일수
        existingSupplyDays: Int? = null,
    ): MedicationForm {
        check(canSubmit(isEditing, isOngoingEdit, existingRemainingCount, existingSupplyDays))
        val rawDays = requireNotNull(supplyDaysValue)
        val signedDays = if (isEditing && !isOngoingEdit && subtractSupplyDays && rawDays > 0) -rawDays else rawDays
        return MedicationForm(representativeName.trim(), weekdays.toSet(),
            times.map { it.time }.sortedBy { it.minutesOfDay },
            medicinesForSubmission(isEditing).map {
                MedicationFormItem(it.name.trim(), it.doseAmount.toDouble(), it.doseUnit, it.catalogItemId)
            },
            supplyDays = signedDays)
    }
}

/** Bundle에 저장 가능한 배열·문자열로 바꿔 회전이나 프로세스 재생성 후 입력을 복원한다. */
val AddMedicationUiStateSaver: Saver<AddMedicationUiState, Any> = mapSaver(
    save = { state -> mapOf(
        "name" to state.representativeName,
        "supplyDays" to state.supplyDays,
        "subtractSupplyDays" to state.subtractSupplyDays,
        "weekdays" to state.weekdays.map { it.isoDay }.toIntArray(),
        "timeIds" to state.times.map { it.id }.toIntArray(),
        "hours" to state.times.map { it.time.hour }.toIntArray(),
        "minutes" to state.times.map { it.time.minute }.toIntArray(),
        "medicineIds" to state.medicines.map { it.id }.toIntArray(),
        "medicineNames" to ArrayList(state.medicines.map { it.name }),
        "medicineDoses" to ArrayList(state.medicines.map { it.doseAmount }),
        "medicineDoseUnits" to ArrayList(state.medicines.map { it.doseUnit }),
        "medicineCatalogIds" to ArrayList(state.medicines.map { it.catalogItemId ?: "" }),
        "lastAppliedOcrBatch" to (state.lastAppliedOcrBatch ?: ""),
    ) },
    restore = { saved ->
        // 시각 식별자 목록
        val timeIds = saved["timeIds"] as IntArray
        // 저장된 복용 시각 중 각 행의 시 값.
        val hours = saved["hours"] as IntArray
        // 저장된 복용 시각 중 각 행의 분 값.
        val minutes = saved["minutes"] as IntArray
        // 약 식별자 목록
        val medicineIds = saved["medicineIds"] as IntArray
        // 화면 재생성 뒤 복원할 약 이름 입력 목록.
        val names = saved["medicineNames"] as List<*>
        // 화면 재생성 뒤 각 약의 복용량 입력을 복원할 저장 값.
        val doses = saved["medicineDoses"] as? List<*>
        // 복원 시 각 약 입력 행에 연결하는 단위 목록.
        val units = saved["medicineDoseUnits"] as? List<*>
        // 약품 사전 식별자 목록
        val catalogIds = saved["medicineCatalogIds"] as? List<*>
        // ISO 요일 번호로 정규화한 복약 요일 집합
        val isoDays = (saved["weekdays"] as IntArray).toSet()
        AddMedicationUiState(
            representativeName = saved["name"] as String,
            supplyDays = saved["supplyDays"] as? String ?: "",
            subtractSupplyDays = saved["subtractSupplyDays"] as? Boolean ?: false,
            weekdays = MedicationWeekday.entries.filter { it.isoDay in isoDays }.toSet(),
            times = timeIds.indices.map { MedicationTimeInput(timeIds[it], MedicationTime(hours[it], minutes[it])) },
            medicines = medicineIds.indices.map {
                MedicationNameInput(medicineIds[it], names[it] as String, doses?.getOrNull(it) as? String ?: "1",
                    (units?.getOrNull(it) as? String)?.takeIf { unit -> unit in MedicationDoseUnits } ?: "정",
                    (catalogIds?.getOrNull(it) as? String)?.takeIf { value -> value.isNotEmpty() })
            },
            lastAppliedOcrBatch = (saved["lastAppliedOcrBatch"] as? String)?.takeIf { it.isNotEmpty() },
        )
    },
)
