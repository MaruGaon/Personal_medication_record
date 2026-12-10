package com.example.personal_medication_record.ui.medication

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.MedicationRepository
import com.example.personal_medication_record.ui.home.MedicationForm
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MedicationSaveUiState(
    // 세션 식별자
    val sessionId: String? = null,
    // 저장 중 여부
    val isSaving: Boolean = false,
    // 저장된 약 묶음 식별자
    val savedGroupId: Long? = null,
    // 저장된 입력 양식
    val savedForm: MedicationForm? = null,
    // 오류 안내 메시지
    val errorMessage: String? = null,
)

/** 폼의 포커스/입력 상태와 분리해서 DB 저장과 저장 결과만 관리한다. */
@HiltViewModel
internal class AddMedicationViewModel @Inject constructor(
    // 약 추가 양식을 Room 등록 트랜잭션에 전달하는 저장소.
    private val repository: MedicationRepository,
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    // 내부에서 갱신하며 읽기 전용 상태로 공개하는 값
    private val mutableState = MutableStateFlow(MedicationSaveUiState())
    // 외부에서 읽기만 할 수 있도록 공개한 상태
    val state = mutableState.asStateFlow()

    // 약 추가 버튼이 보낸 양식을 검증하고 Room에 저장한다. 성공한 묶음 ID나 실패 메시지를 해당 입력 세션에 반환한다.
    fun save(
        // 중복 저장과 화면 세션별 상태 구분에 사용하는 고유 세션 ID
        sessionId: String,
        // 검증이 완료되어 Room에 등록할 복약 입력 양식
        form: MedicationForm,
    ) {
        // 변경 전에 읽은 현재 화면 상태
        val current = mutableState.value
        if (current.isSaving || (current.sessionId == sessionId && current.savedGroupId != null)) return
        // launch 전에 상태를 바꿔 같은 프레임에 들어오는 중복 탭도 차단한다.
        mutableState.value = MedicationSaveUiState(sessionId = sessionId, isSaving = true)
        viewModelScope.launch {
            try {
                // 약 묶음과 하위 일정·복용 회차를 연결하는 ID
                val groupId = repository.register(form.toRegistration())
                mutableState.value = MedicationSaveUiState(
                    sessionId = sessionId, savedGroupId = groupId, savedForm = form,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("AddMedication", "Could not save medication", error)
                mutableState.value = MedicationSaveUiState(
                    sessionId = sessionId,
                    errorMessage = if (error is IllegalArgumentException) {
                        context.getString(R.string.add_check_input)
                    } else {
                        context.getString(R.string.add_save_error)
                    },
                )
            }
        }
    }

    /** 성공 콜백은 한 번만 전달하되 완료 ID는 남겨 같은 폼의 재저장을 막는다. */
    // Compose가 저장 성공을 화면 이동에 사용한 뒤 같은 완료 이벤트가 다시 전달되지 않게 처리한다.
    fun consumeSuccess(
        // 저장 완료 이벤트를 소비할 대상 입력 세션 ID
        sessionId: String,
        // 저장에 성공해 반환받은 약 묶음 ID
        groupId: Long,
    ) {
        // 변경 전에 읽은 현재 화면 상태
        val current = mutableState.value
        if (current.sessionId == sessionId && current.savedGroupId == groupId) {
            mutableState.value = current.copy(savedForm = null)
        }
    }
}
