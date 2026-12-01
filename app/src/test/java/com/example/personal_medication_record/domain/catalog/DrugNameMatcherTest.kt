package com.example.personal_medication_record.domain.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 약품 사전 매처(자동완성·OCR 정확 일치·스냅샷 복원) 단위 테스트. */
class DrugNameMatcherTest {

    private val sampleMedicines = listOf(
        CatalogMedication("1001", "타이레놀정500밀리그램", "한국얀센"),
        CatalogMedication("1002", "타이레놀8시간이알서방정", "한국얀센"),
        CatalogMedication("1003", "어린이타이레놀현탁액", "한국얀센"),
        CatalogMedication("2001", "코자정50밀리그램", "한국오가논"),
        CatalogMedication("3001", "동명약정", "제약사A"),
        CatalogMedication("3002", "동명약정", "제약사B"),
    )

    @Test
    fun suggestions_prioritizesExactThenPrefixThenContainsWithLimit() {
        val matcher = DrugNameMatcher(sampleMedicines)

        val result = matcher.suggestions("타이레놀", limit = 3)
        assertEquals(3, result.size)
        // 접두사 일치 2건이 포함 일치('어린이타이레놀현탁액')보다 먼저 나와야 한다.
        assertEquals("1001", result[0].itemSeq)
        assertEquals("1002", result[1].itemSeq)
        assertEquals("1003", result[2].itemSeq)

        val limited = matcher.suggestions("타이레놀", limit = 1)
        assertEquals(1, limited.size)
    }

    @Test
    fun find_distinguishesUniqueMatchAndAmbiguousMatch() {
        val matcher = DrugNameMatcher(sampleMedicines)

        val unique = matcher.find("코자정50밀리그램 1일 1회")
        assertEquals(listOf("2001"), unique.medicines.map { it.itemSeq })
        assertTrue(unique.ambiguousNames.isEmpty())

        val ambiguous = matcher.find("동명약정 1정")
        assertTrue(ambiguous.medicines.isEmpty())
        assertTrue(ambiguous.ambiguousNames.isNotEmpty())
    }

    @Test
    fun snapshotAndRestore_preservesSearchBehavior() {
        val original = DrugNameMatcher(sampleMedicines)
        val restored = DrugNameMatcher.restore(original.snapshot())

        assertEquals(
            original.suggestions("코자", limit = 3),
            restored.suggestions("코자", limit = 3),
        )
        assertEquals(
            original.find("타이레놀정500밀리그램 1정").medicines,
            restored.find("타이레놀정500밀리그램 1정").medicines,
        )
    }
}
