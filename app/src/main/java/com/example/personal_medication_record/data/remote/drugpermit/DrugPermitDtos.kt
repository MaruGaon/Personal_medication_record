package com.example.personal_medication_record.data.remote.drugpermit

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import java.lang.reflect.Type

data class DrugPermitResponseDto(
    // 식약처 서비스의 처리 결과 코드와 메시지를 담는 헤더.
    @SerializedName("header") val header: DrugPermitHeaderDto? = null,
    // 페이지와 상세 제품 목록을 담는 허가정보 응답 본문.
    @SerializedName("body") val body: DrugPermitBodyDto? = null,
    // 식약처의 헤더와 본문을 한 단계 감싸는 응답 형식.
    @SerializedName("response") val response: DrugPermitEnvelopeDto? = null,
)

data class DrugPermitEnvelopeDto(
    // 식약처 서비스의 처리 결과 코드와 메시지를 담는 헤더.
    @SerializedName("header") val header: DrugPermitHeaderDto? = null,
    // 페이지와 상세 제품 목록을 담는 허가정보 응답 본문.
    @SerializedName("body") val body: DrugPermitBodyDto? = null,
)

data class DrugPermitHeaderDto(
    // 처리 결과 코드
    @SerializedName("resultCode") val resultCode: String? = null,
    // API가 결과 코드와 함께 반환한 안내 문자열
    @SerializedName("resultMsg") val resultMsg: String? = null,
)

data class DrugPermitBodyDto(
    // API에서 요청하거나 반환한 페이지 번호
    @SerializedName("pageNo") val pageNo: Int? = null,
    // API 요청 또는 응답에서 한 페이지의 항목 수
    @SerializedName("numOfRows") val numOfRows: Int? = null,
    // 조회 조건에 해당하는 전체 항목 수
    @SerializedName("totalCount") val totalCount: Long? = null,
    @SerializedName("items") @field:JsonAdapter(DrugPermitItemsAdapter::class)
    // 응답 본문에서 상세 화면용 도메인 모델로 변환할 제품 항목.
    val items: List<DrugPermitItemDto>? = null,
)

/** 품목별 미제공 값은 null로 받고, 문서 필드는 원문 그대로 유지한다. */
data class DrugPermitItemDto(
    // 식약처 품목기준코드. 낱알 정보와 약품 사전을 연결하는 키
    @SerializedName("ITEM_SEQ") val itemSeq: String? = null,
    // 식약처에 등록된 의약품 제품명
    @SerializedName("ITEM_NAME") val itemName: String? = null,
    // 등록된 제품의 영문명
    @SerializedName("ITEM_ENG_NAME") val englishName: String? = null,
    // 허가 상세 화면에서 표시할 제품의 업체명.
    @SerializedName("ENTP_NAME") val manufacturer: String? = null,
    // 전문의약품·일반의약품 분류
    @SerializedName("ETC_OTC_CODE") val professionalClassification: String? = null,
    // 제품 허가정보에 등록된 약의 성상
    @SerializedName("CHART") val appearance: String? = null,
    // 상세 API가 반환한 원료·성분 데이터.
    @SerializedName("MATERIAL_NAME") val ingredients: String? = null,
    // 제품의 주성분 정보
    @SerializedName("MAIN_ITEM_INGR") val mainIngredients: String? = null,
    // 약품의 저장 및 보관 방법
    @SerializedName("STORAGE_METHOD") val storageMethod: String? = null,
    // 제조일 기준 보관 가능 기간
    @SerializedName("VALID_TERM") val shelfLife: String? = null,
    // 제품 허가정보에 등록된 포장 단위
    @SerializedName("PACK_UNIT") val packaging: String? = null,
    // 식약처 품목 허가일
    @SerializedName("ITEM_PERMIT_DATE") val permitDate: String? = null,
    // 의약품의 ATC 분류 코드
    @SerializedName("ATC_CODE") val atcCode: String? = null,
    // 의약품 보험 청구용 코드
    @SerializedName("EDI_CODE") val insuranceCode: String? = null,
    // 식약처 효능·효과 문서의 원문
    @SerializedName("EE_DOC_DATA") val efficacyDocument: String? = null,
    // 식약처 용법·용량 문서의 원문
    @SerializedName("UD_DOC_DATA") val dosageDocument: String? = null,
    // 식약처 사용상 주의사항 문서의 원문
    @SerializedName("NB_DOC_DATA") val precautionsDocument: String? = null,
)

/** 빈 결과, JSON 배열 및 items.item 형태를 읽고 잘못된 행은 파싱 오류로 전달한다. */
class DrugPermitItemsAdapter : JsonDeserializer<List<DrugPermitItemDto>> {
    // Gson이 허가정보 응답에서 제공하는 여러 품목 목록 형식을 공통 DTO로 읽는다.
    override fun deserialize(
        // 역직렬화할 items 필드의 원본 JSON 요소
        json: JsonElement,
        // 대상 필드 타입 정보
        typeOfT: Type,
        // 개별 품목 DTO 역직렬화에 사용할 Gson 컨텍스트
        context: JsonDeserializationContext,
    ): List<DrugPermitItemDto> {
        if (json.isJsonNull ||
            (json.isJsonPrimitive && json.asJsonPrimitive.isString && json.asString.isBlank())
        ) return emptyList()

        if (json.isJsonArray) return json.asJsonArray.map { item ->
            if (!item.isJsonObject) throw JsonParseException("Invalid drug permit item")
            context.deserialize<DrugPermitItemDto>(item, DrugPermitItemDto::class.java)
        }

        if (json.isJsonObject) {
            // 응답 항목을 JSON 객체로 읽은 값
            val value = json.asJsonObject
            if (value.size() == 0) return emptyList()
            value.get("item")?.let { return deserialize(it, typeOfT, context) }
            if (value.has("ITEM_SEQ") || value.has("ITEM_NAME")) {
                return listOf(context.deserialize<DrugPermitItemDto>(value, DrugPermitItemDto::class.java))
            }
        }
        throw JsonParseException("Invalid drug permit items format")
    }
}
