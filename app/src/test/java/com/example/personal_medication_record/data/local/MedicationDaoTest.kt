package com.example.personal_medication_record.data.local

import android.app.Application
import androidx.room.Room
import com.example.personal_medication_record.data.local.dao.MedicationDao
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.domain.medication.MedicationRegistrationItem
import java.util.Calendar
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Room in-memory DB 기반 복약 등록·반복 보충·복용 완료·보관(삭제) 트랜잭션 단위 테스트. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MedicationDaoTest {
    private lateinit var database: MedicationDatabase
    private lateinit var dao: MedicationDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            MedicationDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.medicationDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun registerMedication_createsExpectedFiniteRecordsAndSnapshots() = runBlocking {
        val createdAt = localMillis(2026, 11, 26, 7, 0)
        val groupId = dao.registerMedication(
            registration = MedicationRegistration(
                name = "감기약",
                supplyDays = 2,
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("08:00", "20:00"),
                items = listOf(
                    MedicationRegistrationItem("타이레놀정", 1.0, "정"),
                    MedicationRegistrationItem("비타민C", 2.0, "캡슐"),
                ),
            ),
            createdAt = createdAt,
        )

        val records = dao.getGroupRecords(groupId)
        assertEquals(4, records.size)
        val firstIntake = dao.getIntake(records.first().id)
        assertNotNull(firstIntake)
        assertEquals(2, firstIntake!!.items.size)
        assertEquals("감기약", firstIntake.record.groupNameSnapshot)
    }

    @Test
    fun reconcileOngoingSchedule_afterMultiYearGap_generatesOnlyCurrent365DayWindow() = runBlocking {
        // 2026-01-01에 반복 복용(supplyDays = 0) 약 등록 -> 2026-01-01 ~ 2026-12-31 (365건) 생성
        val registeredAt = localMillis(2026, 1, 1, 7, 0)
        val groupId = dao.registerMedication(
            registration = MedicationRegistration(
                name = "혈압약",
                supplyDays = MedicationRegistration.ONGOING_SUPPLY_DAYS,
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("08:00"),
                items = listOf(MedicationRegistrationItem("코자정", 1.0, "정")),
            ),
            createdAt = registeredAt,
        )
        val initialCount = dao.getGroupRecords(groupId).size
        assertEquals(365, initialCount)

        // 5년 뒤(2031-05-01)로 시계 점프 후 보충 실행
        val fiveYearsLater = localMillis(2031, 5, 1, 9, 0)
        dao.reconcileSchedules(fiveYearsLater)

        val allRecords = dao.getGroupRecords(groupId)
        val newlyAdded = allRecords.filter { it.scheduledDate >= "2027-01-01" }

        // 2027~2030년 과거 4년 치가 폭증하지 않고, 2031-05-01이 속한 365일 단일 구간만 생성되어야 한다.
        assertEquals(365, newlyAdded.size)
        assertTrue(newlyAdded.all { it.scheduledDate >= "2030-12-31" && it.scheduledDate < "2032-01-01" })
    }

    @Test
    fun setTakenAndArchive_preservesCompletedRecordAndCancelsUpcoming() = runBlocking {
        val createdAt = localMillis(2026, 11, 26, 7, 0)
        val groupId = dao.registerMedication(
            registration = MedicationRegistration(
                name = "비타민",
                supplyDays = 3,
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("08:00"),
                items = listOf(MedicationRegistrationItem("비타민D", 1.0, "캡슐")),
            ),
            createdAt = createdAt,
        )
        val records = dao.getGroupRecords(groupId)
        assertEquals(3, records.size)

        // 첫 회차 복용 완료 처리
        val takenAt = localMillis(2026, 11, 26, 8, 5)
        dao.setTakenAndReconcile(records[0].id, true, takenAt)
        val afterTaken = dao.getIntake(records[0].id)!!
        assertEquals(takenAt, afterTaken.record.takenAt)

        // 08:10에 삭제(보관) 처리 -> 완료된 첫 회차는 보존, 이후 2개 예정 회차는 취소되어야 한다.
        val deletedAt = localMillis(2026, 11, 26, 8, 10)
        dao.archiveMedicationFromRecord(records[0].id, deletedAt)

        val updated = dao.getGroupRecords(groupId)
        assertNull(updated[0].cancelledAt)
        assertEquals(takenAt, updated[0].takenAt)
        assertNotNull(updated[1].cancelledAt)
        assertNotNull(updated[2].cancelledAt)
    }

    @Test
    fun updateMedicationFromRecord_preservesCompletedAndAppliesAdditionalDays() = runBlocking {
        val createdAt = localMillis(2026, 11, 26, 7, 0)
        val groupId = dao.registerMedication(
            registration = MedicationRegistration(
                name = "초기약",
                supplyDays = 2,
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("08:00"),
                items = listOf(MedicationRegistrationItem("성분A", 1.0, "정")),
            ),
            createdAt = createdAt,
        )
        val initialRecords = dao.getGroupRecords(groupId)
        assertEquals(2, initialRecords.size)

        // 첫 회차 복용 완료 후 10:00에 이름 변경 + 2일 추가 수정
        val takenAt = localMillis(2026, 11, 26, 8, 10)
        dao.setTakenAndReconcile(initialRecords[0].id, true, takenAt)

        val editedAt = localMillis(2026, 11, 26, 10, 0)
        dao.updateMedicationFromRecord(
            recordId = initialRecords[0].id,
            registration = MedicationRegistration(
                name = "수정된약",
                supplyDays = 2, // 추가 2일
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("09:00"),
                items = listOf(MedicationRegistrationItem("성분B", 2.0, "캡슐")),
            ),
            now = editedAt,
        )

        val activeRecords = dao.getGroupRecords(groupId).filter { it.cancelledAt == null }
        // 완료된 1건(초기약 스냅샷 유지) + 남은 1건 + 추가 2건 = 총 4건
        assertEquals(4, activeRecords.size)
        assertEquals("초기약", activeRecords[0].groupNameSnapshot)
        assertEquals(takenAt, activeRecords[0].takenAt)
        assertTrue(activeRecords.drop(1).all { it.groupNameSnapshot == "수정된약" && it.scheduledTime == "09:00" })
    }

    @Test(expected = MedicationEditException::class)
    fun updateMedicationFromRecord_rejectsAdditionalDaysForOngoingGroup() = runBlocking {
        val createdAt = localMillis(2026, 11, 26, 7, 0)
        val groupId = dao.registerMedication(
            registration = MedicationRegistration(
                name = "반복혈압약",
                supplyDays = MedicationRegistration.ONGOING_SUPPLY_DAYS,
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("08:00"),
                items = listOf(MedicationRegistrationItem("코자정", 1.0, "정")),
            ),
            createdAt = createdAt,
        )
        val firstRecord = dao.getGroupRecords(groupId).first()

        // 반복 복용 약에 추가 일수(5일)를 지정하면 예외가 발생해야 한다.
        dao.updateMedicationFromRecord(
            recordId = firstRecord.id,
            registration = MedicationRegistration(
                name = "반복혈압약",
                supplyDays = 5,
                weekdays = setOf(1, 2, 3, 4, 5, 6, 7),
                times = listOf("08:00"),
                items = listOf(MedicationRegistrationItem("코자정", 1.0, "정")),
            ),
            now = localMillis(2026, 11, 26, 10, 0),
        )
    }

    private fun localMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
