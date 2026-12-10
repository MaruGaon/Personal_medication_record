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
    // 최근 조회한 품목 상세정보를 품목기준코드별로 보관하는 LRU 메모리 캐시
    private val selectedCache = object : LinkedHashMap<String, DrugPermitDetail>(MAX_SELECTED_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(
            // 캐시 용량 초과 시 제거 여부를 판단할 가장 오래된 항목
            eldest: MutableMap.MutableEntry<String, DrugPermitDetail>?,
        ): Boolean =
            size > MAX_SELECTED_CACHE_SIZE
    }

    // 자동완성·낱알 검색·복약 상세에서 선택한 제품을 품목코드 단건 조회(우선)와 캐시로 빠르게 연다.
    override suspend fun findSelected(
        // 폴백 이름 검색과 결과 페이지 표시용으로 전달하는 제품명
        itemName: String,
        // 단건 조회 및 캐시 키로 사용할 의약품 품목기준코드
        itemSeq: String,
    ): ApiResult<DrugPermitPage> {
        val seq = itemSeq.trim()
        val query = itemName.trim()
        if (seq.isEmpty()) return ApiResult.Failure(ApiFailureReason.INVALID_REQUEST)

        cachedDetail(seq)?.let { cached ->
            return ApiResult.Success(singleItemPage(query.ifEmpty { cached.itemName }, cached))
        }

        val directResult = withContext(Dispatchers.IO) {
            val key = when (val lookup = resolveApiKey()) {
                is ApiKeyLookup.Ready -> lookup.key
                is ApiKeyLookup.Failed -> return@withContext lookup.error
            }
            when (val result = executor.execute { service.findByItemSeq(key, seq, pageNo = 1, numOfRows = 1) }) {
                is ApiResult.Failure -> result
                ApiResult.NoContent -> ApiResult.NoContent
                is ApiResult.Success -> result.data.toResult(query.ifEmpty { seq }, requestedPage = 1, requestedRows = 1)
            }
        }
        when (directResult) {
            is ApiResult.Success -> {
                directResult.data.items.forEach(::cacheDetail)
                val match = directResult.data.items.firstOrNull { it.itemSeq == seq }
                if (match != null) {
                    return ApiResult.Success(singleItemPage(query.ifEmpty { match.itemName }, match))
                }
            }
            is ApiResult.Failure -> return directResult
            ApiResult.NoContent -> Unit
        }

        if (query.isEmpty()) return ApiResult.NoContent

        // item_seq 직접 조회에서 결과가 비어 있을 때만 기존 이름 기반 페이지 탐색으로 폴백한다.
        var page = 1
        while (page <= MAX_SELECTED_SCAN_PAGES) {
            when (val result = searchByName(query, page, numOfRows = SELECTED_SCAN_ROWS)) {
                is ApiResult.Success -> {
                    val match = result.data.items.firstOrNull { it.itemSeq == seq }
                    if (match != null) {
                        cacheDetail(match)
                        return ApiResult.Success(singleItemPage(query, match))
                    }
                    if (result.data.pageNo != page || result.data.hasNextPage != true || result.data.items.isEmpty()) {
                        return ApiResult.NoContent
                    }
                    page++
                }
                else -> return result
            }
        }
        return ApiResult.NoContent
    }

    // 이름으로 허가정보 API를 검색한다. 키와 요청 값을 확인한 뒤 페이징 응답을 도메인 모델로 변환한다.
    override suspend fun searchByName(
        // 검색할 의약품 제품명
        itemName: String,
        // 요청할 페이지 번호(1부터 시작)
        pageNo: Int,
        // 한 페이지에 요청할 결과 항목 수
        numOfRows: Int,
    ): ApiResult<DrugPermitPage> = withContext(Dispatchers.IO) {
        // 제품명 API 호출과 결과 화면에 전달할 공백 제거된 검색어.
        val query = itemName.trim()
        if (query.isEmpty() || pageNo < 1 || numOfRows < 1) {
            return@withContext ApiResult.Failure(ApiFailureReason.INVALID_REQUEST)
        }

        // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
        val key = when (val lookup = resolveApiKey()) {
            is ApiKeyLookup.Ready -> lookup.key
            is ApiKeyLookup.Failed -> return@withContext lookup.error
        }

        when (/* API 호출을 실행한 뒤 분류한 성공 또는 실패 결과 */ val result = executor.execute { service.searchByName(key, query, pageNo, numOfRows) }) {
            is ApiResult.Failure -> result
            ApiResult.NoContent -> ApiResult.Failure(ApiFailureReason.EMPTY_RESPONSE)
            is ApiResult.Success -> result.data.toResult(query, pageNo, numOfRows).also { parsed ->
                if (parsed is ApiResult.Success) {
                    parsed.data.items.forEach(::cacheDetail)
                }
            }
        }
    }

    private suspend fun resolveApiKey(): ApiKeyLookup = try {
        val key = keys.getKey()?.trim()?.takeIf { it.isNotEmpty() }
        if (key != null) {
            ApiKeyLookup.Ready(key)
        } else {
            ApiKeyLookup.Failed(ApiResult.Failure(ApiFailureReason.MISSING_API_KEY))
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ApiKeyLookup.Failed(ApiResult.Failure(ApiFailureReason.UNEXPECTED))
    }

    private fun cachedDetail(
        // 메모리 캐시에서 조회할 의약품 품목기준코드
        itemSeq: String,
    ): DrugPermitDetail? = synchronized(selectedCache) {
        selectedCache[itemSeq]
    }

    private fun cacheDetail(
        // 품목기준코드별로 메모리 캐시에 저장할 허가 상세정보
        detail: DrugPermitDetail,
    ) = synchronized(selectedCache) {
        selectedCache[detail.itemSeq] = detail
    }

    private fun singleItemPage(
        // 결과 페이지에 기록할 검색어 또는 제품명
        query: String,
        // 단건 페이지로 감쌀 의약품 허가 상세정보
        item: DrugPermitDetail,
    ) = DrugPermitPage(
        query = query,
        pageNo = 1,
        numOfRows = 1,
        totalCount = 1L,
        items = listOf(item),
    )

    private sealed interface ApiKeyLookup {
        data class Ready(val key: String) : ApiKeyLookup
        data class Failed(val error: ApiResult.Failure) : ApiKeyLookup
    }
}

// 품목코드별 상세정보 메모리 캐시 최대 보관 건수
private const val MAX_SELECTED_CACHE_SIZE = 30
// 선택 품목을 찾기 위해 이름 검색 결과를 넘겨 볼 최대 페이지 수
private const val MAX_SELECTED_SCAN_PAGES = 5
// 선택 품목 탐색에서 한 페이지에 요청할 항목 수. 최대 100건까지 확인한다.
private const val SELECTED_SCAN_ROWS = 20

// 상세 API의 상태 코드와 본문을 검증하고 검색 결과 페이지를 만든다.
private fun DrugPermitResponseDto.toResult(
    // 결과 페이지에 포함할 검색어
    query: String,
    // 응답에 페이지 번호가 없을 때 대체할 요청 페이지 번호
    requestedPage: Int,
    // 응답에 항목 수가 없을 때 대체할 요청 페이지당 항목 수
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
