package com.example.personal_medication_record.data.remote.drugpermit

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface DrugPermitService {
    // Query는 원문을 받고 Retrofit이 한 번만 URL 인코딩한다.
    // Repository가 호출하는 Retrofit 정의다. HTTPS 상세 API에 제품명과 페이지, 응답 형식을 전달한다.
    @GET("getDrugPrdtPrmsnDtlInq08")
    suspend fun searchByName(
        @Query("serviceKey") serviceKey: String,
        @Query("item_name") itemName: String,
        @Query("pageNo") pageNo: Int = 1,
        @Query("numOfRows") numOfRows: Int = 3,
        @Query("type") type: String = "json",
    ): Response<DrugPermitResponseDto>

    // 품목기준코드(item_seq)를 알고 있을 때 단건으로 허가 상세정보를 직접 조회한다.
    @GET("getDrugPrdtPrmsnDtlInq08")
    suspend fun findByItemSeq(
        @Query("serviceKey") serviceKey: String,
        @Query("item_seq") itemSeq: String,
        @Query("pageNo") pageNo: Int = 1,
        @Query("numOfRows") numOfRows: Int = 1,
        @Query("type") type: String = "json",
    ): Response<DrugPermitResponseDto>
}
