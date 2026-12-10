package com.example.personal_medication_record.ui.home.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.localizedContentDescription
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** UI에 표시할 날짜. dateKey에는 서로 다른 날짜를 구분하는 고유 값(예: 2024-08-01)을 사용한다. */
data class DateSelectorItem(
    // DB 조회와 화면 날짜 선택에 쓰는 YYYY-MM-DD 키
    val dateKey: String,
    // 날짜 줄에서 표시할 요일
    val dayOfWeek: String,
    // 현재 월에서 며칠인지 나타내는 일자 번호
    val dayOfMonth: Int,
)

/** 같은 날짜가 선택된 상태에서도 해당 위치로 다시 이동하기 위한 일회성 요청. */
data class DateSelectorScrollRequest(/* DB 조회와 화면 날짜 선택에 쓰는 YYYY-MM-DD 키 */ val dateKey: String, /* 요청 식별자 */ val requestId: Int)

/**
 * 좌우로 스크롤하는 날짜 선택 UI. 선택 상태는 호출부에서 관리한다.
 * 날짜를 누르면 onDateSelected가 호출되며, 전달받은 selectedDateKey에 따라 선택 표시가 바뀐다.
 */
// 홈 날짜를 좌우로 스크롤하고 선택일을 강조한다. 상위 화면이 지정한 날짜로 스크롤하는 요청도 처리한다.
@Composable
fun DateSelector(
    // 가로 날짜 줄에 순서대로 표시할 날짜 항목 목록
    dates: List<DateSelectorItem>,
    // 현재 선택된 날짜를 강조 표시하기 위한 날짜 키(yyyy-MM-dd)
    selectedDateKey: String,
    // 사용자가 날짜 항목을 탭했을 때 선택된 날짜를 전달하는 콜백
    onDateSelected: (DateSelectorItem) -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 특정 날짜 위치로 자동 스크롤하기 위한 일회성 스크롤 요청
    scrollRequest: DateSelectorScrollRequest? = null,
    // 자동 스크롤 요청 처리가 완료되었음을 상위에 알리는 콜백
    onScrollRequestHandled: (DateSelectorScrollRequest) -> Unit = {},
    // 오늘 날짜 테두리 강조를 표시하기 위한 기기 기준 오늘 날짜 키(yyyy-MM-dd)
    todayDateKey: String? = null,
) {
    // 초기 선택한 인덱스
    val initialSelectedIndex = dates.indexOfFirst { it.dateKey == selectedDateKey }
        .coerceAtLeast(0)
    // 목록 상태
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialSelectedIndex,
    )
    // 첫 약 등록·삭제 등으로 날짜 줄의 시작 경계가 바뀌었을 때 저장된 옛 인덱스 복원으로 선택 날짜가 이탈하지 않도록 추적한다.
    var savedStartKey by rememberSaveable { mutableStateOf(dates.firstOrNull()?.dateKey) }
    LaunchedEffect(dates, selectedDateKey) {
        val startKey = dates.firstOrNull()?.dateKey
        if (savedStartKey != startKey) {
            savedStartKey = startKey
            if (scrollRequest == null) {
                val targetIndex = dates.indexOfFirst { it.dateKey == selectedDateKey }
                if (targetIndex >= 0) listState.scrollToItem(targetIndex)
            }
        }
    }
    // 처리된 이벤트를 상위 호출부에 알리는 콜백
    val onHandled by rememberUpdatedState(onScrollRequestHandled)
    LaunchedEffect(scrollRequest, dates) {
        // 선택 날짜를 가로 목록 중앙으로 이동시키는 일회성 요청.
        val request = scrollRequest ?: return@LaunchedEffect
        // 스크롤 요청 날짜가 LazyRow에서 차지하는 위치.
        val index = dates.indexOfFirst { it.dateKey == request.dateKey }
        if (index < 0) return@LaunchedEffect
        listState.animateScrollToItem(index)
        // 목록 갱신으로 취소되지 않고 스크롤이 정상 완료된 경우에만 요청을 소비한다.
        onHandled(request)
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 일반적인 화면 너비에서는 다섯 날짜를 표시하고, 좁은 화면에서는 터치 영역을 보장한다.
        val itemWidth = (this.maxWidth / 5).coerceAtLeast(64.dp)
        // 양끝 날짜도 가운데에 놓을 수 있도록 빈 공간만 확보한다. 미래 날짜를 합성하지 않는다.
        val sidePadding = ((this.maxWidth - itemWidth) / 2).coerceAtLeast(0.dp)

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = sidePadding),
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            items(items = dates, key = { it.dateKey }) { date ->
                DateItem(
                    date = date,
                    selected = date.dateKey == selectedDateKey,
                    isToday = date.dateKey == todayDateKey,
                    onClick = { onDateSelected(date) },
                    modifier = Modifier.width(itemWidth),
                )
            }
        }
    }
}

// 날짜 줄의 한 항목에 요일·날짜·선택 상태와 탭 동작을 연결한다.
@Composable
private fun DateItem(
    // 이 항목에 표시할 날짜 정보(날짜 키, 요일, 일자)
    date: DateSelectorItem,
    // 현재 선택된 날짜인지 여부
    selected: Boolean,
    // 기기 기준 오늘 날짜인지 여부
    isToday: Boolean,
    // 날짜 항목을 탭했을 때 호출하는 콜백
    onClick: () -> Unit,
    // 항목 너비 등 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    // 홈에서 선택된 날짜의 글자와 원형 배경에 쓰는 강조색.
    val blue = if (isDark) Color(0xFF5CA4FF) else Color(0xFF2F80ED)
    val todayOutline = isToday && !selected
    // 배경 색상
    val backgroundColor by animateColorAsState(
        targetValue = when {
            selected -> Color(0xFF2F80ED)
            todayOutline -> Color.Transparent
            isDark -> Color(0xFF1F2633)
            else -> Color(0xFFF3F5F8)
        },
        label = "dateBackground",
    )
    // 날짜나 횟수 숫자를 표시하는 글자색
    val numberColor by animateColorAsState(
        targetValue = when {
            selected -> Color.White
            isDark -> Color(0xFFE5E7EB)
            else -> Color(0xFF3E4A5B)
        },
        label = "dateNumber",
    )

    Column(
        modifier = modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .localizedContentDescription(
                stringResource(
                    if (isToday) R.string.date_selector_today_description else R.string.date_selector_description,
                    date.dateKey,
                    date.dayOfWeek,
                ),
                mergeDescendants = true,
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = date.dayOfWeek,
            color = when {
                selected -> blue
                isToday -> Color(0xFF469DCD)
                isDark -> Color(0xFF9CA3AF)
                else -> Color(0xFF536074)
            },
            fontSize = 16.sp,
            fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(backgroundColor, CircleShape)
                .then(if (todayOutline) Modifier.border(1.5.dp, Color(0xFF70C1EB), CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                color = numberColor,
                fontSize = 22.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

// 일반 너비의 홈 날짜 줄을 미리 보여 준다.
@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360)
@Composable
private fun DateSelectorPreview() {
    // 가로 날짜 선택 컴포넌트의 샘플 날짜 항목.
    val dates = remember { previewDates() }
    // 사용자가 선택한 날짜의 DB 조회 키
    var selectedDateKey by remember { mutableStateOf("2024-08-02") }

    MaterialTheme {
        DateSelector(
            dates = dates,
            selectedDateKey = selectedDateKey,
            todayDateKey = "2024-08-01",
            onDateSelected = { selectedDateKey = it.dateKey },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        )
    }
}

// 가장 끝 날짜도 중앙에 배치되는 날짜 줄을 미리 보여 준다.
@Preview(name = "이전 2일 · 마지막 날짜 중앙", showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 393)
@Composable
private fun LastDateCenteredPreview() {
    MaterialTheme {
        DateSelector(
            dates = remember { previewDates().drop(1).take(3) },
            selectedDateKey = "2024-08-01",
            onDateSelected = {},
        )
    }
}

// 월이 바뀌는 날짜와 선택 동작을 확인하기 위한 Preview 전용 데이터.
// 날짜 선택 프리뷰에서 공통으로 사용할 요일·날짜 목록을 만든다.
private fun previewDates(): List<DateSelectorItem> {
    // 날짜 줄 프리뷰의 날짜를 계산하는 달력.
    val calendar = Calendar.getInstance().apply {
        clear()
        set(2024, Calendar.JULY, 29)
    }
    // 조회·저장에 쓰는 키 형식
    val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    // 요일 형식
    val weekdayFormat = SimpleDateFormat("E", Locale.KOREAN)

    return List(21) {
        DateSelectorItem(
            dateKey = keyFormat.format(calendar.time),
            dayOfWeek = weekdayFormat.format(calendar.time),
            dayOfMonth = calendar.get(Calendar.DAY_OF_MONTH),
        ).also { calendar.add(Calendar.DAY_OF_MONTH, 1) }
    }
}
