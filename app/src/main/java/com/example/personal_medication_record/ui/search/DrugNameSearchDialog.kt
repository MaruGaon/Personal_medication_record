package com.example.personal_medication_record.ui.search

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.medication.MedicationNameSuggestionList
import com.example.personal_medication_record.ui.medication.rememberMedicationNameSuggestions

// 약 이름 검색에서 표시할 자동완성 후보 수 상한
private const val SearchSuggestionLimit = 5
// 약 이름 검색의 단일 입력란을 구분하는 ID
private const val SearchFieldId = 0

// 검색 홈 위에 약 이름 입력을 띄운다. 로컬 자동완성 최대 다섯 건을 표시하고 검색어나 선택 품목코드를 상세 경로로 전달한다.
@Composable
internal fun DrugNameSearchDialog(
    // 약 이름 검색 입력란에 현재 표시할 검색어 문자열
    query: String,
    // 사용자가 검색어를 입력하거나 수정할 때 새 문자열을 전달하는 콜백
    onQueryChange: (String) -> Unit,
    // 검색 제출 또는 자동완성 항목 선택 시 (제품명, 선택된 품목기준코드)를 전달하는 콜백
    onSearch: (String, String?) -> Unit,
    // 팝업 바깥 터치나 뒤로가기로 검색 다이얼로그를 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
) {
    // 현재 입력어와 일치하는 자동완성 후보 및 조회 상태
    val suggestions = rememberMedicationNameSuggestions(limit = SearchSuggestionLimit, key = "drug_name_search")
    // 포커스된
    var focused by remember { mutableStateOf(false) }
    // 자동완성 목록을 입력란 아래에 표시할지 여부
    val showSuggestions = focused && query.isNotBlank()
    LaunchedEffect(query, showSuggestions) {
        suggestions.onQueryChanged(SearchFieldId.takeIf { showSuggestions }, query)
    }
    // 닫기
    val dismiss by rememberUpdatedState(onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        // 입력란 포커스를 이동하거나 해제하는 Compose 객체
        val focusManager = LocalFocusManager.current
        // 현재 입력을 확인하고 상위 화면에 검색이나 저장을 요청하는 동작
        val submit = { input: String, itemSeq: String? ->
            // 현재 복약 항목 또는 제품의 이름
            val name = input.trim()
            if (name.isNotEmpty()) {
                focusManager.clearFocus()
                onSearch(name, itemSeq)
            }
        }
        Box(Modifier.fillMaxSize()) {
            // 검색 팝업 뒤의 화면을 어둡게 가리는 색
            val backdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Color(0x330A1528)
            } else {
                Color(0xE60A1528)
            }
            Box(
                Modifier.matchParentSize().background(backdrop)
                    .pointerInput(Unit) { detectTapGestures(onTap = { dismiss() }) },
            )
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.weight(1f))
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                    label = { Text(stringResource(R.string.drug_name_search)) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit(query, null) }),
                )
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                    if (showSuggestions) {
                        MedicationNameSuggestionList(
                            fieldId = SearchFieldId,
                            suggestions = suggestions.state.takeIf { it.fieldId == SearchFieldId && it.query == query },
                            limit = SearchSuggestionLimit,
                        ) { medicine ->
                            submit(medicine.name, medicine.itemSeq)
                        }
                    }
                }
            }
        }
    }
}
