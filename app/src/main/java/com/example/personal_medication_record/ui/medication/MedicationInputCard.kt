package com.example.personal_medication_record.ui.medication

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.ui.localizedContentDescription

/** 약 이름과 1회 복용 개수(정/포/캡슐)를 한 묶음으로 편집한다. */
// 약 추가·수정에서 한 약의 이름·복용량·단위와 행 삭제를 한 카드에 묶는다.
@Composable
internal fun MedicationInputCard(
    // 이 카드에 표시하고 편집할 개별 약의 이름·복용량·단위 상태
    input: MedicationNameInput,
    // 카드 상단 제목('약 1', '약 2' 등)에 표시할 1부터 시작하는 순번
    number: Int,
    // 개별 약 이름을 직접 입력하거나 수정했을 때 새 문자열을 전달하는 콜백
    onNameChanged: (String) -> Unit,
    // 1회 복용량 숫자를 수정했을 때 새 문자열을 전달하는 콜백
    onDoseChanged: (String) -> Unit,
    // 복용량 단위(정·포·캡슐)를 선택했을 때 새 단위를 전달하는 콜백
    onUnitChanged: (String) -> Unit,
    // 카드 삭제 버튼 클릭 시 이 약 입력 행을 제거하는 콜백(null이면 삭제 버튼 숨김)
    onRemove: (() -> Unit)?,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 약 이름 입력란의 포커스 획득·해제 여부를 상위에 알리는 콜백
    onNameFocusChanged: (Boolean) -> Unit = {},
    // 약 이름 입력란을 탭하거나 포커스했을 때 스크롤 정렬 기준 좌표를 전달하는 콜백
    onNameTap: (LayoutCoordinates) -> Unit = {},
    // 현재 입력란에 표시할 로컬 약품 사전 자동완성 후보 상태(해당 없으면 null)
    suggestions: MedicationNameSuggestionsState? = null,
    // 자동완성 후보를 눌렀을 때 선택한 약품 항목을 전달하는 콜백
    onNameSelected: (CatalogMedication) -> Unit = { onNameChanged(it.name) },
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("medicine_group_${input.id}"),
        shape = RoundedCornerShape(18.dp), color = Color(0xFFFBFCFF),
        border = BorderStroke(1.dp, Color(0xFFDCE5F3)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.medication_item_number, number), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = FormInk)
                if (onRemove != null) {
                    TextButton(onClick = onRemove, modifier = Modifier.testTag("remove_medicine_${input.id}")
                        .localizedContentDescription(stringResource(R.string.delete_medication_group_description, number))) {
                        Text(stringResource(R.string.delete), color = Color(0xFFAF4658))
                    }
                }
            }
            MedicationNameDropdownField(input, onNameChanged, onNameFocusChanged, onNameTap,
                suggestions = suggestions, onNameSelected = onNameSelected)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                MedicationDoseField(input = input, onValueChange = onDoseChanged, onUnitChanged = onUnitChanged,
                    modifier = Modifier.widthIn(min = 160.dp, max = 200.dp).testTag("medicine_dose_${input.id}"))
            }
        }
    }
}

// 개별 약 입력 카드의 배치를 Android Studio에서 확인한다.
@Preview(name = "약 이름과 복용 개수", showBackground = true, widthDp = 393, heightDp = 550)
@Preview(name = "약 이름과 복용 개수 · 작은 화면", showBackground = true, widthDp = 320, heightDp = 550)
@Composable
private fun MedicationInputCardPreview() {
    MaterialTheme {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            MedicationInputCard(MedicationNameInput(0, "비타민", "1", "캡슐"), 1, {}, {}, {}, {})
            MedicationInputCard(MedicationNameInput(1, "가루약", "1", "포"), 2, {}, {}, {}, {})
        }
    }
}
