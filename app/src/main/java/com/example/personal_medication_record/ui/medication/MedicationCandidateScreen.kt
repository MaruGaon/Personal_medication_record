package com.example.personal_medication_record.ui.medication

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.CatalogMedication
import com.example.personal_medication_record.domain.catalog.MedicationCandidateGroup

// OCR 후보 확인 화면을 전체 화면 팝업으로 열고 선택·제외·재시도·확정을 전달한다.
@Composable
internal fun MedicationCandidateDialog(
    // 후보 그룹 목록과 현재 선택된 품목코드를 담은 OCR 화면 상태
    state: MedicationCameraUiState,
    // 특정 그룹에서 라디오 버튼으로 약품 후보를 선택했을 때 (그룹 ID, 품목코드)를 전달하는 콜백
    onSelect: (String, String) -> Unit,
    // 인식 결과에서 제외 버튼을 눌렀을 때 제외할 그룹 ID를 전달하는 콜백
    onExclude: (String) -> Unit,
    // 선택한 약품들을 확정해 입력 폼에 반영하는 콜백
    onConfirm: () -> Unit,
    // 다시 촬영 또는 다른 이미지 선택으로 돌아가는 콜백
    onRescan: () -> Unit,
    // 닫기 버튼이나 뒤로가기로 후보 선택 팝업을 닫는 콜백
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        MedicationCandidateContent(state, onSelect, onExclude, onConfirm, onRescan, onClose)
    }
}

// 인식된 약 이름 그룹별로 후보 목록과 현재 선택을 표시한다.
@Composable
internal fun MedicationCandidateContent(
    // 후보 그룹 목록, 선택 상태, 확정 가능 여부를 담은 OCR 화면 상태
    state: MedicationCameraUiState,
    // 특정 그룹에서 후보 약품을 선택했을 때 (그룹 ID, 품목코드)를 전달하는 콜백
    onSelect: (String, String) -> Unit,
    // 특정 그룹의 제외 버튼을 눌렀을 때 그룹 ID를 전달하는 콜백
    onExclude: (String) -> Unit,
    // 하단 '선택한 약 추가' 버튼 클릭 시 선택을 확정하는 콜백
    onConfirm: () -> Unit,
    // 하단 '다시 스캔' 버튼 클릭 시 재스캔 또는 재선택을 요청하는 콜백
    onRescan: () -> Unit,
    // 상단 '닫기' 버튼 클릭 시 후보 화면을 닫는 콜백
    onClose: () -> Unit,
) {
    Surface(color = Color(0xFFF6F9FF), modifier = Modifier.fillMaxSize().testTag("medication_candidate_screen")) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ocr_candidate_title), color = FormInk, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
            }
            Text(stringResource(R.string.ocr_candidate_help), color = Color(0xFF5F6D85),
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(state.groups, key = { it.id }) { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(group.recognizedText, color = FormInk, fontWeight = FontWeight.Bold)
                                Text(if (group.exact) stringResource(R.string.ocr_exact_match) else stringResource(R.string.ocr_similar_candidates, group.candidates.size),
                                    color = FormBlue, fontSize = 12.sp)
                                Text(when {
                                    group.formCorrected -> stringResource(R.string.ocr_form_corrected, group.observationCount)
                                    group.needsReview || group.observationCount < 2 -> stringResource(R.string.ocr_review, group.observationCount)
                                    else -> stringResource(R.string.ocr_repeat, group.observationCount)
                                }, color = Color(0xFF5F6D85), fontSize = 12.sp,
                                    modifier = Modifier.testTag("candidate_evidence_${group.id}"))
                            }
                            TextButton(onClick = { onExclude(group.id) }, modifier = Modifier.testTag("exclude_candidate_${group.id}")) { Text(stringResource(R.string.exclude)) }
                        }
                        Surface(shape = RoundedCornerShape(24.dp), color = Color.White,
                            border = BorderStroke(1.dp, Color(0xFFD5E0F2)),
                            modifier = Modifier.fillMaxWidth().testTag("candidate_group_${group.id}")) {
                            Column(Modifier.selectableGroup()) {
                                group.candidates.forEachIndexed { index, medicine ->
                                    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp)
                                        .selectable(selected = state.selectedIds[group.id] == medicine.itemSeq,
                                            role = Role.RadioButton, onClick = { onSelect(group.id, medicine.itemSeq) })
                                        .testTag("candidate_${group.id}_${medicine.itemSeq}").padding(vertical = 12.dp, horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(selected = state.selectedIds[group.id] == medicine.itemSeq, onClick = null)
                                        Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            // 후보 이름은 생략 부호 없이 끝까지 표시한다.
                                            Text(medicine.name, color = FormInk, fontSize = 16.sp)
                                            if (medicine.manufacturer.isNotBlank()) Text(medicine.manufacturer,
                                                color = Color(0xFF68768E), fontSize = 12.sp)
                                        }
                                    }
                                    if (index != group.candidates.lastIndex) HorizontalDivider(color = Color(0xFFE2E9F5))
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onRescan, modifier = Modifier.weight(1f).heightIn(min = 54.dp)
                    .testTag("rescan_medication")) { Text(stringResource(R.string.rescan)) }
                Button(onClick = onConfirm, enabled = state.canConfirm,
                    modifier = Modifier.weight(1.4f).heightIn(min = 54.dp).testTag("confirm_medication_candidates")) {
                    Text(stringResource(R.string.add_selected_medications))
                }
            }
        }
    }
}

// 여러 OCR 약 이름 후보를 고르는 화면을 Studio에서 확인한다.
@Preview(name = "정확한 이름과 유사 후보 선택", showBackground = true, widthDp = 393, heightDp = 850)
@Composable
private fun MedicationCandidatePreview() {
    // OCR 후보 팝업에서 제품을 확인하고 선택할 약 이름 그룹 목록.
    val groups = listOf(
        MedicationCandidateGroup("first", "예시약정", listOf(CatalogMedication("a", "예시약정", "예시제약")), true, observationCount = 5),
        MedicationCandidateGroup("second", "다른약…", listOf(CatalogMedication("b", "다른약정"),
            CatalogMedication("c", "다른약서방정"), CatalogMedication("d", "다른약캡슐")), false, needsReview = true),
        MedicationCandidateGroup("corrected", "타이레놀졍500mg", listOf(CatalogMedication("e", "타이레놀정500밀리그람")),
            false, observationCount = 3, needsReview = true, formCorrected = true),
    )
    MaterialTheme { MedicationCandidateContent(MedicationCameraUiState(groups = groups), { _, _ -> }, {}, {}, {}, {}) }
}
