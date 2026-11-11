package com.example.personal_medication_record.data.remote.drugpermit

import com.example.personal_medication_record.data.remote.ApiCallExecutor
import com.example.personal_medication_record.domain.drug.DrugPermitApiKeyProvider
import com.example.personal_medication_record.domain.drug.DrugPermitDetail
import com.example.personal_medication_record.domain.drug.DrugPermitPage
import com.example.personal_medication_record.domain.drug.DrugPermitRepository
import com.example.personal_medication_record.domain.network.ApiFailureReason
import com.example.personal_medication_record.domain.network.ApiResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class DefaultDrugPermitRepository @Inject constructor(
    // 의약품 상세 조회 URL과 쿼리를 정의한 Retrofit 구현.
    private val service: DrugPermitService,
    // 허가정보 API의 인증키를 읽는 로컬 제공자.
    private val keys: DrugPermitApiKeyProvider,
    // Retrofit 호출과 HTTP·연결 오류의 공통 변환을 담당한다.
    private val executor: ApiCallExecutor,
) : DrugPermitRepository {
    // 자동완성이나 낱알 검색에서 선택한 제품을 이름 검색 결과에서 품목코드로 확인해 상세를 반환한다.
    override suspend fun findSelected(itemName: String, itemSeq: String): ApiResult<DrugPermitPage> {
        // 이름 검색 결과의 다음 페이지를 읽을 때마다 증가하는 번호
        var page = 1
        // 흔한 이름이나 API·로컬 사전 불일치로 품목을 못 찾을 때 요청이 끝없이 이어지지 않도록 상한을 둔다.
        while (page <= MAX_SELECTED_SCAN_PAGES) {
            when (val result = searchByName(itemName, page, numOfRows = SELECTED_SCAN_ROWS)) {
                is ApiResult.Success -> {
                    // 이름이 비슷해도 사용자가 고른 품목코드와 같은 결과만 연다.
                    val match = result.data.items.firstOrNull { it.itemSeq == itemSeq }
                    if (match != null) {
                        return ApiResult.Success(result.data.copy(
                            pageNo = 1, numOfRows = 1, totalCount = 1L, items = listOf(match),
                        ))
                    }
                    if (result.data.pageNo != page || result.data.hasNextPage != true || result.data.items.isEmpty()) {
                        return ApiResult.NoContent
                    }
                    page++
                }
                else -> return result
            }
        }
        // 탐색 상한까지 일치하는 품목코드를 찾지 못했다.
        return ApiResult.NoContent
    }

    // 이름으로 허가정보 API를 검색한다. 키와 요청 값을 확인한 뒤 페이징 응답을 도메인 모델로 변환한다.
    override suspend fun searchByName(
        itemName: String,
        pageNo: Int,
        numOfRows: Int,
    ): ApiResult<DrugPermitPage> = withContext(Dispatchers.IO) {
        // 제품명 API 호출과 결과 화면에 전달할 공백 제거된 검색어.
        val query = itemName.trim()
        if (query.isEmpty() || pageNo < 1 || numOfRows < 1) {
            return@withContext ApiResult.Failure(ApiFailureReason.INVALID_REQUEST)
        }

        // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
        val key = try {
            keys.getKey()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withContext ApiResult.Failure(ApiFailureReason.UNEXPECTED)
        } ?: return@withContext ApiResult.Failure(ApiFailureReason.MISSING_API_KEY)

        when (/* API 호출을 실행한 뒤 분류한 성공 또는 실패 결과 */ val result = executor.execute { service.searchByName(key, query, pageNo, numOfRows) }) {
            is ApiResult.Failure -> result
            ApiResult.NoContent -> ApiResult.Failure(ApiFailureReason.EMPTY_RESPONSE)
            is ApiResult.Success -> result.data.toResult(query, pageNo, numOfRows)
        }
    }
}

// 선택 품목을 찾기 위해 이름 검색 결과를 넘겨 볼 최대 페이지 수
private const val MAX_SELECTED_SCAN_PAGES = 5
// 선택 품목 탐색에서 한 페이지에 요청할 항목 수. 최대 100건까지 확인한다.
private const val SELECTED_SCAN_ROWS = 20

// 상세 API의 상태 코드와 본문을 검증하고 검색 결과 페이지를 만든다.
private fun DrugPermitResponseDto.toResult(
    query: String,
    requestedPage: Int,
    requestedRows: Int,
): ApiResult<DrugPermitPage> {
    // 서버 응답의 헤더와 본문을 포함하는 API 응답 묶음
    val envelope = response ?: DrugPermitEnvelopeDto(header, body)
    // API가 반환한 서비스 상태 코드. HTTP가 성공해도 이 값으로 업무 성공 여부를 확인한다.
    val code = envelope.header?.resultCode.present()
        ?: return ApiResult.Failure(ApiFailureReason.INVALID_RESPONSE)
    if (code.padStart(2, '0') != "00") {
        return ApiResult.Failure(ApiFailureReason.API_SERVICE, serviceCode = code)
    }

    // 처리 결과 본문
    val resultBody = envelope.body ?: return ApiResult.Failure(ApiFailureReason.INVALID_RESPONSE)
    // 허가정보 응답에서 품목코드와 이름을 검증할 제품 목록.
    val items = resultBody.items.orEmpty()
    if (resultBody.pageNo?.let { it < 1 } == true ||
        resultBody.numOfRows?.let { it < 1 } == true ||
        resultBody.totalCount?.let { it < 0 } == true ||
        (resultBody.items == null && resultBody.totalCount?.let { it > 0 } == true) ||
        items.any { it.itemSeq.present() == null || it.itemName.present() == null }
    ) return ApiResult.Failure(ApiFailureReason.INVALID_RESPONSE)

    return ApiResult.Success(
        DrugPermitPage(
            query = query,
            pageNo = resultBody.pageNo ?: requestedPage,
            numOfRows = resultBody.numOfRows ?: requestedRows,
            totalCount = resultBody.totalCount,
            items = items.map { it.toDomain() },
        ),
    )
}

// 식약처 상세 응답의 제품·성분·허가사항 필드를 상세 화면용 모델에 옮긴다.
private fun DrugPermitItemDto.toDomain() = DrugPermitDetail(
    itemSeq = requireNotNull(itemSeq.present()),
    itemName = requireNotNull(itemName.present()),
    englishName = englishName.present(),
    manufacturer = manufacturer.present(),
    professionalClassification = professionalClassification.present(),
    appearance = appearance.present(),
    ingredients = ingredients.present(),
    mainIngredients = mainIngredients.present(),
    storageMethod = storageMethod.present(),
    shelfLife = shelfLife.present(),
    packaging = packaging.present(),
    permitDate = permitDate.present(),
    atcCode = atcCode.present(),
    insuranceCode = insuranceCode.present(),
    efficacyDocument = efficacyDocument.present(),
    dosageDocument = dosageDocument.present(),
    precautionsDocument = precautionsDocument.present(),
)

// 응답에서 공백 또는 null을 뜻하는 문자열을 비어 있는 값으로 정리한다.
private fun String?.present(): String? =
    this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
