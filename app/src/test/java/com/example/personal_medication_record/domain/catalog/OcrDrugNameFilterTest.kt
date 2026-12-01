package com.example.personal_medication_record.domain.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OCR 처방전 줄 필터링(제형 판정·뒤쪽 복용 안내 제거) 단위 테스트. */
class OcrDrugNameFilterTest {

    @Test
    fun hasDosageForm_acceptsValidProductNamesAndRejectsInstructionLines() {
        assertTrue(OcrDrugNameFilter.hasDosageForm("타이레놀정500밀리그램"))
        assertTrue(OcrDrugNameFilter.hasDosageForm("오메가3연질캡슐 1000mg"))
        assertTrue(OcrDrugNameFilter.hasDosageForm("코자정 50mg 1일 1회"))

        // 숫자·공백 뒤 단독 단음절 제형('1정', '2주')이나 일반 복용 안내는 제외해야 한다.
        assertFalse(OcrDrugNameFilter.hasDosageForm("1회 1정 식후 30분"))
        assertFalse(OcrDrugNameFilter.hasDosageForm("2주간 복용"))
        assertFalse(OcrDrugNameFilter.hasDosageForm("조제일자 2026-11-26"))
    }

    @Test
    fun stripTrailingDosage_keepsUpToDosageForm() {
        assertEquals("코자정", OcrDrugNameFilter.stripTrailingDosage("코자정 50mg 1일 1회 30일분"))
        assertEquals("오메가3연질캡슐", OcrDrugNameFilter.stripTrailingDosage("오메가3연질캡슐 1000mg 식후"))
    }

    @Test
    fun eligibleLines_filtersOnlyDrugNameLines() {
        val prescription = """
            처방전
            타이레놀정500mg 1정 3회 3일
            식후 30분에 복용하세요
            게보린정 1정
            총 3일분
        """.trimIndent()

        val selected = OcrDrugNameFilter.eligibleLines(prescription)
        assertEquals(
            listOf("타이레놀정500mg 1정 3회 3일", "게보린정 1정"),
            selected,
        )
    }
}
