package com.example.personal_medication_record.domain.camera

import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.MedicationCandidateGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 카메라 OCR 다중 프레임 투표 누적 및 처방전 변경 시 리셋 동작 단위 테스트. */
class MedicationScanAccumulatorTest {

    private fun observation(
        id: String,
        itemSeq: String,
        name: String,
        centerY: Float = 0.5f,
    ) = MedicationObservation(
        group = MedicationCandidateGroup(
            id = id,
            recognizedText = name,
            candidates = listOf(CatalogMedication(itemSeq, name)),
            exact = true,
        ),
        bounds = OcrBounds(left = 0.1f, top = centerY - 0.02f, right = 0.8f, bottom = centerY + 0.02f),
    )

    @Test
    fun addFrame_ignoresEmptyObservationsAndCompletesAtRequiredFrames() {
        val accumulator = MedicationScanAccumulator(requiredFrames = 3)

        val empty = accumulator.addFrame(emptyList())
        assertEquals(0, empty.frames)
        assertFalse(empty.complete)

        val frame1 = accumulator.addFrame(listOf(observation("g1", "1001", "코자정")))
        assertEquals(1, frame1.frames)
        assertFalse(frame1.complete)

        accumulator.addFrame(listOf(observation("g1", "1001", "코자정")))
        val frame3 = accumulator.addFrame(listOf(observation("g1", "1001", "코자정")))

        assertEquals(3, frame3.frames)
        assertTrue(frame3.complete)
        assertEquals(1, frame3.groups.size)
        assertEquals("1001", frame3.groups.single().candidates.single().itemSeq)
    }

    @Test
    fun addFrame_resetsWhenPrescriptionChangesCompletely() {
        val accumulator = MedicationScanAccumulator(requiredFrames = 3)
        accumulator.addFrame(listOf(observation("g1", "1001", "코자정", 0.3f)))
        accumulator.addFrame(listOf(observation("g1", "1001", "코자정", 0.3f)))

        // 완전히 다른 약품으로 처방전이 바뀌면 이전 누적을 초기화하고 1프레임부터 다시 시작해야 한다.
        val switched = accumulator.addFrame(listOf(observation("g2", "2002", "타이레놀정", 0.6f)))
        assertEquals(1, switched.frames)
        assertFalse(switched.complete)
        assertEquals(listOf("2002"), switched.groups.map { it.candidates.single().itemSeq })
    }
}
