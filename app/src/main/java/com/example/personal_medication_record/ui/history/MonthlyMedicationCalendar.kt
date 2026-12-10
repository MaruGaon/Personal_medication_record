package com.example.personal_medication_record.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.localizedContentDescription
import com.example.personal_medication_record.ui.medication.MedicationWeekday
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

// 기록 화면에 선택 월의 날짜 칸, 상태 범례 및 월 이동을 표시한다.
@Composable
fun MonthlyMedicationCalendar(
    // 표시할 연월, 일별 복용 집계, 로딩·오류 상태를 담은 기록 화면 UI 상태
    uiState: HistoryUiState,
    // 이전/다음 달 화살표 버튼을 눌렀을 때 이동할 연월을 전달하는 콜백
    onMonthChanged: (HistoryMonth) -> Unit,
    // 캘린더 카드 외부 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
    // 일정이 있는 날짜 칸을 탭했을 때 해당 날짜 키(yyyy-MM-dd)를 전달하는 콜백
    onDateSelected: ((String) -> Unit)? = null,
) {
    // 월 제목과 그리드 날짜를 구성하는 현재 선택 연월.
    val month = uiState.displayedMonth
    // 달력 날짜를 주 단위로 나눈 목록
    val weeks = remember(month) { calendarDays(month).chunked(7) }

    val isDark = LocalAppDarkTheme.current
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = if (isDark) Color(0xFF1A1F29) else Color.White, shadowElevation = 3.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.history_calendar_title, month.month), fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    color = if (isDark) Color(0xFFF1F5F9) else Color(0xFF101E36), modifier = Modifier.weight(1f))
                Surface(color = if (isDark) Color(0xFF252B37) else Color(0xFFF0F7FF), shape = CircleShape) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonthArrow(previous = true, enabled = month.canMovePrevious,
                            onClick = { onMonthChanged(month.previous()) })
                        Text(stringResource(R.string.calendar_year_month, month.year, month.month), fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            color = if (isDark) Color(0xFFE5E7EB) else Color(0xFF172C50), modifier = Modifier.testTag("history_month"))
                        MonthArrow(previous = false, enabled = month.canMoveNext,
                            onClick = { onMonthChanged(month.next()) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                MedicationWeekday.entries.forEach { weekday ->
                    Text(stringResource(weekday.labelRes), modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                        fontSize = 14.sp, color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF536789))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                weeks.forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            // 현재 날짜 칸이나 범례가 표시하는 복용 상태.
                            val status = if (day.isCurrentMonth) {
                                uiState.dailySummaries[day.day]?.status ?: DayIntakeStatus.NO_SCHEDULE
                            } else DayIntakeStatus.NO_SCHEDULE
                            val selectDate = onDateSelected?.takeIf {
                                status != DayIntakeStatus.NO_SCHEDULE && !uiState.isLoading && uiState.loadError == null
                            }
                            CalendarDay(
                                day, status, Modifier.weight(1f),
                                onClick = selectDate?.let { select -> { select(day.dateKey) } },
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(DayIntakeStatus.COMPLETED, DayIntakeStatus.PARTIAL, DayIntakeStatus.MISSED)
                    .forEachIndexed { index, status ->
                        if (index > 0) VerticalDivider(Modifier.height(16.dp), color = if (isDark) Color(0xFF2E3747) else Color(0xFFDDE7F4))
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically) {
                            IntakeStatusIcon(status, Modifier.size(17.dp))
                            Text(stringResource(status.labelRes), fontSize = 11.sp, color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF435879))
                        }
                    }
            }
        }
    }
}

// 월별 캘린더에서 이전 또는 다음 달로 이동하는 버튼을 그린다.
@Composable
private fun MonthArrow(
    // 이전 달 화살표인지 여부(true: 왼쪽 화살표, false: 오른쪽 화살표)
    previous: Boolean,
    // 해당 방향의 월로 이동할 수 있는지 여부(비활성 시 흐리게 표시)
    enabled: Boolean,
    // 화살표 버튼을 눌렀을 때 월 이동을 실행하는 콜백
    onClick: () -> Unit,
) {
    val isDark = LocalAppDarkTheme.current
    val baseArrowColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF244773)
    IconButton(onClick = onClick, enabled = enabled,
        modifier = Modifier.size(40.dp).localizedContentDescription(if (previous) stringResource(R.string.previous_month) else stringResource(R.string.next_month))) {
        Canvas(Modifier.size(16.dp)) {
            // 스와이프나 이동 방향을 나타내는 값
            val direction = if (previous) -1 else 1
            // 달력 복용 상태 아이콘에 사용할 강조색.
            val color = baseArrowColor.copy(alpha = if (enabled) 1f else .3f)
            // 화살표 끝점 또는 현재 표시할 안내
            val tip = Offset(center.x + direction * size.width * .2f, center.y)
            drawLine(color, Offset(center.x - direction * size.width * .15f, size.height * .15f),
                tip, 2.dp.toPx(), StrokeCap.Round)
            drawLine(color, tip, Offset(center.x - direction * size.width * .15f, size.height * .85f),
                2.dp.toPx(), StrokeCap.Round)
        }
    }
}

// 한 날짜 칸을 현재 월 여부와 복용 상태에 맞게 표시한다.
@Composable
private fun CalendarDay(
    // 달력 칸에 표시할 날짜 정보(연·월·일 및 현재 월 소속 여부)
    day: HistoryCalendarDay,
    // 해당 날짜의 복용 상태(완료·일부 누락·미복용·일정 없음)
    status: DayIntakeStatus,
    // 날짜 칸 크기 및 배치에 적용할 Modifier
    modifier: Modifier = Modifier,
    // 날짜 칸을 탭했을 때 호출하는 콜백(일정이 없거나 클릭 불가 시 null)
    onClick: (() -> Unit)? = null,
) {
    val isDark = LocalAppDarkTheme.current
    // 날짜 칸의 복용 상태나 월 소속을 표시하는 배경색.
    val background = if (!day.isCurrentMonth) {
        if (isDark) Color(0xFF1F2530) else Color(0xFFF5F7FA)
    } else when (status) {
        DayIntakeStatus.COMPLETED -> if (isDark) Color(0xFF1A2D47) else Color(0xFFEAF4FF)
        DayIntakeStatus.PARTIAL -> if (isDark) Color(0xFF3B2F18) else Color(0xFFFFF6E2)
        DayIntakeStatus.MISSED -> if (isDark) Color(0xFF3B1E26) else Color(0xFFFFEEF1)
        DayIntakeStatus.NO_SCHEDULE -> if (isDark) Color(0xFF232A36) else Color(0xFFF5F7FA)
    }
    Box(modifier.aspectRatio(1f).padding(2.dp).testTag("history_day_${day.dateKey}")
        .localizedContentDescription(
            stringResource(R.string.calendar_date_status, day.year, day.month, day.day, stringResource(status.labelRes)),
            mergeDescendants = true,
        )
        .background(background, CircleShape)
        .then(if (onClick != null) Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (day.isCurrentMonth && status != DayIntakeStatus.NO_SCHEDULE) {
            Column(Modifier.fillMaxSize().padding(vertical = 2.dp).clearAndSetSemantics {},
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                Text(day.day.toString(), fontSize = 12.sp, lineHeight = 14.sp,
                    color = if (isDark) Color(0xFFF1F5F9) else Color(0xFF142340))
                IntakeStatusIcon(status, Modifier.size(16.dp), filled = status != DayIntakeStatus.MISSED)
            }
        } else {
            Text(day.day.toString(), fontSize = 13.sp,
                color = when {
                    day.isCurrentMonth && isDark -> Color(0xFF9CA3AF)
                    day.isCurrentMonth -> Color(0xFF667995)
                    isDark -> Color(0xFF4B5563)
                    else -> Color(0xFFB9C5D6)
                },
                modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

// 달력 날짜와 상태 범례의 완료·일부 누락·미복용 표시를 그린다.
@Composable
private fun IntakeStatusIcon(
    // 그려야 할 복용 상태(완료·일부 누락·미복용·일정 없음)
    status: DayIntakeStatus,
    // 아이콘 크기를 지정하는 Modifier
    modifier: Modifier = Modifier,
    // 원형 배경을 채워서 그릴지 여부(false이면 배경 없이 기호만 표시)
    filled: Boolean = true,
) {
    Canvas(modifier) {
        // 달력 복용 상태 아이콘에 사용할 강조색.
        val color = when (status) {
            DayIntakeStatus.COMPLETED -> Color(0xFF3388FF)
            DayIntakeStatus.PARTIAL -> Color(0xFFFFBD3E)
            DayIntakeStatus.MISSED -> Color(0xFFF35B70)
            DayIntakeStatus.NO_SCHEDULE -> Color(0xFFB9C5D6)
        }
        if (filled) drawCircle(color)
        // 아이콘이나 상태 기호에 쓰는 색
        val markColor = if (filled) Color.White else color
        // 완료·일부 누락·미복용 아이콘의 선 두께.
        val stroke = size.minDimension * .13f
        when (status) {
            DayIntakeStatus.COMPLETED -> {
                drawLine(markColor, Offset(size.width * .27f, size.height * .52f),
                    Offset(size.width * .44f, size.height * .69f), stroke, StrokeCap.Round)
                drawLine(markColor, Offset(size.width * .44f, size.height * .69f),
                    Offset(size.width * .75f, size.height * .33f), stroke, StrokeCap.Round)
            }
            DayIntakeStatus.PARTIAL -> drawLine(markColor, Offset(size.width * .28f, center.y),
                Offset(size.width * .72f, center.y), stroke, StrokeCap.Round)
            DayIntakeStatus.MISSED -> {
                drawLine(markColor, Offset(size.width * .3f, size.height * .3f),
                    Offset(size.width * .7f, size.height * .7f), stroke, StrokeCap.Round)
                drawLine(markColor, Offset(size.width * .7f, size.height * .3f),
                    Offset(size.width * .3f, size.height * .7f), stroke, StrokeCap.Round)
            }
            DayIntakeStatus.NO_SCHEDULE -> Unit
        }
    }
}
