package com.example.personal_medication_record.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.home.components.DateSelectorItem
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// 홈 날짜 라벨을 눌렀을 때 현재 선택일로 달력 팝업을 열고 확인한 날짜를 전달한다.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeDatePickerDialog(
    // 달력 팝업을 열 때 기본 선택 상태로 표시할 날짜 키(yyyy-MM-dd)
    selectedDateKey: String,
    // 사용자가 날짜를 선택하고 확인 버튼을 눌렀을 때 선택된 날짜 항목을 전달하는 콜백
    onDatePicked: (DateSelectorItem) -> Unit,
    // 팝업 바깥 터치나 취소 버튼으로 달력을 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
) {
    // 초기 밀리초
    val initialMillis = remember(selectedDateKey) {
        // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        // 현재 읽거나 처리 중인 위치
        val position = ParsePosition(0)
        // 현재 선택 날짜의 키를 UTC로 해석한 결과.
        val parsed = format.parse(selectedDateKey, position)
        require(parsed != null && position.index == selectedDateKey.length)
        parsed.time
    }
    // 초기 연도
    val initialYear = remember(initialMillis) {
        Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply { timeInMillis = initialMillis }.get(Calendar.YEAR)
    }
    // Material DatePicker의 선택일과 표시 범위를 저장하는 상태.
    val picker = rememberDatePickerState(initialSelectedDateMillis = initialMillis,
        yearRange = minOf(1900, initialYear)..maxOf(2100, initialYear))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null,
                onClick = { picker.selectedDateMillis?.let { onDatePicked(dateSelectorItem(it)) } },
                modifier = Modifier.testTag("home_date_picker_confirm")) { Text(stringResource(R.string.go_to_date)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state = picker, modifier = Modifier.testTag("home_date_picker"),
            title = { Text(stringResource(R.string.choose_date), modifier = Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

/** Material DatePicker의 UTC 자정을 날짜 문자열로 옮긴다. 기기 시차로 전날/다음날이 되지 않게 한다. */
// Material 달력의 UTC 밀리초를 홈과 Room이 공유하는 날짜 키로 바꾼다.
private fun dateSelectorItem(
    // Material DatePicker에서 선택한 날짜의 UTC 자정 시각(밀리초)
    utcMillis: Long,
): DateSelectorItem {
    // 기기 시간대 변경으로 날짜가 하루 어긋나지 않도록 적용하는 UTC 기준.
    val utc = TimeZone.getTimeZone("UTC")
    // Material 달력에서 선택한 날의 UTC 자정.
    val day = Date(utcMillis)
    // 조회 결과나 화면 항목을 다시 찾을 때 사용하는 키
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = utc }
    // 달력에서 고른 날짜의 요일을 홈 표시 형식으로 바꾸는 포맷터.
    val weekday = SimpleDateFormat("E", Locale.KOREAN).apply { timeZone = utc }
    // 달력에서 선택한 UTC 날짜의 일자 값을 읽는 객체.
    val calendar = Calendar.getInstance(utc, Locale.ROOT).apply { timeInMillis = utcMillis }
    return DateSelectorItem(key.format(day), weekday.format(day), calendar.get(Calendar.DAY_OF_MONTH))
}

// Android Studio에서 날짜 이동 팝업을 확인한다.
@Preview(name = "홈 · 원하는 날짜 선택", showBackground = true, widthDp = 393, heightDp = 740)
@Composable
private fun HomeDatePickerPreview() {
    MaterialTheme { HomeDatePickerDialog("2026-11-01", {}, {}) }
}
