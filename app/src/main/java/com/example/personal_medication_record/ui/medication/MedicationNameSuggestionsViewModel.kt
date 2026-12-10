package com.example.personal_medication_record.ui.medication

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.MedicationNameSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

data class MedicationNameSuggestionsState(
    // 여러 약 이름 입력란의 자동완성 결과를 구분하는 ID
    val fieldId: Int? = null,
    // 포커스된 입력란에서 약 이름 후보를 검색한 문자열.
    val query: String = "",
    // 현재 검색어로 사전에서 찾은 약 이름 후보.
    val medicines: List<CatalogMedication> = emptyList(),
    // 로딩 여부
    val isLoading: Boolean = false,
    // 약품 사전 자동완성 조회가 실패했는지 여부
    val failed: Boolean = false,
)

/** 입력값/포커스를 제어하지 않고 현재 입력란의 검색 결과만 관리한다. */
@HiltViewModel
internal class MedicationNameSuggestionsViewModel @Inject constructor(
    // 약 이름 자동완성 후보를 제공하는 로컬 사전 조회 구현.
    private val search: MedicationNameSearch,
) : ViewModel() {
    // 내부에서 갱신하며 읽기 전용 상태로 공개하는 값
    private val mutableState = MutableStateFlow(MedicationNameSuggestionsState())
    // 외부에서 읽기만 할 수 있도록 공개한 상태
    val state = mutableState.asStateFlow()
    // 검색 코루틴 작업
    private var searchJob: Job? = null

    // 포커스된 입력란의 새 검색어를 받는다. 잠시 기다려 연속 입력을 묶고 이전 요청을 취소한 뒤 사전 후보를 게시한다.
    fun query(
        // 자동완성 결과를 연결할 포커스된 약 이름 입력란의 ID(포커스 해제 시 null)
        fieldId: Int?,
        // 로컬 약품 사전에서 검색할 현재 입력 문자열
        text: String,
        // 반환받을 최대 자동완성 후보 개수
        limit: Int,
    ) {
        // 변경 전에 읽은 현재 화면 상태
        val current = mutableState.value
        if (current.fieldId == fieldId && current.query == text) return
        searchJob?.cancel()
        if (fieldId == null || text.isBlank()) {
            mutableState.value = MedicationNameSuggestionsState(fieldId = fieldId, query = text)
            return
        }
        mutableState.value = MedicationNameSuggestionsState(fieldId, text, isLoading = true)
        searchJob = viewModelScope.launch {
            try {
                delay(180.milliseconds)
                // 현재 검색어로 사전에서 찾은 약 이름 후보.
                val medicines = search.suggestions(text, limit)
                ensureActive()
                mutableState.value = MedicationNameSuggestionsState(fieldId, text, medicines)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                Log.w("MedicationNameSearch", "Name suggestions failed", error)
                mutableState.value = MedicationNameSuggestionsState(fieldId, text, failed = true)
            }
        }
    }
}
