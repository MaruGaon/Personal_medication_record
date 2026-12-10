package com.example.personal_medication_record.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.data.catalog.PillAppearanceRepository
import com.example.personal_medication_record.data.catalog.PillIdentificationPhotoLoader
import com.example.personal_medication_record.domain.catalog.PillAppearanceFilters
import com.example.personal_medication_record.domain.catalog.PillAppearancePage
import com.example.personal_medication_record.domain.drug.DrugPermitPage
import com.example.personal_medication_record.domain.drug.DrugPermitRepository
import com.example.personal_medication_record.domain.network.ApiFailureReason
import com.example.personal_medication_record.domain.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 이름 검색(허가정보 API)과 낱알 특징 검색(로컬 DB) 상태 및 사진 로더를 통합 관리한다. */
@HiltViewModel
internal class DrugSearchViewModel @Inject constructor(
    // 제품명으로 식약처 허가정보를 조회하는 저장소
    permits: DrugPermitRepository,
    // 색상·모양 등으로 낱알 DB를 조회하는 저장소
    appearances: PillAppearanceRepository,
    // 낱알 사진과 마크의 캐시를 관리하는 로더
    private val photos: PillIdentificationPhotoLoader,
) : ViewModel() {
    // 이름 검색과 특징 검색의 캐시를 분리해 상세 화면을 열어도 목록을 보존한다.
    val permit = SearchPager<PermitSearch, ApiResult<DrugPermitPage>>(
        viewModelScope, { it !is ApiResult.Failure },
    ) { query, page ->
        try {
            if (query.itemSeq != null) permits.findSelected(query.name, query.itemSeq)
            else permits.searchByName(query.name, page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ApiResult.Failure(ApiFailureReason.UNEXPECTED)
        }
    }
    // 특징 검색 조건과 페이지별 DB 조회 결과
    val appearance = SearchPager<PillAppearanceFilters, Result<PillAppearancePage>>(
        viewModelScope, { it.isSuccess },
    ) { filters, page ->
        try {
            Result.success(appearances.search(filters, page))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    // 낱알 특징 검색의 표에서 필요한 약 사진이나 마크를 썸네일 로더에서 가져온다.
    suspend fun loadPhoto(
        // 다운로드하거나 캐시에서 불러올 낱알 사진·마크 이미지 URL
        url: String,
    ) = photos.load(url)
}

/** 허가정보 API 조회에 사용하는 약 이름과 선택 품목코드 쌍. */
internal data class PermitSearch(
    // API에 전달할 제품명
    val name: String,
    // 자동완성 또는 낱알 검색에서 확정한 품목코드
    val itemSeq: String?,
)

/** 검색 세션·조건·페이지 번호를 묶어 중복 요청 방지와 응답 매칭에 사용한다. */
internal data class SearchRequest<Q>(
    // 화면 재생성 시에도 유지되는 검색 세션 ID
    val sessionId: String,
    // 제품명 또는 낱알 특징 검색 조건
    val query: Q,
    // 조회할 페이지 번호
    val page: Int,
)

/** 현재 활성 요청과 해당 페이지의 조회 결과(로딩 중이면 null)를 보관한다. */
internal data class SearchPageState<Q, R>(
    // 결과 또는 로딩이 어느 요청에 속하는지 구분한다.
    val request: SearchRequest<Q>? = null,
    // null이면 현재 페이지를 불러오는 중이다.
    val result: R? = null,
)

/** 활성 검색 세션의 페이지만 보관하고, 실패한 페이지는 다시 요청할 수 있다. */
internal class SearchPager<Q, R : Any>(
    // 페이지 조회를 검색 ViewModel의 수명 안에서 실행할 코루틴 범위.
    private val scope: CoroutineScope,
    // 정상 결과만 다시 사용할 수 있도록 캐시 저장 여부를 결정한다.
    private val cacheable: (R) -> Boolean,
    // 검색 조건과 페이지를 실제 허가 API 또는 낱알 DB 조회로 연결한다.
    private val lookup: suspend (Q, Int) -> R,
) {
    // 같은 검색에서 다시 방문한 페이지는 저장된 결과를 사용한다.
    private val pages = mutableMapOf<Int, R>()
    // 현재 페이지의 로딩, 성공 또는 실패 결과
    private val mutableState = MutableStateFlow(SearchPageState<Q, R>())
    // Compose에 공개하는 읽기 전용 조회 상태
    val state = mutableState.asStateFlow()
    // 화면이 다른 페이지로 이동하면 이전 요청을 취소한다.
    private var loadJob: Job? = null

    // 검색 화면이 페이지를 열거나 재시도할 때 사용한다. 같은 검색의 페이지 캐시를 확인한 뒤 필요하면 이전 요청을 취소하고 새 조회를 시작한다.
    fun load(
        // 실행할 검색 세션 ID, 검색 조건, 페이지 번호를 묶은 요청 객체
        request: SearchRequest<Q>,
        // 이전과 동일한 요청이어도 캐시를 무시하고 강제 재조회할지 여부
        retry: Boolean = false,
    ) {
        // 직전 조회와 같으면 화면이 재생성되어도 요청을 중복 실행하지 않는다.
        val previous = mutableState.value.request
        if (!retry && previous == request) return
        loadJob?.cancel()
        if (previous == null || previous.sessionId != request.sessionId || previous.query != request.query) pages.clear()

        // 현재 세션에서 이미 조회한 페이지
        val cached = pages[request.page]
        mutableState.value = SearchPageState(request, cached)
        if (cached != null) return

        loadJob = scope.launch {
            // 취소된 요청이 현재 페이지를 덮어쓰지 않도록 발행 전에 확인한다.
            val result = lookup(request.query, request.page)
            ensureActive()
            if (cacheable(result)) pages[request.page] = result
            mutableState.value = SearchPageState(request, result)
        }
    }

    // 검색 결과를 닫으면 해당 세션의 진행 중 조회와 저장한 페이지를 정리한다.
    fun close(
        // 정리할 대상 검색 세션의 고유 식별자
        sessionId: String,
    ) {
        if (mutableState.value.request?.sessionId != sessionId) return
        loadJob?.cancel()
        loadJob = null
        pages.clear()
        mutableState.value = SearchPageState()
    }
}
