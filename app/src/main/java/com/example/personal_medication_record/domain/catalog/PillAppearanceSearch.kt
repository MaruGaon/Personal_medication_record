package com.example.personal_medication_record.domain.catalog

data class PillAppearanceFilters(
    // 약 앞면에 인쇄되거나 새겨진 식별 문자
    val frontImprint: String = "",
    // 약 뒷면에 인쇄되거나 새겨진 식별 문자
    val backImprint: String = "",
    // 앞면 식별문자를 완전히 일치시켜 검색할지 여부
    val frontExact: Boolean = false,
    // 뒷면 식별문자를 완전히 일치시켜 검색할지 여부
    val backExact: Boolean = false,
    // 사용자 입력 또는 사전에 등록된 제품명
    val productName: String = "",
    // 회사명 검색어 또는 낱알 제품 결과의 회사명.
    val manufacturer: String = "",
    // 낱알 필터에서 선택한 색상 집합 또는 결과의 앞·뒷면 색상 목록.
    val colors: Set<String> = emptySet(),
    // 특징 검색에서 동시에 조회할 낱알 모양 집합.
    val shapes: Set<String> = emptySet(),
    // 정제·캡슐 등 약의 제형
    val dosageForm: String = "",
    // 분할선 검색에서 선택한 저장 조건
    val scoreLine: String = "",
) {
    // 적용할 검색 조건이 하나라도 있는지 여부
    val hasCriteria: Boolean
        get() = frontImprint.isNotBlank() || backImprint.isNotBlank() || productName.isNotBlank() ||
            manufacturer.isNotBlank() || colors.isNotEmpty() || shapes.isNotEmpty() ||
            dosageForm.isNotEmpty() || scoreLine.isNotEmpty()
}

data class PillAppearanceMatch(
    // 식약처 품목기준코드. 낱알 정보와 약품 사전을 연결하는 키
    val itemSeq: String,
    // 현재 항목을 표시하거나 조회할 때 사용하는 이름
    val name: String,
    // 회사명 검색어 또는 낱알 제품 결과의 회사명.
    val manufacturer: String?,
    // 약 앞면에 인쇄되거나 새겨진 식별 문자
    val frontImprint: String?,
    // 약 뒷면에 인쇄되거나 새겨진 식별 문자
    val backImprint: String?,
    // 정제·캡슐 등 약의 제형
    val dosageForm: String?,
    // 이미지 주소
    val imageUrl: String?,
    // 앞면 식별 마크의 이미지 주소
    val frontMarkUrl: String?,
    // 뒷면 식별 마크의 이미지 주소
    val backMarkUrl: String?,
    // 낱알의 긴 축 크기(mm)
    val longAxis: String?,
    // 낱알의 짧은 축 크기(mm)
    val shortAxis: String?,
    // 낱알의 두께(mm)
    val thickness: String?,
    // 낱알 필터에서 선택한 색상 집합 또는 결과의 앞·뒷면 색상 목록.
    val colors: List<String>,
    // 품목코드로 약품 사전에서 찾은 주성분 표시 문자열.
    val ingredient: String? = null,
)

data class PillAppearancePage(/* 낱알 특징 검색에서 사용하는 일치 항목 목록 */ val matches: List<PillAppearanceMatch>, /* 다음 여부 */ val hasNext: Boolean)
