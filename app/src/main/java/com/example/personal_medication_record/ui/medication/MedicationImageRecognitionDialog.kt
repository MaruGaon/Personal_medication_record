package com.example.personal_medication_record.ui.medication

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.personal_medication_record.R

// 갤러리 이미지 OCR을 진행하는 동안 처리 상태를 보여 주고 실패하면 닫기 또는 다른 이미지 선택을 제공한다.
@Composable
internal fun MedicationImageRecognitionDialog(
    // 선택 이미지 OCR 처리 중 여부, 안내 문구, 오류 메시지를 담은 상태
    state: MedicationCameraUiState,
    // 취소·닫기 버튼이나 바깥 터치로 다이얼로그를 닫고 세션을 정리하는 콜백
    onClose: () -> Unit,
    // 인식 실패 후 '다른 이미지 선택' 버튼을 눌렀을 때 사진 선택기를 다시 여는 콜백
    onPickAgain: () -> Unit,
) {
    AlertDialog(onDismissRequest = onClose,
        modifier = Modifier.testTag("medication_image_recognition_dialog"),
        title = { Text(if (state.isProcessingSelectedImage) stringResource(R.string.ocr_image_progress_title) else stringResource(R.string.ocr_image_result_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (state.isProcessingSelectedImage) CircularProgressIndicator()
                Text(state.selectedImageError ?: state.statusMessage ?: stringResource(R.string.ocr_image_working))
            }
        },
        confirmButton = {
            if (!state.isProcessingSelectedImage) TextButton(onClick = onPickAgain,
                modifier = Modifier.testTag("pick_medication_image_again")) { Text(stringResource(R.string.ocr_pick_another)) }
        },
        dismissButton = {
            TextButton(onClick = onClose, modifier = Modifier.testTag("close_medication_image_recognition")) {
                Text(if (state.isProcessingSelectedImage) stringResource(R.string.cancel) else stringResource(R.string.close))
            }
        })
}

// 이미지 OCR 진행 상태의 팝업을 미리 보여 준다.
@Preview(name = "선택 이미지 OCR 처리 중", showBackground = true)
@Composable
private fun ImageRecognitionProcessingPreview() {
    MaterialTheme { MedicationImageRecognitionDialog(MedicationCameraUiState(isProcessingSelectedImage = true), {}, {}) }
}

// 이미지 OCR 실패와 재선택 버튼을 미리 보여 준다.
@Preview(name = "선택 이미지 인식 실패", showBackground = true)
@Composable
private fun ImageRecognitionFailurePreview() {
    MaterialTheme { MedicationImageRecognitionDialog(MedicationCameraUiState(
        selectedImageError = stringResource(R.string.ocr_image_unrecognized)), {}, {}) }
}
