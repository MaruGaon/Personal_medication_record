package com.example.personal_medication_record.ui.medication

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.medication.MedicationEditDetails
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.ui.home.MedicationForm
import java.math.BigDecimal
import java.util.UUID

// 홈에서 길게 누른 복약 회차의 설정을 ViewModel로 불러와 수정 폼 또는 오류 상태를 표시한다.
@Composable
internal fun EditMedicationScreen(
    // 홈에서 수정 대상으로 선택한 복약 회차(레코드)의 DB ID
    recordId: Long,
    // 뒤로가기 버튼이나 시스템 뒤로가기로 수정 화면을 닫는 콜백
    onBack: () -> Unit,
    // DB 수정 저장이 완료되었을 때 상위에 알려 화면을 닫는 콜백
    onSaved: () -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    // 세션 식별자
    val sessionId = rememberSaveable(recordId) { UUID.randomUUID().toString() }
    // 프로세스 재생성 직후 DB 로딩(details == null) 프레임에서도 편집 중이던 초안이 유실되지 않도록 분기 바깥에 보관한다.
    var draft by rememberSaveable(sessionId, stateSaver = NullableAddMedicationUiStateSaver) {
        mutableStateOf(null)
    }
    // 약 수정에 사용할 기존 정보 조회와 저장을 관리한다.
    val model: EditMedicationViewModel = hiltViewModel()
    // 수정 ViewModel의 로딩·조회 결과·저장 상태. 현재 폼 세션 ID와 대조한다.
    val stored by model.state.collectAsStateWithLifecycle()
    // 복약에 사용하는 상태
    val state = stored.takeIf { it.sessionId == sessionId } ?: MedicationEditUiState()
    // 저장된 최신 이벤트를 상위 호출부에 전달하는 콜백
    val onSavedLatest by rememberUpdatedState(onSaved)
    LaunchedEffect(sessionId, recordId) { model.load(sessionId, recordId) }
    LaunchedEffect(sessionId, state.isSaved, state.successDelivered) {
        if (state.isSaved && !state.successDelivered) {
            model.consumeSuccess(sessionId)
            onSavedLatest()
        }
    }
    // 현재 화면을 닫고 이전 화면으로 돌아가는 동작
    val leave = { if (!state.isSaving) onBack() }
    BackHandler(onBack = leave)
    // 조회된 약품 상세 정보 또는 복약 설정
    val details = state.details
    if (details != null) {
        // 복원된 편집 초안이 있으면 그대로 유지하고, 아직 수정 전이면 DB에서 읽은 설정으로 초기 폼을 구성한다.
        val activeDraft = draft ?: remember(sessionId, details) { details.toEditorState() }
        EditMedicationForm(activeDraft, { if (!state.isSaving) draft = it }, details, state.isSaving, state.error, leave,
            { model.save(sessionId, recordId, it) }, modifier)
    } else {
        Column(modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Text(stringResource(R.string.edit_medication), style = MaterialTheme.typography.headlineSmall)
            if (state.isLoading) {
                CircularProgressIndicator()
                Text(stringResource(R.string.medication_loading))
            } else {
                Text(state.error ?: stringResource(R.string.medication_load_short_error))
                TextButton(onClick = { model.load(sessionId, recordId, retry = true) }) { Text(stringResource(R.string.retry)) }
            }
            TextButton(onClick = leave) { Text(stringResource(R.string.back)) }
        }
    }
}

// 현재 약 설정으로 복원한 수정 초안과 자동완성을 약 추가 공용 양식에 연결한다.
@Composable
private fun EditMedicationForm(
    // 현재 사용자가 편집 중인 복약 수정 초안 상태
    draft: AddMedicationUiState,
    // 입력 필드 변경 시 갱신된 수정 초안을 반영하는 콜백
    onDraftChange: (AddMedicationUiState) -> Unit,
    // DB에서 읽어 온 기존 약 설정 상세 정보(계속 복용 여부, 남은 회차, 총 일수)
    details: MedicationEditDetails,
    // 수정 저장 트랜잭션이 진행 중인지 여부
    isSaving: Boolean,
    // 저장 실패 시 하단에 표시할 오류 메시지(오류가 없으면 null)
    error: String?,
    // 상단 뒤로가기 버튼 클릭 시 수정 화면을 닫는 콜백
    onBack: () -> Unit,
    // 하단 수정 버튼 클릭 시 검증된 폼 데이터를 저장하는 콜백
    onSave: (MedicationForm) -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier,
) {
    // 현재 입력어와 일치하는 자동완성 후보 및 조회 상태
    val suggestions = rememberMedicationNameSuggestions()
    AddMedicationContent(draft, onDraftChange, onBack, onSave,
        modifier = modifier, isEditing = true, cameraEnabled = false,
        nameSuggestions = suggestions.state, onNameQueryChanged = suggestions.onQueryChanged,
        isSaving = isSaving, saveError = error,
        isOngoingEdit = details.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS,
        existingRemainingCount = details.remainingIntakeCount,
        existingSupplyDays = details.supplyDays)
}

// 로딩 전(null) 상태와 사용자가 수정 중인 초안을 함께 Bundle에 저장·복원하는 Saver.
private val NullableAddMedicationUiStateSaver: Saver<AddMedicationUiState?, Any> = Saver(
    save = { state -> state?.let { with(AddMedicationUiStateSaver) { save(it) } } ?: false },
    restore = { raw -> if (raw == false) null else AddMedicationUiStateSaver.restore(raw) },
)

// Room에서 읽은 묶음의 요일·시간·개별 약을 수정 화면의 초기 입력값으로 바꾼다.
private fun MedicationEditDetails.toEditorState() = AddMedicationUiState(
    representativeName = name,
    weekdays = MedicationWeekday.entries.filter { it.isoDay in weekdays }.toSet(),
    times = times.mapIndexed { index, time ->
        MedicationTimeInput(index, MedicationTime(time.substring(0, 2).toInt(), time.substring(3, 5).toInt()))
    }.ifEmpty { listOf(MedicationTimeInput(0, MedicationTime(9, 0))) },
    medicines = medicines.mapIndexed { index, item ->
        MedicationNameInput(index, item.name, BigDecimal.valueOf(item.doseAmount).stripTrailingZeros().toPlainString(),
            item.doseUnit, item.catalogItemId)
    }.ifEmpty { listOf(MedicationNameInput(0)) },
)

// 카메라·사진 버튼이 비활성인 약 수정 양식을 Android Studio에서 확인한다.
@Preview(name = "약 수정 · 이미지/카메라 비활성화", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun EditMedicationPreview() {
    // 편집 중이며 아직 저장되지 않은 복약 입력값
    var draft by remember { mutableStateOf(AddMedicationUiState(
        representativeName = "아침약", weekdays = MedicationWeekday.entries.toSet(),
        medicines = listOf(MedicationNameInput(0, "비타민", "1", "정")))) }
    MaterialTheme {
        AddMedicationContent(draft, { draft = it }, {}, {}, isEditing = true, cameraEnabled = false)
    }
}
