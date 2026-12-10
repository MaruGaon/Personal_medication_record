package com.example.personal_medication_record.ui.home.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.home.MedicationUiItem
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

// 삭제 확인 팝업을 띄우기 위해 필요한 최소 오른쪽 스와이프 비율(카드 너비의 75%)
private const val DeleteSwipeThreshold = 0.75f

// 홈에 약 회차 한 개를 표시한다. 탭으로 복용 상태 변경, 길게 눌러 상세, 오른쪽 밀기로 삭제 확인을 연결한다.
@Composable
internal fun MedicationCard(
    // 카드에 표시할 복약 회차 정보(예정 시각, 약 이름, 용량/종류, 남은 일수, 복용 여부 등)
    medication: MedicationUiItem,
    // 카드를 길게 눌렀을 때 복약 상세 팝업을 여는 콜백
    onLongClick: () -> Unit,
    // 오른쪽 스와이프 시 삭제 확인 팝업을 여는 콜백(과거 날짜·보관 약이면 null로 스와이프 비활성화)
    onSwipeDelete: (() -> Unit)?,
    // 카드 외부 레이아웃 및 목록 이동 애니메이션(animateItem 등)을 적용할 Modifier
    modifier: Modifier = Modifier,
    // 카드를 탭했을 때 복용 완료(true)/미복용(false) 전환을 요청하는 콜백(오늘 활성 약만 전달)
    onTakenChanged: ((Boolean) -> Unit)? = null,
    // 현재 DB에 복용 상태를 저장 중이라 중복 탭을 막고 '저장 중…'을 표시할지 여부
    isChangingStatus: Boolean = false,
) {
    val isDark = LocalAppDarkTheme.current
    // 상태 색상
    val statusColor = when {
        medication.isTaken && isDark -> Color(0xFF34D399)
        medication.isTaken -> Color(0xFF00A24F)
        isDark -> Color(0xFFF87171)
        else -> Color(0xFFEE3E43)
    }
    // 상태 배경
    val statusBackground = when {
        medication.isTaken && isDark -> Color(0xFF163628)
        medication.isTaken -> Color(0xFFDFF7EA)
        isDark -> Color(0xFF3B1D22)
        else -> Color(0xFFFFE9EA)
    }
    // 접근성 메뉴의 약 삭제 버튼에 제공할 설명
    val deleteActionLabel = stringResource(R.string.delete_medication)
    // 최신 삭제 콜백을 유지해 rememberSaveable 기반 스와이프 상태가 오래된 람다를 잡지 않도록 한다.
    val currentOnSwipeDelete by rememberUpdatedState(onSwipeDelete)
    if (onSwipeDelete == null) {
        MedicationCardSurface(
            medication = medication,
            statusColor = statusColor,
            statusBackground = statusBackground,
            onLongClick = onLongClick,
            onTakenChanged = onTakenChanged,
            isChangingStatus = isChangingStatus,
            modifier = modifier,
        )
        return
    }
    // 카드 가로 너비(px). 빠른 플링에서도 실제로 75% 이상 당겼는지 검증할 때 사용한다.
    var cardWidthPx by remember { mutableFloatStateOf(0f) }
    // confirmValueChange 내부에서 현재 이동 거리(offset)를 읽기 위한 스와이프 상태 참조
    var swipeStateRef by remember { mutableStateOf<SwipeToDismissBoxState?>(null) }
    // 스와이프 상태
    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                val offset = runCatching { swipeStateRef?.requireOffset() ?: 0f }.getOrDefault(0f)
                val reachedThreshold = cardWidthPx > 0f && offset >= cardWidthPx * DeleteSwipeThreshold
                if (reachedThreshold) currentOnSwipeDelete?.invoke()
            }
            // 확인 팝업만 열고 카드는 원위치로 되돌린다. 실제 삭제는 확인 후 실행한다.
            false
        },
        positionalThreshold = { distance -> distance * DeleteSwipeThreshold },
    ).also { swipeStateRef = it }
    SwipeToDismissBox(
        state = swipeState,
        modifier = modifier.fillMaxWidth().onSizeChanged { cardWidthPx = it.width.toFloat() }.semantics {
            currentOnSwipeDelete?.let { delete ->
                customActions = listOf(CustomAccessibilityAction(deleteActionLabel) { delete(); true })
            }
        },
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(Color(0xFFFFE9EA))
                .padding(horizontal = 24.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.delete), color = Color(0xFFEE3E43), fontWeight = FontWeight.Bold)
            }
        },
    ) {
        MedicationCardSurface(
            medication = medication,
            statusColor = statusColor,
            statusBackground = statusBackground,
            onLongClick = onLongClick,
            onTakenChanged = onTakenChanged,
            isChangingStatus = isChangingStatus,
        )
    }
}

// 스와이프 삭제 래퍼와 분리된 약 회차 카드 본문. 과거 날짜나 보관 약에서는 스와이프 없이 직접 렌더링한다.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MedicationCardSurface(
    // 카드 본문에 표시할 복약 회차 정보
    medication: MedicationUiItem,
    // 복용 완료·미복용 상태에 따른 텍스트 및 아이콘 강조색
    statusColor: Color,
    // 복용 상태에 따른 아이콘 원형·배지 배경색
    statusBackground: Color,
    // 카드를 길게 눌렀을 때 복약 상세 팝업을 여는 콜백
    onLongClick: () -> Unit,
    // 카드를 탭했을 때 변경할 복용 완료 여부를 전달하는 콜백(변경 불가 시 null)
    onTakenChanged: ((Boolean) -> Unit)?,
    // 복용 상태 저장 중이라 클릭을 비활성화하고 저장 중 문구를 표시할지 여부
    isChangingStatus: Boolean,
    // 카드 외부 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    val cardColor = when {
        medication.isTaken && isDark -> Color(0xFF12261C)
        medication.isTaken -> Color(0xFFF1FBF5)
        isDark -> Color(0xFF1A1F29)
        else -> Color.White
    }
    val timeTextColor = if (isDark) Color(0xFF9CA3AF) else Color(0xFF455164)
    val titleTextColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF101827)
    val subTextColor = if (isDark) Color(0xFFA0AEC0) else Color(0xFF647084)
    Surface(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .combinedClickable(
                enabled = !isChangingStatus,
                role = Role.Button,
                onClickLabel = if (onTakenChanged != null) {
                    stringResource(if (medication.isTaken) R.string.mark_missed else R.string.mark_taken)
                } else null,
                onLongClickLabel = stringResource(R.string.home_details_open),
                onClick = { onTakenChanged?.invoke(!medication.isTaken) },
                onLongClick = onLongClick,
            ),
        color = cardColor,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(60.dp).background(statusBackground, CircleShape), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.home_medication_capsule_v1),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(48.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(medication.timeLabel, color = timeTextColor, fontSize = 15.sp)
                Text(medication.name, color = titleTextColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = subTextColor, fontSize = 14.sp)) {
                        append(medication.doseLabel)
                    }
                    medication.remainingPeriodLabel?.let { remaining ->
                        withStyle(SpanStyle(color = subTextColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)) {
                            append(" · $remaining")
                        }
                    }
                }, lineHeight = 18.sp)
                if (medication.isTaken) medication.takenTimeLabel?.let { time ->
                    Text(
                        text = time,
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp,
                    )
                }
            }
            Surface(color = statusBackground, shape = RoundedCornerShape(14.dp)) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Canvas(Modifier.size(18.dp)) {
                        // 선 너비
                        val strokeWidth = 2.4.dp.toPx()
                        if (medication.isTaken) {
                            drawLine(statusColor, Offset(size.width * .12f, size.height * .5f),
                                Offset(size.width * .4f, size.height * .78f), strokeWidth, StrokeCap.Round)
                            drawLine(statusColor, Offset(size.width * .4f, size.height * .78f),
                                Offset(size.width * .9f, size.height * .22f), strokeWidth, StrokeCap.Round)
                        } else {
                            drawCircle(statusColor, radius = size.minDimension * .43f, style = Stroke(strokeWidth))
                            drawLine(statusColor, center, Offset(center.x, size.height * .25f), strokeWidth, StrokeCap.Round)
                            drawLine(statusColor, center, Offset(size.width * .7f, size.height * .64f), strokeWidth, StrokeCap.Round)
                        }
                    }
                    Text(
                        text = stringResource(when {
                            isChangingStatus -> R.string.save_loading
                            medication.isTaken -> R.string.taken
                            else -> R.string.missed
                        }),
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

// 홈 목록 마지막에서 약 등록 화면을 여는 추가 버튼을 그린다.
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AddMedicationButton(
    // '약 추가하기' 버튼을 눌렀을 때 약 등록 화면을 여는 콜백
    onClick: () -> Unit,
    // 버튼 외부 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    val buttonBg = if (isDark) Color(0xFF1A1F29) else Color.White
    val borderColor = if (isDark) Color(0xFF343C4C) else Color(0xFFDDE3EB)
    val iconCircleBg = if (isDark) Color(0xFF252B37) else Color(0xFFF3F5F8)
    val textColor = if (isDark) Color(0xFFD1D5DB) else Color(0xFF455164)
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(buttonBg)
            .drawBehind {
                // 선 너비
                val strokeWidth = 1.5.dp.toPx()
                drawRoundRect(
                    color = borderColor, topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    cornerRadius = CornerRadius(24.dp.toPx()),
                    style = Stroke(strokeWidth, pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 5.dp.toPx()))),
                )
            }
            .combinedClickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 132.dp).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(44.dp).background(iconCircleBg, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(22.dp)) {
                // 홈 약 카드 아이콘을 그릴 때 쓰는 상태별 강조색.
                val color = Color(0xFF8C98A8)
                drawLine(color, Offset(center.x, 0f), Offset(center.x, size.height), 2.5.dp.toPx(), StrokeCap.Round)
                drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 2.5.dp.toPx(), StrokeCap.Round)
            }
        }
        Text(stringResource(R.string.add_medication_action), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = textColor)
    }
}
