package com.example.personal_medication_record.ui.medication

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.CatalogMedication

internal data class MedicationCameraController(
    // 약 이름 인식에 사용하는 상태
    val state: MedicationCameraUiState = MedicationCameraUiState(),
    // 카메라로 약 이름을 읽는 화면을 여는 동작
    val openScanner: () -> Unit = {},
    // 현재 카메라·OCR 작업과 선택 결과를 초기화하는 동작
    val clearSession: () -> Unit = {},
    // 기기에서 OCR에 사용할 이미지를 고르는 동작
    val openImagePicker: () -> Unit = {},
)

// 약 추가 화면의 카메라 버튼과 이미지 선택 결과를 OCR ViewModel에 연결한다. 인식 상태에 따라 스캔·후보·결과 화면을 연다.
@Composable
internal fun rememberMedicationCameraController(
    // OCR 후보 선택을 확정했을 때 (배치 ID, 선택한 약품 목록)을 폼에 전달하는 콜백
    onMedicinesSelected: (String, List<CatalogMedication>) -> Unit = { _, _ -> },
): MedicationCameraController {
    if (LocalInspectionMode.current) return MedicationCameraController()
    // 카메라와 선택한 이미지의 OCR 작업을 관리한다.
    val model: MedicationCameraViewModel = hiltViewModel()
    // 약 추가에서 갤러리 이미지를 고르고 URI를 받는 시스템 사진 선택 실행기.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.analyzeSelectedImage(uri)
    }
    // 고르기 이미지
    val pickImage = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    // ViewModel 변경을 화면에 반영하기 위해 구독하는 상태
    val state by model.state.collectAsStateWithLifecycle()
    // 선택한 이벤트를 상위 호출부에 전달하는 콜백
    val onSelected by rememberUpdatedState(onMedicinesSelected)
    LaunchedEffect(state.result?.batchId) {
        state.result?.let { onSelected(it.batchId, it.medicines) }
    }
    if (state.cameraOpen) MedicationCameraDialog(state, model::canAnalyzeFrame, model::analyzeFrame,
        model::clearSession, model::frameFailed, model::cameraDetached, model::awaitSteadyFrame)
    if (state.groups.isNotEmpty()) MedicationCandidateDialog(state, model::selectCandidate, model::excludeGroup,
        model::confirmSelection, if (state.fromSelectedImage) pickImage else model::openScanner, model::clearSession)
    if (state.isProcessingSelectedImage || state.selectedImageError != null) {
        MedicationImageRecognitionDialog(state, model::clearSession, pickImage)
    }
    return MedicationCameraController(state, model::openScanner, model::clearSession, pickImage)
}

// OCR 후보 선택을 마친 뒤 폼에 반영한 약 이름 수를 보여 준다.
@Composable
internal fun MedicationRecognitionStatus(
    // 반영 완료된 OCR 결과를 포함한 카메라·이미지 인식 상태
    state: MedicationCameraUiState,
) {
    // 작업을 수행한 뒤 받은 결과
    val result = state.result ?: return
    Surface(modifier = Modifier.fillMaxWidth().testTag("medication_recognition_status"),
        color = Color(0xFFEEF5FF), shape = RoundedCornerShape(16.dp)) {
        Text(stringResource(R.string.ocr_apply_result, result.medicines.size),
            color = FormInk, modifier = Modifier.padding(16.dp))
    }
}

// 약 추가 폼의 OCR 반영 안내를 Android Studio에서 확인한다.
@Preview(name = "선택한 약 반영 안내", showBackground = true, widthDp = 393)
@Composable
private fun MedicationRecognitionStatusPreview() {
    MaterialTheme { MedicationRecognitionStatus(MedicationCameraUiState(result = MedicationOcrResult(
        listOf(CatalogMedication("preview", "예시약정")), "preview"))) }
}
