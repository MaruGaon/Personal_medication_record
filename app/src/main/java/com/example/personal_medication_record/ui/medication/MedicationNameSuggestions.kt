package com.example.personal_medication_record.ui.medication

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal data class MedicationNameSuggestionsController(
    // 복약에 사용하는 상태
    val state: MedicationNameSuggestionsState = MedicationNameSuggestionsState(),
    // 자동완성 검색어 변경을 전달하는 콜백
    val onQueryChanged: (Int?, String) -> Unit = { _, _ -> },
)

// 약 추가·수정과 이름 검색에서 Hilt 자동완성 ViewModel을 얻고 화면별 후보 제한과 이벤트를 연결한다.
@Composable
internal fun rememberMedicationNameSuggestions(
    // 자동완성 조회 시 요청할 최대 후보 개수
    limit: Int = 3,
    // 화면별로 독립된 ViewModel 인스턴스를 구분하기 위한 Hilt ViewModel 키
    key: String? = null,
): MedicationNameSuggestionsController {
    if (LocalInspectionMode.current) return MedicationNameSuggestionsController()
    // 화면별 자동완성 조회를 관리한다.
    val model: MedicationNameSuggestionsViewModel = hiltViewModel(key = key)
    // ViewModel 변경을 화면에 반영하기 위해 구독하는 상태
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(model) { onDispose { model.query(null, "", limit) } }
    return MedicationNameSuggestionsController(state) { fieldId, text ->
        model.query(fieldId, text, limit)
    }
}
