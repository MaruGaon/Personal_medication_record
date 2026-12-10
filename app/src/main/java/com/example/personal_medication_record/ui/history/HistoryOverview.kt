package com.example.personal_medication_record.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

// 복용 완료 파란색
private val CompletedBlue = Color(0xFF3388FF)
// 일부 누락 상태를 표시할 때 쓰는 노란색
private val PartialYellow = Color(0xFFFFBD3E)
// 미복용 빨간색
private val MissedRed = Color(0xFFF26881)
// 복약 현황의 제목이나 주요 수치에 쓰는 글자색
private val HeadingColor: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFFF1F5F9) else Color(0xFF101E36)
// 보조 문구 색상
private val CaptionColor: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF9CA3AF) else Color(0xFF62718C)
// 기록 카드 표면색
private val HistoryCardSurface: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF1A1F29) else Color.White

// 기록 탭에서 선택한 달의 복용률, 상태별 일수와 분포를 표시한다.
@Composable
internal fun MonthlyMedicationOverviewCard(
    // 선택된 연월과 날짜별 복용 집계 정보를 담은 기록 화면 UI 상태
    uiState: HistoryUiState,
    // 카드 외부 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    // 월간 현황의 제목과 기간을 정하는 선택 연월.
    val month = uiState.displayedMonth
    // 선택 월의 복용률, 완료·일부 누락·미복용 일수 집계.
    val overview = uiState.monthlyOverview()
    // 현재 월 여부
    val isCurrentMonth = month == HistoryMonth.current()
    Surface(modifier.fillMaxWidth().testTag("history_monthly_overview"),
        shape = RoundedCornerShape(24.dp), color = HistoryCardSurface, shadowElevation = 2.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(if (isCurrentMonth) stringResource(R.string.history_current_month) else stringResource(R.string.history_month, month.year, month.month),
                    color = HeadingColor, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.history_month_range, month.year, month.month, month.month, month.daysInMonth),
                    color = CaptionColor, fontSize = 12.sp)
            }
            val isDark = LocalAppDarkTheme.current
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Surface(Modifier.weight(1f).heightIn(min = 116.dp),
                    color = if (isDark) Color(0xFF1A2940) else Color(0xFFEDF5FF),
                    shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                        AdherenceRing(overview.adherencePercent)
                        Text(stringResource(R.string.adherence_rate),
                            color = if (isDark) Color(0xFF93C5FD) else Color(0xFF244773),
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                OverviewDayMetric(stringResource(R.string.taken), overview.completedDays, true, Modifier.weight(1f))
                OverviewDayMetric(stringResource(R.string.missed), overview.missedDays, false, Modifier.weight(1f))
            }
            Text(stringResource(R.string.adherence_count, overview.scheduledDoses, overview.takenDoses),
                color = CaptionColor, fontSize = 12.sp, modifier = Modifier.testTag("history_monthly_dose_counts"))
            Row(Modifier.fillMaxWidth().height(11.dp).clip(RoundedCornerShape(6.dp))
                .background(if (isDark) Color(0xFF252B37) else Color(0xFFEDF1F7))) {
                if (overview.completedDays > 0) Spacer(Modifier.weight(overview.completedDays.toFloat()).fillMaxHeight().background(CompletedBlue))
                if (overview.partialDays > 0) Spacer(Modifier.weight(overview.partialDays.toFloat()).fillMaxHeight().background(PartialYellow))
                if (overview.missedDays > 0) Spacer(Modifier.weight(overview.missedDays.toFloat()).fillMaxHeight().background(MissedRed))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OverviewLegend(stringResource(R.string.taken), overview.completedDays, CompletedBlue, Modifier.weight(1f))
                OverviewLegend(stringResource(R.string.partial), overview.partialDays, PartialYellow, Modifier.weight(1f))
                OverviewLegend(stringResource(R.string.missed), overview.missedDays, MissedRed, Modifier.weight(1f))
            }
            if (overview.recordedDays == 0) Text(stringResource(R.string.history_empty_overview), fontSize = 12.sp, color = CaptionColor)
        }
    }
}

// 월간 현황에서 완료 또는 미복용 일수를 카드로 그린다.
@Composable
private fun OverviewDayMetric(
    // 카드에 표시할 상태 라벨(예: 복용 완료, 미복용)
    label: String,
    // 해당 상태에 해당하는 월간 일수
    count: Int,
    // 완료 지표 카드인지 여부(true: 완료 색상·체크 아이콘, false: 미복용 색상·X 아이콘)
    completed: Boolean,
    // 카드 너비 등 레이아웃을 지정하는 Modifier
    modifier: Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    // 완료 또는 미복용 상태의 카드와 배지 강조색.
    val color = if (completed) Color(0xFF17AA95) else Color(0xFFEF526D)
    val cardBg = when {
        completed && isDark -> Color(0xFF14302A)
        completed -> Color(0xFFEAF9F5)
        isDark -> Color(0xFF3A1D24)
        else -> Color(0xFFFFEFF2)
    }
    Surface(modifier.heightIn(min = 116.dp), color = cardBg,
        shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            RecordStatusMark(completed, color, Modifier.size(30.dp))
            Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.day_count, count), color = HeadingColor, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// 월간 복용률을 원형 진행률과 퍼센트로 표시한다.
@Composable
private fun AdherenceRing(
    // 원형 진행률과 중앙 텍스트로 표시할 월간 복용률(0~100%)
    percent: Int,
) {
    val trackColor = if (LocalAppDarkTheme.current) Color(0xFF283A52) else Color(0xFFD6E7FF)
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().padding(4.dp)) {
            // 원형 복용률 그래프를 그릴 선 두께와 끝 모양.
            val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
            drawArc(trackColor, 0f, 360f, false, style = stroke)
            if (percent > 0) drawArc(CompletedBlue, -90f, percent * 3.6f, false, style = stroke)
        }
        Text(stringResource(R.string.percent, percent), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = HeadingColor)
    }
}

// 월간 상태 분포 막대에 대응하는 범례와 일수를 표시한다.
@Composable
private fun OverviewLegend(
    // 범례 항목의 상태 이름(예: 복용 완료, 일부 누락, 미복용)
    label: String,
    // 해당 상태에 속하는 일수
    count: Int,
    // 상태 분포 막대와 대응되는 범례 원형 색상
    color: Color,
    // 범례 열 너비 등 레이아웃을 지정하는 Modifier
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(Modifier.size(7.dp)) { drawCircle(color) }
            Text(label, fontSize = 10.sp, color = CaptionColor)
        }
        Text(stringResource(R.string.day_count, count), fontSize = 12.sp, color = HeadingColor, fontWeight = FontWeight.Medium)
    }
}

// 현재 복용 약을 먼저 보여 주고 과거 목록은 펼쳤을 때 표시한다.
@Composable
internal fun HistoryMedicationSection(
    // 현재 복용 중·이전 복용 약 이름 목록과 로딩·오류 상태
    lists: HistoryMedicationLists,
    // 약 이름 목록 조회 실패 시 '다시 시도' 버튼을 눌렀을 때 재조회를 요청하는 콜백
    onRetry: () -> Unit,
) {
    var previousExpanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = HistoryCardSurface,
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.history_current_medications),
                color = HeadingColor,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            if (lists.isLoading) {
                Text(stringResource(R.string.history_loading), color = CaptionColor, fontSize = 13.sp)
            }
            lists.loadError?.let { error ->
                Text(error, color = MissedRed, fontSize = 13.sp)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            if (!lists.isLoading && lists.loadError == null && lists.current.isEmpty()) {
                Text(stringResource(R.string.history_current_medications_empty), color = CaptionColor, fontSize = 13.sp)
            }
            MedicationNameRows(lists.current)
            val isDark = LocalAppDarkTheme.current
            Surface(
                onClick = { previousExpanded = !previousExpanded },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = if (isDark) Color(0xFF252B37) else Color(0xFFF0F7FF),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.history_previous_medications),
                        modifier = Modifier.weight(1f),
                        color = HeadingColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        stringResource(if (previousExpanded) R.string.history_previous_collapse else R.string.history_previous_expand),
                        color = CompletedBlue,
                        fontSize = 12.sp,
                    )
                }
            }
            if (previousExpanded) {
                if (!lists.isLoading && lists.loadError == null && lists.previous.isEmpty()) {
                    Text(stringResource(R.string.history_previous_medications_empty), color = CaptionColor, fontSize = 13.sp)
                }
                MedicationNameRows(lists.previous)
            }
        }
    }
}

@Composable
private fun MedicationNameRows(
    // 세로 목록 행으로 표시할 약 이름 목록
    names: List<String>,
) {
    if (names.isEmpty()) return
    val rowBg = if (LocalAppDarkTheme.current) Color(0xFF222834) else Color(0xFFF7FAFE)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEach { name ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(rowBg).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(6.dp).background(CompletedBlue, CircleShape))
                Text(name, color = HeadingColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

// 기록 탭의 최근 완료 목록과 로딩·오류 상태를 그린다.
@Composable
internal fun RecentMedicationRecords(
    // 최근 복용 기록 목록과 로딩·오류 상태를 포함한 기록 화면 UI 상태
    uiState: HistoryUiState,
    // 섹션 카드 외부 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
    // 최근 기록 조회 실패 시 '다시 시도' 버튼을 눌렀을 때 호출하는 콜백
    onRetry: () -> Unit = {},
    // 최근 복용 기록 한 행을 탭했을 때 선택된 기록 항목을 전달하는 콜백
    onRecordSelected: (HistoryIntakeItem) -> Unit = {},
) {
    Surface(modifier.fillMaxWidth().testTag("history_recent_records"),
        shape = RoundedCornerShape(24.dp), color = HistoryCardSurface, shadowElevation = 2.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.recent_intakes), modifier = Modifier.weight(1f),
                    color = HeadingColor, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.recent_intake_limit), fontSize = 12.sp, color = CompletedBlue)
            }
            Text(stringResource(R.string.recent_intake_order), fontSize = 11.sp, color = CaptionColor)
            if (uiState.isLoadingRecent) Text(stringResource(R.string.recent_intakes_loading), fontSize = 13.sp, color = CaptionColor)
            uiState.recentLoadError?.let { error ->
                Text(error, fontSize = 13.sp, color = MissedRed)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            if (!uiState.isLoadingRecent && uiState.recentLoadError == null && uiState.recentIntakes.isEmpty()) {
                Text(stringResource(R.string.recent_intakes_empty), fontSize = 13.sp, color = CaptionColor,
                    modifier = Modifier.padding(vertical = 10.dp))
            }
            uiState.recentIntakes.forEach { record -> RecentMedicationRow(record) { onRecordSelected(record) } }
        }
    }
}

// 최근 기록 한 줄에 날짜와 실제 복용 시각을 표시하고 선택 이벤트를 보낸다.
@Composable
private fun RecentMedicationRow(
    // 한 행에 표시할 최근 복용 회차 정보(날짜, 약 이름, 예정·복용 시각, 용량 등)
    record: HistoryIntakeItem,
    // 행을 탭했을 때 해당 날짜의 홈 복약 카드로 이동하기 위해 호출하는 콜백
    onClick: () -> Unit,
) {
    val isDark = LocalAppDarkTheme.current
    // 완료 또는 미복용 상태의 카드와 배지 강조색.
    val color = if (record.isTaken) CompletedBlue else MissedRed
    // 최근 복용 기록의 상태 배지와 약 아이콘에 적용할 배경색.
    val background = when {
        record.isTaken && isDark -> Color(0xFF1A2D47)
        record.isTaken -> Color(0xFFEAF4FF)
        isDark -> Color(0xFF3B1E26)
        else -> Color(0xFFFFEFF2)
    }
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag("history_record_${record.id}"),
        color = if (isDark) Color(0xFF222834) else Color(0xFFFBFDFF), shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Color(0xFF2E3747) else Color(0xFFEEF3FA))) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(record.dateLabel, Modifier.width(43.dp), fontSize = 11.sp, lineHeight = 17.sp,
                color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF33496B), fontWeight = FontWeight.Medium)
            Canvas(Modifier.size(30.dp).background(background, RoundedCornerShape(9.dp))) {
                rotate(40f) {
                    drawLine(Color(0xFFDEE6F1), Offset(center.x, size.height * .24f), Offset(center.x, size.height * .76f),
                        size.width * .36f, StrokeCap.Round)
                    drawLine(Color.White, Offset(center.x, size.height * .28f), Offset(center.x, size.height * .73f),
                        size.width * .32f, StrokeCap.Round)
                    drawLine(color, Offset(center.x, size.height * .24f), Offset(center.x, size.height * .47f),
                        size.width * .32f, StrokeCap.Round)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(record.timeLabel, fontSize = 10.sp, color = CaptionColor)
                Text(record.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = HeadingColor,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (record.isTaken) record.takenTimeLabel?.let { time ->
                    Text(stringResource(R.string.taken_at, time), fontSize = 11.sp, lineHeight = 16.sp,
                        color = CompletedBlue, fontWeight = FontWeight.Medium)
                }
                if (record.doseLabel.isNotBlank()) Text(record.doseLabel, fontSize = 10.sp, color = CaptionColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.clip(RoundedCornerShape(20.dp)).background(background).padding(horizontal = 7.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RecordStatusMark(record.isTaken, color, Modifier.size(14.dp))
                Text(if (record.isTaken) stringResource(R.string.taken) else stringResource(R.string.missed), color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// 최근 기록과 월간 상태 카드의 완료 또는 미복용 아이콘을 그린다.
@Composable
private fun RecordStatusMark(
    // 완료 상태인지 여부(true: 체크 기호, false: X 기호)
    completed: Boolean,
    // 아이콘 원형 배경에 사용할 상태 강조색
    color: Color,
    // 아이콘 크기 등 레이아웃을 지정하는 Modifier
    modifier: Modifier,
) {
    Canvas(modifier) {
        drawCircle(color)
        // 원형 복용률 그래프를 그릴 선 두께와 끝 모양.
        val stroke = size.minDimension * .12f
        if (completed) {
            drawLine(Color.White, Offset(size.width * .25f, size.height * .5f),
                Offset(size.width * .43f, size.height * .68f), stroke, StrokeCap.Round)
            drawLine(Color.White, Offset(size.width * .43f, size.height * .68f),
                Offset(size.width * .76f, size.height * .32f), stroke, StrokeCap.Round)
        } else {
            drawLine(Color.White, Offset(size.width * .32f, size.height * .32f),
                Offset(size.width * .68f, size.height * .68f), stroke, StrokeCap.Round)
            drawLine(Color.White, Offset(size.width * .68f, size.height * .32f),
                Offset(size.width * .32f, size.height * .68f), stroke, StrokeCap.Round)
        }
    }
}
