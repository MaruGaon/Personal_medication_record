package com.example.personal_medication_record.domain.catalog

/** 수동 입력 자동완성. OCR의 제형 검사나 오타 보정과 분리한다. */
fun interface MedicationNameSearch {
    // 약 등록과 이름 검색의 자동완성 ViewModel이 구현체를 통해 제품 후보를 가져오는 계약이다.
    suspend fun suggestions(query: String, limit: Int): List<CatalogMedication>

    // 입력한 약 이름이 약품 사전에 정확히 존재하는지 조회한다.
    suspend fun exactMatches(query: String): List<CatalogMedication> = emptyList()
}
