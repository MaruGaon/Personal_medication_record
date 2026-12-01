package com.example.personal_medication_record.domain.medication

import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.ui.medication.AddMedicationUiState
import com.example.personal_medication_record.ui.medication.MedicationNameInput
import com.example.personal_medication_record.ui.medication.MedicationTime
import com.example.personal_medication_record.ui.medication.MedicationTimeInput
import com.example.personal_medication_record.ui.medication.MedicationWeekday
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 복약 일정 슬롯 계산, 등록 모델 검증 및 약 추가·수정 폼 상태 검증 단위 테스트. */
class MedicationScheduleAndRegistrationTest {

    @Test
    fun slotsFrom_skipsSlotsBeforeStartTimeAndOrdersByDateTime() {
        // 2026-11-26(목, ISO=4) 10:00 기준
        val start = thursdayMillis(10, 0)
        val slots = MedicationSchedule.slotsFrom(
            weekdays = setOf(4, 5), // 목, 금
            times = listOf("18:00", "08:00", "08:00"),
            from = start,
        ).take(3).toList()

        assertEquals(
            listOf("2026-11-26:18:00", "2026-11-27:08:00", "2026-11-27:18:00"),
            slots.map { it.key },
        )
    }

    @Test
    fun dateBoundaries_startOfDayAndNextMidnight_areConsistent() {
        val sample = thursdayMillis(15, 45)
        val start = MedicationSchedule.startOfDay(sample)
        val nextMidnight = MedicationSchedule.nextMidnightAfter(sample)

        assertEquals("2026-11-26", MedicationSchedule.dateAt(start))
        assertEquals("2026-11-27", MedicationSchedule.dateAt(nextMidnight))
        assertTrue(sample in start..<nextMidnight)
    }

    @Test
    fun registration_ongoingSupplyDaysHasNoTotalIntakeCount() {
        val ongoing = MedicationRegistration(
            name = "혈압약",
            supplyDays = MedicationRegistration.ONGOING_SUPPLY_DAYS,
            weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
            times = listOf("08:00"),
            items = listOf(MedicationRegistrationItem("아모디핀정", 1.0, "정")),
        )
        assertNull(ongoing.totalIntakeCount)

        val finite = ongoing.copy(supplyDays = 5, times = listOf("08:00", "20:00"))
        assertEquals(10, finite.totalIntakeCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun registration_rejectsIntakeCountExceedingUpperBound() {
        // 365일 × 하루 10회 = 3,650회 > MAX_INTAKE_COUNT(3,000)
        val tenTimes = (8..17).map { "%02d:00".format(it) }
        MedicationRegistration(
            name = "과다 회차 약",
            supplyDays = 365,
            weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
            times = tenTimes,
            items = listOf(MedicationRegistrationItem("테스트정", 1.0, "정")),
        )
    }

    @Test
    fun addMedicationUiState_detectsDuplicateTimesAndSupplyLimit() {
        val valid = AddMedicationUiState(
            representativeName = "아침약",
            weekdays = setOf(MedicationWeekday.MONDAY),
            times = listOf(MedicationTimeInput(0, MedicationTime(8, 0))),
            medicines = listOf(MedicationNameInput(0, "타이레놀정", "1", "정")),
            supplyDays = "7",
        )
        assertTrue(valid.canSubmit(isEditing = false))

        val duplicateTime = valid.copy(
            times = listOf(
                MedicationTimeInput(0, MedicationTime(8, 0)),
                MedicationTimeInput(1, MedicationTime(8, 0)),
            ),
        )
        assertTrue(duplicateTime.hasDuplicateTimes)
        assertFalse(duplicateTime.canSubmit(isEditing = false))

        val exceedEditDays = valid.copy(supplyDays = "10")
        assertTrue(
            exceedEditDays.exceedsSupplyDaysLimit(
                isEditing = true,
                isOngoingEdit = false,
                existingSupplyDays = 360,
            ),
        )
        assertFalse(
            exceedEditDays.canSubmit(
                isEditing = true,
                isOngoingEdit = false,
                existingSupplyDays = 360,
            ),
        )
    }

    @Test
    fun addMedicationUiState_appendDetectedNamesSkipsDuplicatesAndKeepsDose() {
        val initial = AddMedicationUiState(
            medicines = listOf(MedicationNameInput(0, "타이레놀정", "2", "캡슐")),
        )
        val updated = initial.appendDetectedNames(
            batchId = "batch-1",
            detected = listOf(
                CatalogMedication("1001", "타이레놀정"),
                CatalogMedication("1002", "코자정"),
            ),
        )

        assertEquals(2, updated.medicines.size)
        assertEquals("타이레놀정", updated.medicines[0].name)
        assertEquals("2", updated.medicines[0].doseAmount)
        assertEquals("캡슐", updated.medicines[0].doseUnit)
        assertEquals("코자정", updated.medicines[1].name)
        assertEquals("1002", updated.medicines[1].catalogItemId)
    }

    private fun thursdayMillis(hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, 10)
            set(Calendar.DAY_OF_MONTH, 26)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
