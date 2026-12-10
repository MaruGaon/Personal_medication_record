package com.example.personal_medication_record.domain.drug

import com.example.personal_medication_record.domain.network.ApiResult

interface DrugPermitRepository {
    // 검색 ViewModel에서 제품명으로 허가정보 페이지를 가져오는 계약이다.
    suspend fun searchByName(
        // 식약처 허가정보 API에 조회할 제품명 검색어
        itemName: String,
        // 조회할 결과 페이지 번호(1부터 시작)
        pageNo: Int = 1,
        // 한 페이지당 요청할 최대 결과 항목 수
        numOfRows: Int = 3,
    ): ApiResult<DrugPermitPage>

    // 제품을 이미 선택한 경우 품목코드가 같은 허가 상세를 찾는 계약이다.
    suspend fun findSelected(
        // API 조회 조건으로 전달할 선택한 제품의 공식 제품명
        itemName: String,
        // 조회 결과 중 정확히 일치하는 항목을 고를 식약처 품목기준코드
        itemSeq: String,
    ): ApiResult<DrugPermitPage>
}

data class DrugPermitPage(
    // 검색 결과 제목에서 사용할 사용자 제품명 검색어.
    val query: String,
    // API에서 요청하거나 반환한 페이지 번호
    val pageNo: Int,
    // API 요청 또는 응답에서 한 페이지의 항목 수
    val numOfRows: Int,
    // 조회 조건에 해당하는 전체 항목 수
    val totalCount: Long?,
    // 현재 이름 검색 페이지에서 받아 표시할 허가정보 제품 목록.
    val items: List<DrugPermitDetail>,
) {
    // 현재 페이지 다음에 더 조회할 항목이 있는지 여부
    val hasNextPage: Boolean?
        get() = totalCount?.let { pageNo.toLong() * numOfRows < it }
}

/** 식약처 허가사항 본문을 원문 XML/HTML 형식으로 보존한다. */
data class DrugPermitDetail(
    // 식약처 품목기준코드. 낱알 정보와 약품 사전을 연결하는 키
    val itemSeq: String,
    // 식약처에 등록된 의약품 제품명
    val itemName: String,
    // 등록된 제품의 영문명
    val englishName: String?,
    // 선택한 제품의 허가 상세에 표시하는 제조사 정보.
    val manufacturer: String?,
    // 전문의약품·일반의약품 분류
    val professionalClassification: String?,
    // 제품 허가정보에 등록된 약의 성상
    val appearance: String?,
    // 허가 상세 화면의 원료·성분 표시에 쓰는 API 원문.
    val ingredients: String?,
    // 제품의 주성분 정보
    val mainIngredients: String?,
    // 약품의 저장 및 보관 방법
    val storageMethod: String?,
    // 제조일 기준 보관 가능 기간
    val shelfLife: String?,
    // 제품 허가정보에 등록된 포장 단위
    val packaging: String?,
    // 식약처 품목 허가일
    val permitDate: String?,
    // 의약품의 ATC 분류 코드
    val atcCode: String?,
    // 의약품 보험 청구용 코드
    val insuranceCode: String?,
    // 식약처 효능·효과 문서의 원문
    val efficacyDocument: String?,
    // 식약처 용법·용량 문서의 원문
    val dosageDocument: String?,
    // 식약처 사용상 주의사항 문서의 원문
    val precautionsDocument: String?,
)
