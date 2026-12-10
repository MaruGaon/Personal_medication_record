package com.example.personal_medication_record.ui.medication

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.home.MedicationForm
import com.example.personal_medication_record.ui.localizedContentDescription
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 입력 초안을 보관하고 ViewModel로 저장한다. onAddMedication은 DB 저장 성공 후 호출한다. */
// 약 추가 화면의 입력 초안, 자동완성, 카메라·이미지 OCR과 DB 저장 이벤트를 연결한다.
@Composable
fun AddMedicationScreen(
    // 뒤로가기 버튼이나 시스템 뒤로가기로 약 추가 화면을 닫는 콜백
    onBack: () -> Unit,
    // DB 저장에 성공한 뒤 등록 완료된 복약 폼을 상위에 알리는 콜백
    onAddMedication: (MedicationForm) -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 화면 진입 시 초기 입력값으로 사용할 복약 초안 상태
    initialUiState: AddMedicationUiState = AddMedicationUiState(),
) {
    // 편집 중이며 아직 저장되지 않은 복약 입력값
    var draft by rememberSaveable(stateSaver = AddMedicationUiStateSaver) { mutableStateOf(initialUiState) }
    // 약 추가 버튼에서 카메라·이미지 OCR을 열고 결과를 받는 컨트롤러.
    val camera = rememberMedicationCameraController { batchId, medicines ->
        draft = draft.appendDetectedNames(batchId, medicines)
    }
    // 현재 포커스된 입력란에 대한 자동완성 상태와 조회 콜백
    val nameSuggestions = rememberMedicationNameSuggestions()
    // 약 입력을 저장하는 동작 또는 저장 화면 상태
    val save = rememberMedicationSaveController { form ->
        camera.clearSession()
        onAddMedication(form)
    }
    // 현재 화면을 닫고 이전 화면으로 돌아가는 동작
    val leave = {
        if (!save.state.isSaving) {
            camera.clearSession()
            onBack()
        }
    }
    BackHandler(enabled = !LocalInspectionMode.current, onBack = leave)
    AddMedicationContent(
        uiState = draft,
        onUiStateChanged = { if (!save.state.isSaving) draft = it },
        onBack = leave,
        onAddMedication = save.save,
        modifier = modifier,
        onCameraClick = camera.openScanner,
        onImageClick = camera.openImagePicker,
        cameraEnabled = !camera.state.isBusy && !save.state.isSaving,
        recognitionStatus = camera.state,
        nameSuggestions = nameSuggestions.state,
        onNameQueryChanged = nameSuggestions.onQueryChanged,
        isSaving = save.state.isSaving,
        saveError = save.state.errorMessage,
    )
}

/** 상태를 외부에서도 제어할 수 있어 이후 ViewModel의 폼 상태에 연결할 수 있다. */
// 약 추가와 수정이 공유하는 양식을 그린다. 포커스, 자동완성 후보, 세로 스크롤 및 저장 버튼 상태를 연결한다.
@Composable
fun AddMedicationContent(
    // 현재 입력 중인 약 이름, 복용 일수, 요일, 시간, 구성 약 초안 상태
    uiState: AddMedicationUiState,
    // 사용자가 입력 필드를 바꿀 때마다 갱신된 초안 상태를 상위에 반영하는 콜백
    onUiStateChanged: (AddMedicationUiState) -> Unit,
    // 상단 뒤로가기 버튼으로 현재 추가·수정 화면을 닫는 콜백
    onBack: () -> Unit,
    // 하단 '추가' 또는 '수정' 버튼 클릭 시 검증이 끝난 폼 데이터를 저장 계층으로 전달하는 콜백
    onAddMedication: (MedicationForm) -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 상단 카메라 아이콘 클릭 시 실시간 OCR 스캐너를 여는 콜백
    onCameraClick: () -> Unit = {},
    // 카메라·갤러리 OCR 버튼 활성화 여부(수정 화면이거나 저장·인식 중이면 false)
    cameraEnabled: Boolean = true,
    // 현재 진행 중인 OCR 인식 상태 및 결과 배너 표시용 상태(수정 화면이면 null)
    recognitionStatus: MedicationCameraUiState? = null,
    // 상단 갤러리 아이콘 클릭 시 사진 선택기를 여는 콜백
    onImageClick: () -> Unit = {},
    // 포커스된 구성 약 입력란 아래에 띄울 로컬 약품 사전 자동완성 후보 상태
    nameSuggestions: MedicationNameSuggestionsState = MedicationNameSuggestionsState(),
    // 구성 약 입력란의 (필드 ID, 입력 문자열)이 바뀔 때 자동완성 조회를 요청하는 콜백
    onNameQueryChanged: (Int?, String) -> Unit = { _, _ -> },
    // DB 저장 트랜잭션이 진행 중인지 여부(true면 터치·뒤로가기 차단 및 로딩 표시)
    isSaving: Boolean = false,
    // 저장 실패 시 하단에 표시할 오류 메시지(오류가 없으면 null)
    saveError: String? = null,
    // 약 수정 모드 여부(false면 신규 약 추가, true면 기존 약 수정)
    isEditing: Boolean = false,
    // 수정 대상 약이 '계속 복용'으로 등록되어 있는지 여부
    isOngoingEdit: Boolean = false,
    // 수정 대상 약의 현재 남아 있는 예정 회차 수(남은 분량 안내 및 상한·차감 검증용)
    existingRemainingCount: Int = 0,
    // 수정 대상 약에 기존 등록된 총 복용 일수(추가 가능 최대 일수 계산용)
    existingSupplyDays: Int? = null,
) {
    // 스캔 활성화
    val scanEnabled = cameraEnabled && !isEditing && !isSaving
    // 스캔 색상
    val scanColor = if (scanEnabled) Color(0xFF202B55) else Color(0xFFB6BDCC)
    // 입력 행을 추가하거나 저장하기 전에 키보드 포커스를 정리하는 객체.
    val focus = LocalFocusManager.current
    // 입력 양식 스크롤
    val formScroll = rememberScrollState()
    // 약 추가 폼의 세로 스크롤 애니메이션을 실행하는 Compose 범위.
    val scope = rememberCoroutineScope()
    // 약 이름 입력의 스크롤 여백을 픽셀과 dp 사이에서 변환하는 화면 밀도.
    val density = LocalDensity.current
    // 약 이름 입력란의 위치를 계산할 때 기준으로 삼는 스크롤 영역의 좌표.
    var viewport by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // 현재 화면에서 레이아웃에 사용할 수 있는 세로 길이
    var viewportHeight by remember { mutableIntStateOf(0) }
    // 포커스된 약 식별자
    var focusedMedicineId by remember { mutableStateOf<Int?>(null) }
    // 아래쪽 스크롤 코루틴 작업
    var bottomScrollJob by remember { mutableStateOf<Job?>(null) }
    // 정렬 위치 요청
    var alignmentRequest by remember { mutableStateOf<Pair<Int, LayoutCoordinates>?>(null) }
    // 정렬 위치 버전
    var alignmentVersion by remember { mutableIntStateOf(0) }
    // 마지막 날짜를 가운데 정렬하기 위해 끝에 확보할 여백(px)
    var trailingSpacePx by remember { mutableIntStateOf(0) }
    // 약 이름 입력란을 현재 수정하고 있는지 나타내는 상태
    val editingName = focusedMedicineId?.let { id -> uiState.medicines.any { it.id == id } } == true
    // 포커스된 이름
    val focusedName = uiState.medicines.firstOrNull { it.id == focusedMedicineId }?.name.orEmpty()
    LaunchedEffect(focusedMedicineId, focusedName, editingName) {
        onNameQueryChanged(focusedMedicineId.takeIf { editingName }, focusedName)
    }
    // 포커스를 받은 약 이름 입력란을 목록 상단으로 올리는 동작
    val alignNameToTop: (Int, LayoutCoordinates) -> Unit = { id, field ->
        bottomScrollJob?.cancel()
        alignmentRequest = id to field
        alignmentVersion++
        trailingSpacePx = viewportHeight
    }
    LaunchedEffect(focusedMedicineId, alignmentVersion, editingName) {
        // id는 현재 처리하는 항목을 구분하는 식별자 · field는 현재 값을 입력하거나 위치를 계산하는 입력란
        val (id, field) = alignmentRequest ?: return@LaunchedEffect
        if (!editingName || focusedMedicineId != id) return@LaunchedEffect
        // A field-to-field focus transfer must settle before starting its scroll.
        // The old field's blur callback must not cancel the new field's request.
        repeat(2) { withFrameNanos { } }
        // 감지하거나 배치할 영역의 크기
        val area = viewport
        if (field.isAttached && area?.isAttached == true) {
            // 현재 연산이나 화면 이동의 대상
            val target = formScroll.value + area.localPositionOf(field, Offset.Zero).y
            formScroll.animateScrollTo(target.roundToInt().coerceAtLeast(0))
        }
    }
    Column(modifier.fillMaxSize().background(Color.White).imePadding()
        .pointerInput(isSaving) {
            if (isSaving) {
                // 저장 중에는 현재 폼을 유지하고 새 터치 입력을 받지 않는다.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
        }
        .pointerInput(focus) {
            // Unhandled taps on blank space end editing; child fields/buttons handle their own taps.
            detectTapGestures(onTap = { focus.clearFocus() })
        }.testTag(if (isEditing) "edit_medication_screen" else "add_medication_screen")) {
        Box(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onBack, enabled = !isSaving, modifier = Modifier.align(Alignment.CenterStart).size(48.dp)
                .localizedContentDescription(stringResource(R.string.back))) {
                AddFormIcon(AddFormIconType.BACK, Color(0xFF202B55), Modifier.size(28.dp))
            }
            Text(if (isEditing) stringResource(R.string.edit_medication) else stringResource(R.string.add_medication), color = Color(0xFF19234C), fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.align(Alignment.CenterEnd)) {
                IconButton(onClick = { focus.clearFocus(); onImageClick() }, enabled = scanEnabled,
                    modifier = Modifier.size(48.dp).localizedContentDescription(stringResource(R.string.recognize_medication_image))
                        .testTag("open_medication_image")) {
                    AddFormIcon(AddFormIconType.IMAGE, scanColor, Modifier.size(28.dp))
                }
                IconButton(
                    onClick = { focus.clearFocus(); onCameraClick() },
                    enabled = scanEnabled,
                    modifier = Modifier.size(48.dp)
                        .localizedContentDescription(stringResource(R.string.open_camera)).testTag("open_medication_camera"),
                ) {
                    AddFormIcon(AddFormIconType.CAMERA, scanColor, Modifier.size(28.dp))
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned {
            viewport = it
            viewportHeight = it.size.height
        }) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(formScroll).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Spacer(Modifier.height(6.dp))
                if (isEditing) {
                    Text(stringResource(R.string.medication_edit_scope),
                        color = Color(0xFF647084), fontSize = 13.sp)
                }
                recognitionStatus?.let { MedicationRecognitionStatus(it) }
                MedicationNameField(
                    value = uiState.representativeName,
                    onValueChange = { onUiStateChanged(uiState.copy(representativeName = it)) },
                    placeholder = stringResource(R.string.medication_display_name_hint),
                    description = stringResource(R.string.medication_display_name), icon = AddFormIconType.PENCIL,
                    modifier = Modifier.testTag("representative_name"),
                )
                val intakeLimitExceeded = uiState.exceedsIntakeLimit(isEditing, isOngoingEdit, existingRemainingCount)
                if (isOngoingEdit) {
                    Text(stringResource(R.string.edit_ongoing_to_period_help), color = Color(0xFF647084), fontSize = 13.sp)
                } else if (isEditing) {
                    val timesCount = uiState.times.size.coerceAtLeast(1)
                    val enteredDays = uiState.supplyDaysValue?.takeIf { it > 0 }
                    val remainingGuide = if (enteredDays == null) {
                        when {
                            existingRemainingCount <= 0 -> stringResource(R.string.edit_remaining_empty)
                            existingRemainingCount % timesCount == 0 -> stringResource(
                                R.string.edit_remaining_exact,
                                existingRemainingCount / timesCount,
                                existingRemainingCount,
                            )
                            else -> stringResource(
                                R.string.edit_remaining_approx,
                                (existingRemainingCount + timesCount - 1) / timesCount,
                                existingRemainingCount,
                            )
                        }
                    } else {
                        val afterCount = if (uiState.subtractSupplyDays) {
                            (existingRemainingCount - enteredDays * timesCount).coerceAtLeast(0)
                        } else {
                            existingRemainingCount + enteredDays * timesCount
                        }
                        when {
                            afterCount <= 0 -> stringResource(R.string.edit_remaining_preview_empty, existingRemainingCount)
                            afterCount % timesCount == 0 -> stringResource(
                                R.string.edit_remaining_preview_exact,
                                existingRemainingCount,
                                afterCount / timesCount,
                                afterCount,
                            )
                            else -> stringResource(
                                R.string.edit_remaining_preview_approx,
                                existingRemainingCount,
                                (afterCount + timesCount - 1) / timesCount,
                                afterCount,
                            )
                        }
                    }
                    Text(
                        text = remainingGuide,
                        color = if (enteredDays != null) FormBlue else Color(0xFF52627A),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("edit_remaining_summary"),
                    )
                }
                MedicationSupplyDaysField(
                    value = uiState.supplyDays,
                    exceedsIntakeLimit = intakeLimitExceeded,
                    onValueChange = { onUiStateChanged(uiState.updateSupplyDays(it)) },
                    isEditing = isEditing,
                    isOngoingEdit = isOngoingEdit,
                    subtractMode = uiState.subtractSupplyDays,
                    onSubtractModeChanged = { onUiStateChanged(uiState.setSubtractSupplyDays(it)) },
                    maxDays = uiState.maxEditableSupplyDays(
                        isEditing = isEditing,
                        isOngoingEdit = isOngoingEdit,
                        existingSupplyDays = existingSupplyDays,
                        existingRemainingCount = existingRemainingCount,
                    ),
                )
                WeekdaySelector(uiState.weekdays, onToggle = { onUiStateChanged(uiState.toggleWeekday(it)) })
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    uiState.times.forEach { input ->
                        key(input.id) {
                            MedicationTimeRow(
                                input = input,
                                onTimeChanged = { onUiStateChanged(uiState.updateTime(input.id, it)) },
                                onRemove = if (uiState.times.size > 1) {
                                    { onUiStateChanged(uiState.removeTime(input.id)) }
                                } else null,
                            )
                        }
                    }
                    if (uiState.hasDuplicateTimes) {
                        Text(stringResource(R.string.duplicate_intake_times), color = Color(0xFFCC3D55), fontSize = 13.sp)
                    }
                    AddTimeButton(onClick = { onUiStateChanged(uiState.addTime()) })
                }
                HorizontalDivider(color = Color(0xFFDFE6F4), thickness = 2.dp)
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    uiState.medicines.forEachIndexed { index, input ->
                        key(input.id) {
                            MedicationInputCard(
                                input = input,
                                number = index + 1,
                                onNameChanged = {
                                    onUiStateChanged(uiState.updateMedicine(input.id, it))
                                },
                                onDoseChanged = { onUiStateChanged(uiState.updateDoseAmount(input.id, it)) },
                                onUnitChanged = { onUiStateChanged(uiState.updateDoseUnit(input.id, it)) },
                                onRemove = if (uiState.medicines.size > 1) {
                                    {
                                        onUiStateChanged(uiState.removeMedicine(input.id))
                                    }
                                } else null,
                                onNameFocusChanged = { hasFocus ->
                                    if (hasFocus) focusedMedicineId = input.id
                                    else if (focusedMedicineId == input.id) {
                                        focusedMedicineId = null
                                    }
                                },
                                onNameTap = { field -> alignNameToTop(input.id, field) },
                                suggestions = nameSuggestions.takeIf {
                                    focusedMedicineId == input.id && it.fieldId == input.id && it.query == input.name
                                },
                                onNameSelected = { medicine ->
                                    onUiStateChanged(uiState.selectMedicine(input.id, medicine))
                                },
                            )
                        }
                    }
                    AddMedicineButton(onClick = {
                        alignmentRequest = null
                        bottomScrollJob?.cancel()
                        focus.clearFocus()
                        onUiStateChanged(uiState.addMedicine())
                        bottomScrollJob = scope.launch {
                            // Wait for the new card and removed editing space to be laid out.
                            repeat(2) { withFrameNanos { } }
                            formScroll.animateScrollTo(formScroll.maxValue)
                            // The keyboard may resize the viewport during the animation.
                            formScroll.scrollTo(formScroll.maxValue)
                        }
                    })
                }
                // Add only the space needed by the currently focused field, not a full screen.
                Spacer(Modifier
                    .height(if (editingName) with(density) { trailingSpacePx.toDp() }.coerceAtLeast(8.dp) else 8.dp)
                    .onGloballyPositioned { end ->
                        // 포커스된 약 이름 입력을 스크롤 영역 상단으로 정렬하라는 요청.
                        val request = alignmentRequest
                        // 현재 값을 입력하거나 위치를 계산하는 입력란
                        val field = request?.second
                        if (editingName && request?.first == focusedMedicineId &&
                            field?.isAttached == true && end.isAttached) {
                            // 현재 입력란 아래에 배치된 콘텐츠의 높이
                            val contentAfterField = field.localPositionOf(end, Offset.Zero).y
                            trailingSpacePx = (viewportHeight - contentAfterField).roundToInt().coerceAtLeast(0)
                        }
                    })
            }
        }
        if (saveError != null) {
            Text(saveError, color = Color(0xFFCC3D55), fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)
                    .testTag("medication_save_error"))
        }
        // 입력 유효성과 OCR·저장 진행 상태로 결정한 제출 버튼 활성 여부.
        val enabled = uiState.canSubmit(isEditing, isOngoingEdit, existingRemainingCount, existingSupplyDays) &&
            recognitionStatus?.isBusy != true && !isSaving
        Button(
            onClick = {
                focus.clearFocus()
                onAddMedication(uiState.toForm(isEditing, isOngoingEdit, existingRemainingCount, existingSupplyDays))
            },
            enabled = enabled,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)
                .fillMaxWidth().height(58.dp)
                .background(Brush.horizontalGradient(listOf(
                    Color(0xFF3E8BFF).copy(alpha = if (enabled) 1f else .45f),
                    Color(0xFF4D91FA).copy(alpha = if (enabled) 1f else .45f),
                )), RoundedCornerShape(22.dp)).testTag("submit_medication"),
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                contentColor = Color.White, disabledContentColor = Color.White),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isSaving) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                }
                Text(if (isSaving) stringResource(R.string.save_loading) else if (isEditing) stringResource(R.string.edit) else stringResource(R.string.add), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// Android Studio에서 일반 약 추가 폼을 미리 보여 준다.
@Preview(name = "약 추가", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun AddMedicationScreenPreview() {
    MaterialTheme {
        AddMedicationScreen({}, {}, initialUiState = AddMedicationUiState(
            supplyDays = "7",
            weekdays = setOf(MedicationWeekday.MONDAY, MedicationWeekday.WEDNESDAY, MedicationWeekday.FRIDAY),
            medicines = listOf(
                MedicationNameInput(0, "비타민", "2"),
                MedicationNameInput(1, "가루약", "1", "포"),
            ),
        ))
    }
}

// OCR에서 고른 약 이름이 채워진 추가 폼을 미리 보여 준다.
@Preview(name = "촬영 후 약 이름 자동 추가", showBackground = true, widthDp = 393, heightDp = 900)
@Composable
private fun DetectedMedicationScreenPreview() {
    // 약 추가 폼에 표시할 구성약 입력 또는 OCR 미리보기 후보 목록.
    val medicines = listOf(
        com.example.personal_medication_record.domain.catalog.CatalogMedication("preview1", "예시약정"),
        com.example.personal_medication_record.domain.catalog.CatalogMedication("preview2", "다른약캡슐"),
    )
    MaterialTheme {
        AddMedicationContent(AddMedicationUiState(supplyDays = "7").appendDetectedNames("preview", medicines), {}, {}, {},
            recognitionStatus = MedicationCameraUiState(result = MedicationOcrResult(medicines, "preview")))
    }
}

// 저장 중 폼이 잠기고 버튼 문구가 바뀌는 상태를 미리 보여 준다.
@Preview(name = "약 추가 · 저장 중", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun SavingMedicationScreenPreview() {
    MaterialTheme {
        AddMedicationContent(
            uiState = AddMedicationUiState(representativeName = "아침 약", supplyDays = "7",
                weekdays = setOf(MedicationWeekday.MONDAY), medicines = listOf(MedicationNameInput(0, "예시약정"))),
            onUiStateChanged = {}, onBack = {}, onAddMedication = {},
            isSaving = true, cameraEnabled = false,
        )
    }
}

// 약 등록 실패 메시지가 있는 폼을 미리 보여 준다.
@Preview(name = "약 추가 · 저장 실패", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun FailedMedicationSavePreview() {
    MaterialTheme {
        AddMedicationContent(
            uiState = AddMedicationUiState(representativeName = "아침 약", supplyDays = "7",
                weekdays = setOf(MedicationWeekday.MONDAY), medicines = listOf(MedicationNameInput(0, "예시약정"))),
            onUiStateChanged = {}, onBack = {}, onAddMedication = {},
            saveError = stringResource(R.string.add_save_error),
        )
    }
}
