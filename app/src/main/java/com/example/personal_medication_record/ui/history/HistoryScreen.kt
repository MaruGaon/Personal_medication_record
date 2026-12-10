package com.example.personal_medication_record.ui.history

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

/** 월 변경 이벤트를 호출부에 전달하고 해당 월의 조회 결과를 표시한다. */
// 기록 탭에 캘린더, 월간 현황, 약 목록과 최근 기록을 순서대로 표시한다.
@Composable
fun HistoryScreen(
    // 선택 월의 일별 집계, 약 목록, 최근 복용 기록과 로딩·오류 상태
    uiState: HistoryUiState,
    // 캘린더에서 이전/다음 달 버튼으로 표시 월을 변경할 때 호출하는 콜백
    onMonthChanged: (HistoryMonth) -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 월별 기록·약 목록·최근 기록 조회 실패 시 재조회를 요청하는 콜백
    onRetry: () -> Unit = {},
    // 최근 복용 목록에서 특정 기록을 탭했을 때 홈의 해당 약 카드로 이동하기 위해 전달하는 콜백
    onRecordSelected: (HistoryIntakeItem) -> Unit = {},
    // 캘린더에서 일정이 있는 날짜를 탭했을 때 날짜 키(yyyy-MM-dd)를 전달하는 콜백
    onDateSelected: ((String) -> Unit)? = null,
) {
    val isDark = LocalAppDarkTheme.current
    val backgroundColors = if (isDark) listOf(Color(0xFF0E1117), Color(0xFF0E1117)) else listOf(Color(0xFFF0F8FF), Color(0xFFF7F9FC))
    val mutedColor = if (isDark) Color(0xFF9CA3AF) else Color(0xFF62718C)
    Column(
        modifier = modifier.fillMaxSize().testTag("history_screen")
            .background(Brush.verticalGradient(backgroundColors))
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HistoryHeader(uiState.displayedMonth)
        MonthlyMedicationCalendar(uiState, onMonthChanged, onDateSelected = onDateSelected)
        when {
            uiState.isLoading -> Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.history_loading), modifier = Modifier.testTag("history_loading"))
            }
            uiState.loadError != null -> Column {
                Text(uiState.loadError, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("history_load_error"))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            uiState.dailySummaries.isEmpty() -> Text(stringResource(R.string.history_empty_month),
                color = mutedColor, modifier = Modifier.testTag("history_empty"))
        }
        Text(stringResource(R.string.history_status_explanation),
            color = mutedColor, fontSize = 12.sp)
        if (!uiState.isLoading && (uiState.loadError == null || uiState.dailySummaries.isNotEmpty())) {
            MonthlyMedicationOverviewCard(uiState)
        }
        HistoryMedicationSection(uiState.medicationLists, onRetry = onRetry)
        RecentMedicationRecords(uiState, onRetry = onRetry, onRecordSelected = onRecordSelected)
    }
}

// 기록 화면의 제목·설명·약 일러스트를 그린다.
@Composable
private fun HistoryHeader(
    // 이번 달 또는 지정 연월 안내 문구를 결정할 현재 표시 연월
    month: HistoryMonth,
) {
    val isDark = LocalAppDarkTheme.current
    val glowColor = if (isDark) Color(0xFF1D3557) else Color(0xFFD7EEFF)
    Box(Modifier.fillMaxWidth().heightIn(min = 124.dp)) {
        Box(Modifier.align(Alignment.TopEnd).size(128.dp).background(
            Brush.radialGradient(listOf(glowColor, glowColor.copy(alpha = 0f))), CircleShape))
        Image(
            painter = painterResource(R.drawable.history_header_medicine),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.align(Alignment.TopEnd).size(116.dp),
        )
        Column(Modifier.padding(top = 14.dp, end = 110.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.history_title), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold,
                color = if (isDark) Color(0xFFF1F5F9) else Color(0xFF101E36))
            Text(if (month == HistoryMonth.current()) stringResource(R.string.history_current_month_help) else stringResource(R.string.history_month_help, month.year, month.month), fontSize = 14.sp, lineHeight = 21.sp,
                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF62718C))
        }
    }
}

// Android Studio에서 복용 상태가 포함된 기록 화면을 미리 보여 준다.
@Preview(name = "월별 복약 기록", showBackground = true, widthDp = 393, heightDp = 700)
@Composable
private fun HistoryScreenPreview() {
    // 화면 재구성 중에도 기억할 UI 상태
    var state by remember { mutableStateOf(HistoryUiState(HistoryMonth(2024, 8))) }
    MaterialTheme {
        HistoryScreen(state, onMonthChanged = { state = HistoryUiState(it) })
    }
}

// 일정과 복용 기록이 없는 기록 화면을 미리 보여 준다.
@Preview(name = "기록 없음 - 작은 화면", showBackground = true, widthDp = 320, heightDp = 640)
@Composable
private fun EmptyHistoryScreenPreview() {
    MaterialTheme { HistoryScreen(HistoryUiState(HistoryMonth(2024, 2)), {}) }
}

// 일요일이 첫 열인 기록 캘린더 구성을 미리 보여 준다.
@Preview(name = "일요일부터 시작하는 캘린더", showBackground = true, widthDp = 393, heightDp = 700)
@Composable
private fun SundayFirstHistoryPreview() {
    MaterialTheme { HistoryScreen(HistoryUiState(HistoryMonth(2026, 11)), {}) }
}
