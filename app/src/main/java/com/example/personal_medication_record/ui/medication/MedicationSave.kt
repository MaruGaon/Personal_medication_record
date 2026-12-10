package com.example.personal_medication_record.ui.medication

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.ui.home.MedicationForm
import java.util.UUID

internal data class MedicationSaveController(
    // 복약에 사용하는 상태
    val state: MedicationSaveUiState = MedicationSaveUiState(),
    // 약 입력을 저장하는 동작 또는 저장 화면 상태
    val save: (MedicationForm) -> Unit = {},
)

// 약 추가 폼의 Compose 세션을 Hilt 저장 ViewModel과 연결한다. 같은 세션의 완료를 한 번만 화면에 전달한다.
@Composable
internal fun rememberMedicationSaveController(
    // Room 등록 트랜잭션이 성공했을 때 저장된 복약 폼을 상위에 한 번만 전달하는 콜백
    onSaved: (MedicationForm) -> Unit,
): MedicationSaveController {
    // 프리뷰에서는 Hilt/Room에 접근하지 않는다.
    if (LocalInspectionMode.current) return MedicationSaveController()
    // 세션 식별자
    val sessionId = rememberSaveable { UUID.randomUUID().toString() }
    // 약 등록 요청과 저장 상태를 관리한다.
    val model: AddMedicationViewModel = hiltViewModel()
    // 저장된 상태
    val storedState by model.state.collectAsStateWithLifecycle()
    // 복약에 사용하는 상태
    val state = storedState.takeIf { it.sessionId == sessionId } ?: MedicationSaveUiState()
    // 저장된 최신 이벤트를 상위 호출부에 전달하는 콜백
    val onSavedLatest by rememberUpdatedState(onSaved)
    LaunchedEffect(sessionId, state.savedGroupId, state.savedForm) {
        // 약 묶음과 하위 일정·복용 회차를 연결하는 ID
        val groupId = state.savedGroupId
        // 저장에 성공해 약 추가 완료 이벤트로 돌려줄 제출 양식.
        val form = state.savedForm
        if (groupId != null && form != null) {
            model.consumeSuccess(sessionId, groupId)
            onSavedLatest(form)
        }
    }
    return MedicationSaveController(state) { form -> model.save(sessionId, form) }
}
