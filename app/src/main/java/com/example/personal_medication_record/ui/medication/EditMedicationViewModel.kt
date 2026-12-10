package com.example.personal_medication_record.ui.medication

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.MedicationEditException
import com.example.personal_medication_record.data.local.MedicationRepository
import com.example.personal_medication_record.domain.medication.MedicationEditDetails
import com.example.personal_medication_record.ui.home.MedicationForm
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class MedicationEditUiState(
    // 세션 식별자
    val sessionId: String? = null,
    // 조회된 약품 상세 정보 또는 복약 설정
    val details: MedicationEditDetails? = null,
    // 로딩 여부
    val isLoading: Boolean = true,
    // 저장 중 여부
    val isSaving: Boolean = false,
    // 저장된 여부
    val isSaved: Boolean = false,
    // 저장 성공 이벤트를 화면에 이미 알렸는지 여부
    val successDelivered: Boolean = false,
    // 수정 정보를 읽거나 저장하지 못했을 때 화면에 표시할 문구.
    val error: String? = null,
)

@HiltViewModel
internal class EditMedicationViewModel @Inject constructor(
    // 수정 화면의 현재 약 설정 조회와 DB 저장을 수행하는 저장소.
    private val repository: MedicationRepository,
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    // 내부에서 갱신하며 읽기 전용 상태로 공개하는 값
    private val mutableState = MutableStateFlow(MedicationEditUiState())
    // 외부에서 읽기만 할 수 있도록 공개한 상태
    val state = mutableState.asStateFlow()
    // 수정 대상의 설정을 Room에서 읽는 중인지 여부.
    private var loading: Job? = null

    // 약 수정 화면 진입이나 재시도에서 선택한 회차의 현재 복약 설정을 불러온다.
    fun load(
        // 화면 진입 단위별로 로딩·저장 상태를 구분하는 세션 ID
        sessionId: String,
        // 기존 설정을 조회할 복약 회차(레코드) ID
        recordId: Long,
        // 조회 실패 후 재시도 버튼으로 강제 재조회할지 여부
        retry: Boolean = false,
    ) {
        if (mutableState.value.sessionId == sessionId && !retry) return
        if (mutableState.value.isSaving) return
        loading?.cancel()
        mutableState.value = MedicationEditUiState(sessionId = sessionId)
        loading = viewModelScope.launch {
            try {
                // 조회된 약품 상세 정보 또는 복약 설정
                val details = repository.getMedicationForEdit(recordId)
                mutableState.value = MedicationEditUiState(sessionId, details, isLoading = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("EditMedication", "Could not load medication", error)
                mutableState.value = MedicationEditUiState(sessionId = sessionId, isLoading = false,
                    error = context.getString((error as? MedicationEditException)?.messageRes ?: R.string.edit_load_error))
            }
        }
    }

    // 수정 양식을 검증한 뒤 기존 이력을 보존하는 Repository 저장 흐름을 호출한다.
    fun save(
        // 중복 저장을 막고 현재 편집 세션을 식별하는 세션 ID
        sessionId: String,
        // 수정할 대상 복약 회차(레코드) ID
        recordId: Long,
        // 검증이 완료되어 DB에 반영할 수정 복약 양식
        form: MedicationForm,
    ) {
        // 변경 전에 읽은 현재 화면 상태
        val current = mutableState.value
        if (current.sessionId != sessionId || current.details == null || current.isSaving || current.isSaved) return
        mutableState.value = current.copy(isSaving = true, error = null)
        viewModelScope.launch {
            try {
                repository.updateMedication(recordId, form.toRegistration(isEditing = true))
                mutableState.value = mutableState.value.copy(isSaving = false, isSaved = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("EditMedication", "Could not update medication", error)
                mutableState.value = mutableState.value.copy(isSaving = false,
                    error = context.getString((error as? MedicationEditException)?.messageRes ?: R.string.edit_save_error))
            }
        }
    }

    // 수정 화면이 성공을 처리하고 홈으로 이동한 뒤 같은 성공 이벤트를 재사용하지 않게 한다.
    fun consumeSuccess(
        // 저장 완료 이벤트를 소비할 대상 편집 세션 ID
        sessionId: String,
    ) {
        // 변경 전에 읽은 현재 화면 상태
        val current = mutableState.value
        if (current.sessionId == sessionId) mutableState.value = current.copy(successDelivered = true)
    }
}
