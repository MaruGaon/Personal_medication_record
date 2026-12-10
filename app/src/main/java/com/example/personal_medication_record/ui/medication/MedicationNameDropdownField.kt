package com.example.personal_medication_record.ui.medication

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.CatalogMedication

/** 입력란과 같은 레이아웃에 후보를 표시한다. 검색 결과로 포커스/입력값을 바꾸지 않는다. */
// 약 이름 입력란 아래에 자동완성 후보를 인라인으로 붙이고 포커스와 후보 선택 이벤트를 전달한다.
@Composable
internal fun MedicationNameDropdownField(
    // 입력란 ID와 현재 약 이름 문자열을 담은 개별 약 입력 상태
    input: MedicationNameInput,
    // 사용자가 약 이름을 입력·수정할 때 새 문자열을 전달하는 콜백
    onNameChanged: (String) -> Unit,
    // 약 이름 입력란의 포커스 변경 여부(true=포커스 획득)를 알리는 콜백
    onFieldFocusChanged: (Boolean) -> Unit = {},
    // 입력란 탭 또는 포커스 시 스크롤 상단 정렬에 사용할 레이아웃 좌표를 전달하는 콜백
    onFieldTap: (LayoutCoordinates) -> Unit = {},
    // 입력란 아래 인라인 목록에 표시할 자동완성 조회 상태(없으면 null)
    suggestions: MedicationNameSuggestionsState? = null,
    // 자동완성 목록에서 항목을 눌렀을 때 선택한 약품 정보를 전달하는 콜백
    onNameSelected: (CatalogMedication) -> Unit = { onNameChanged(it.name) },
) {
    // 현재 약 이름 입력란 아래에 후보 목록을 표시하는 상태.
    var expanded by remember(input.id) { mutableStateOf(false) }
    // 약 이름 입력란을 스크롤 영역 맨 위로 이동시킬 때 기준이 되는 좌표.
    var coordinates by remember(input.id) { mutableStateOf<LayoutCoordinates?>(null) }
    // 입력란이 눌렸을 때 위치 정보를 전달할 최신 콜백
    val fieldTap by rememberUpdatedState(onFieldTap)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MedicationNameField(value = input.name,
            onValueChange = { text -> onNameChanged(text); expanded = text.isNotBlank() },
            placeholder = stringResource(R.string.medication_name_hint), description = stringResource(R.string.medication_name), icon = AddFormIconType.PILL,
            modifier = Modifier.onGloballyPositioned { coordinates = it }
                .onFocusChanged {
                    expanded = it.isFocused && input.name.isNotBlank()
                    onFieldFocusChanged(it.isFocused)
                    // Also align on focus gain: the previous field may consume/cancel a tap
                    // while closing its inline list during the same focus transfer.
                    if (it.isFocused) {
                        coordinates?.takeIf { field -> field.isAttached }?.let { fieldTap(it) }
                    }
                }
                .pointerInput(input.id) {
                    // Observe taps without consuming the text field's cursor/keyboard gestures.
                    awaitEachGesture {
                        // 터치가 시작된 포인터 이벤트
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        // 터치가 끝난 포인터 이벤트
                        val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                        if (up != null && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop &&
                            up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                            coordinates?.takeIf { it.isAttached }?.let { fieldTap(it) }
                        }
                    }
                }
                .testTag("medicine_name_${input.id}"))
        if (expanded) {
            MedicationNameSuggestionList(input.id, suggestions) { medicine ->
                expanded = false
                onNameSelected(medicine)
            }
        }
    }
}

// 약 입력과 이름 검색 팝업에서 공유하는 후보 목록을 그린다. 표시 상한과 로딩·실패·빈 상태를 적용한다.
@Composable
internal fun MedicationNameSuggestionList(
    // 자동완성 목록과 옵션 테스트 태그를 구분하기 위한 입력란 ID
    fieldId: Int,
    // 로딩·실패·후보 목록을 담은 자동완성 조회 상태(null이면 로딩 중으로 표시)
    suggestions: MedicationNameSuggestionsState?,
    // 목록에 표시할 최대 후보 개수
    limit: Int = 3,
    // 후보 항목을 눌렀을 때 선택한 약품 정보를 전달하는 콜백
    onSelected: (CatalogMedication) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().heightIn(max = (limit * 80).dp).verticalScroll(rememberScrollState())
            .testTag("medicine_name_suggestions_$fieldId")) {
            when {
                suggestions == null || suggestions.isLoading -> SuggestionMessage(stringResource(R.string.medication_name_searching))
                suggestions.failed -> SuggestionMessage(stringResource(R.string.medication_name_search_error))
                suggestions.medicines.isEmpty() -> SuggestionMessage(stringResource(R.string.medication_name_no_match))
                else -> suggestions.medicines.take(limit).forEach { medicine ->
                    key(medicine.itemSeq) {
                        DropdownMenuItem(
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(medicine.name)
                                    if (medicine.manufacturer.isNotBlank()) {
                                        Text(medicine.manufacturer, fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            },
                            onClick = { onSelected(medicine) },
                            modifier = Modifier.testTag("medicine_name_option_${fieldId}_${medicine.itemSeq}"),
                        )
                    }
                }
            }
        }
    }
}

// 자동완성 후보를 보여 줄 수 없을 때 목록 안에 상태 문구를 표시한다.
@Composable
private fun SuggestionMessage(
    // 자동완성 목록 영역에 표시할 상태 안내 문구(검색 중·오류·결과 없음)
    message: String,
) {
    Text(message, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// 약 이름 입력란 바로 아래에 표시하는 인라인 후보 목록을 미리 보여 준다.
@Preview(name = "약 이름 자동완성 · 후보 3개", showBackground = true, widthDp = 345)
@Composable
private fun MedicationNameSuggestionsPreview() {
    MaterialTheme {
        MedicationNameSuggestionList(0, MedicationNameSuggestionsState(
            fieldId = 0, query = "예시", medicines = listOf(
                CatalogMedication("preview1", "예시약정", "예시 제약"),
                CatalogMedication("preview2", "예시약서방정", "예시 제약"),
                CatalogMedication("preview3", "예시약캡슐", "예시 제약"),
            ),
        )) {}
    }
}
