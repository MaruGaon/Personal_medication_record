package com.example.personal_medication_record.data.remote.drugpermit

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface DrugPermitService {
    // Query는 원문을 받고 Retrofit이 한 번만 URL 인코딩한다.
    // Repository가 호출하는 Retrofit 정의다. HTTPS 상세 API에 제품명과 페이지, 응답 형식을 전달한다.
    @GET("getDrugPrdtPrmsnDtlInq08")
    suspend fun searchByName(
        // 공공데이터포털 의약품 허가정보 API 인증키(원문)
        @Query("serviceKey") serviceKey: String,
        // 조회할 의약품 제품명
        @Query("item_name") itemName: String,
        // 요청할 페이지 번호(1부터 시작)
        @Query("pageNo") pageNo: Int = 1,
        // 한 페이지에 조회할 결과 항목 수
        @Query("numOfRows") numOfRows: Int = 3,
        // 응답 포맷 형식(기본값 json)
        @Query("type") type: String = "json",
    ): Response<DrugPermitResponseDto>

    // 품목기준코드(item_seq)를 알고 있을 때 단건으로 허가 상세정보를 직접 조회한다.
    @GET("getDrugPrdtPrmsnDtlInq08")
    suspend fun findByItemSeq(
        // 공공데이터포털 의약품 허가정보 API 인증키(원문)
        @Query("serviceKey") serviceKey: String,
        // 단건 조회할 식약처 품목기준코드
        @Query("item_seq") itemSeq: String,
        // 요청할 페이지 번호(1부터 시작)
        @Query("pageNo") pageNo: Int = 1,
        // 한 페이지에 조회할 결과 항목 수
        @Query("numOfRows") numOfRows: Int = 1,
        // 응답 포맷 형식(기본값 json)
        @Query("type") type: String = "json",
    ): Response<DrugPermitResponseDto>
}
