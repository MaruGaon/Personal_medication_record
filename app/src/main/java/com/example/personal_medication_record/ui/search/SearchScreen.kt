package com.example.personal_medication_record.ui.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

/** 검색 방법 선택 UI. 실제 검색 화면 연결은 각 클릭 콜백으로 전달한다. */
// 검색 탭에서 이름 검색과 특징 검색 카드를 표시하고 카드 전체의 클릭을 각각 연결한다.
@Composable
fun SearchScreen(
    // '이름으로 검색' 카드를 눌렀을 때 약 이름 검색 다이얼로그를 여는 콜백
    onSearchByName: () -> Unit,
    // '특징으로 검색' 카드를 눌렀을 때 낱알 특징 검색 화면으로 이동하는 콜백
    onSearchByAppearance: () -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    BoxWithConstraints(modifier.fillMaxSize().background(if (isDark) Color(0xFF0E1117) else Color(0xFFF7F9FC))
        .padding(horizontal = 12.dp, vertical = 8.dp).testTag("search_screen")) {
        // 현재 화면에서 레이아웃에 사용할 수 있는 세로 길이
        val viewportHeight = this.maxHeight
        // 검색 방법 카드에 배정할 높이
        val cardHeight = (this.maxHeight * .78f).coerceIn(430.dp, 600.dp)
        // 검색 카드의 글자와 그림을 줄일 좁은 화면인지 여부.
        val compact = this.maxWidth < 360.dp
        Surface(Modifier.fillMaxSize(), color = if (isDark) Color(0xFF1A1F29) else Color.White, shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight).padding(horizontal = 12.dp, vertical = 36.dp),
                verticalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchMethodCard(false, compact, cardHeight, onSearchByName,
                        Modifier.weight(1f).fillMaxHeight())
                    SearchMethodCard(true, compact, cardHeight, onSearchByAppearance,
                        Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

// 검색 방식 하나의 그림·제목·안내·버튼 모양을 그린다.
@Composable
private fun SearchMethodCard(
    // 특징 검색 카드인지 여부(true: 특징 검색 스타일·문구, false: 이름 검색 스타일·문구)
    appearance: Boolean,
    // 화면 너비가 좁아 여백·글자 크기를 줄여야 하는지 여부
    compact: Boolean,
    // 카드에 보장할 최소 세로 높이(dp)
    minimumHeight: androidx.compose.ui.unit.Dp,
    // 카드 전체를 탭했을 때 해당 검색 방식을 실행하는 콜백
    onClick: () -> Unit,
    // 카드 너비·높이 등 레이아웃을 지정하는 Modifier
    modifier: Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    // 강조
    val accent = if (appearance) Color(0xFF8058E8) else Color(0xFF237BFA)
    val cardBg = when {
        appearance && isDark -> Color(0xFF241E35)
        appearance -> Color(0xFFF5F0FF)
        isDark -> Color(0xFF1A273B)
        else -> Color(0xFFEEF6FF)
    }
    Surface(onClick = onClick, modifier = modifier.heightIn(min = minimumHeight)
        .testTag(if (appearance) "search_by_appearance" else "search_by_name"), shape = RoundedCornerShape(22.dp),
        color = cardBg) {
        Column(Modifier.fillMaxHeight().padding(horizontal = if (compact) 12.dp else 14.dp, vertical = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            MedicationSearchArtwork(appearance, Modifier.fillMaxWidth().height(if (compact) 136.dp else 156.dp))
            Spacer(Modifier.height(20.dp))
            Text(if (appearance) stringResource(R.string.search_appearance_title) else stringResource(R.string.search_name_title),
                color = if (isDark) Color(0xFFF1F5F9) else Color(0xFF151D30), fontSize = if (compact) 20.sp else 23.sp,
                lineHeight = if (compact) 29.sp else 32.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(16.dp))
            Text(if (appearance) stringResource(R.string.search_appearance_help) else stringResource(R.string.search_name_help),
                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF676D78), fontSize = if (compact) 13.sp else 15.sp, lineHeight = 24.sp)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(28.dp))
                    .background(accent).padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchActionIcon(appearance, Modifier.size(if (appearance) 16.dp else 20.dp))
                Spacer(Modifier.size(5.dp))
                Text(if (appearance && compact) stringResource(R.string.search_appearance_compact) else if (appearance) stringResource(R.string.search_appearance_action) else stringResource(R.string.search_action),
                    color = Color.White, fontSize = if (appearance) 11.sp else 15.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

// 검색 방식 버튼에 사용하는 돋보기나 필터 아이콘을 그린다.
@Composable
private fun SearchActionIcon(
    // 특징 검색 아이콘인지 여부(true: 필터 슬라이더 아이콘, false: 돋보기 아이콘)
    appearance: Boolean,
    // 아이콘 크기를 지정하는 Modifier
    modifier: Modifier,
) {
    Canvas(modifier) {
        // 선
        val stroke = size.minDimension * .1f
        if (appearance) {
            repeat(3) { index ->
                // 검색 카드 일러스트 요소를 배치하는 세로 좌표.
                val y = size.height * (.22f + index * .28f)
                drawLine(Color.White, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
                // 검색 카드 일러스트 요소를 배치하는 가로 좌표.
                val x = size.width * if (index == 1) .7f else .3f
                drawCircle(Color.White, stroke * 1.5f, Offset(x, y))
            }
        } else {
            drawCircle(Color.White, size.width * .33f, Offset(size.width * .4f, size.height * .4f), style = Stroke(stroke))
            drawLine(Color.White, Offset(size.width * .66f, size.height * .66f),
                Offset(size.width * .95f, size.height * .95f), stroke, StrokeCap.Round)
        }
    }
}

/** 크기별로 선명하게 표시되는 그라데이션 약/돋보기 일러스트. */
// 검색 카드의 약·돋보기 또는 여러 낱알 일러스트를 그린다.
@Composable
private fun MedicationSearchArtwork(
    // 특징 검색 일러스트인지 여부(true: 여러 낱알 조합, false: 캡슐과 돋보기)
    appearance: Boolean,
    // 일러스트 영역 크기를 지정하는 Modifier
    modifier: Modifier,
) {
    Canvas(modifier) {
        // 간선
        val edge = size.minDimension
        withTransform({
            translate((size.width - edge) / 2, (size.height - edge) / 2)
            scale(edge / 200f, edge / 200f, Offset.Zero)
        }) {
            if (appearance) {
                tablet(Offset(77f, 67f), Size(77f, 81f), Color(0xFFFDFDFE), -40f)
                tablet(Offset(49f, 146f), Size(68f, 48f), Color(0xFFFFBDD2), 36f)
                capsule(Offset(147f, 132f), 47f, 101f, 38f)
            } else {
                capsule(Offset(76f, 93f), 64f, 132f, 35f)
                drawLine(Color(0xFF154EA9), Offset(145f, 140f), Offset(173f, 168f), 14f, StrokeCap.Round)
                drawCircle(Color(0xFF1046A9).copy(alpha = .15f), 44f, Offset(123f, 119f))
                drawCircle(Color(0xFFE3F3FF).copy(alpha = .85f), 35f, Offset(122f, 115f))
                drawCircle(Brush.linearGradient(listOf(Color(0xFF75C4FF), Color(0xFF167CFF), Color(0xFF1247B7)),
                    Offset(90f, 80f), Offset(153f, 150f)), 39f, Offset(122f, 115f), style = Stroke(12f))
                drawArc(Color.White.copy(alpha = .45f), 205f, 85f, false, Offset(91f, 84f), Size(62f, 62f), style = Stroke(3f))
            }
            // 강조
            val accent = if (appearance) Color(0xFF8B61EF) else Color(0xFF4A98FF)
            drawLine(accent, Offset(158f, 31f), Offset(161f, 15f), 6f, StrokeCap.Round)
            drawLine(accent, Offset(176f, 44f), Offset(190f, 35f), 6f, StrokeCap.Round)
        }
    }
}

// 검색 카드 일러스트에 사용할 캡슐 모양을 Canvas에 그린다.
private fun DrawScope.capsule(
    // 캡슐을 배치할 Canvas 중심 좌표
    center: Offset,
    // 캡슐의 가로 폭(px)
    width: Float,
    // 캡슐의 세로 높이(px)
    height: Float,
    // 캡슐을 회전시킬 각도(도)
    angle: Float,
) {
    rotate(angle, center) {
        // 원본
        val origin = Offset(center.x - width / 2, center.y - height / 2)
        // 본문
        val body = Path().apply { addRoundRect(RoundRect(Rect(origin, Size(width, height)), CornerRadius(width / 2))) }
        drawRoundRect(Color(0xFF7588A5).copy(alpha = .1f), origin + Offset(3f, 5f), Size(width, height), CornerRadius(width / 2))
        clipPath(body) {
            drawRect(Brush.linearGradient(listOf(Color.White, Color(0xFFFAFAFC), Color(0xFFD1D5E0)), origin,
                origin + Offset(width, height)), origin, Size(width, height))
            drawRect(Brush.linearGradient(listOf(Color(0xFFC0E8FF), Color(0xFF7ABEFF), Color(0xFF3F8EEA)), origin,
                origin + Offset(width, height / 2)), origin, Size(width, height / 2))
            drawOval(Color.White.copy(alpha = .18f), origin + Offset(width * .13f, height * .1f), Size(width * .35f, height * .25f))
        }
    }
}

// 검색 카드 일러스트에 사용할 정제 모양을 Canvas에 그린다.
private fun DrawScope.tablet(
    // 정제를 배치할 Canvas 중심 좌표
    center: Offset,
    // 정제의 가로·세로 크기(px)
    dimensions: Size,
    // 정제 그라데이션에 사용할 기본 색상
    color: Color,
    // 정제를 회전시킬 각도(도)
    angle: Float,
) {
    rotate(angle, center) {
        // 원본
        val origin = Offset(center.x - dimensions.width / 2, center.y - dimensions.height / 2)
        drawOval(Color(0xFF6C6881).copy(alpha = .1f), origin + Offset(2f, 4f), dimensions)
        drawOval(Brush.linearGradient(listOf(Color.White, color, color.copy(red = color.red * .82f, green = color.green * .82f,
            blue = color.blue * .85f)), origin, origin + Offset(dimensions.width, dimensions.height)), origin, dimensions)
        drawLine(Color(0xFF9B8F9F).copy(alpha = .3f), center - Offset(dimensions.width * .36f, 0f),
            center + Offset(dimensions.width * .36f, 0f), 4f, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = .7f), center - Offset(dimensions.width * .36f, 3f),
            center + Offset(dimensions.width * .36f, -3f), 2f, StrokeCap.Round)
    }
}

// Android Studio에서 두 검색 방식 카드의 일반 배치를 확인한다.
@Preview(name = "검색 방법 선택", showBackground = true, widthDp = 393, heightDp = 720)
@Composable
private fun SearchScreenPreview() { MaterialTheme { SearchScreen({}, {}) } }

// 좁은 화면에서 검색 카드가 어떻게 배치되는지 확인한다.
@Preview(name = "검색 · 작은 화면", showBackground = true, widthDp = 320, heightDp = 568)
@Composable
private fun CompactSearchScreenPreview() { MaterialTheme { SearchScreen({}, {}) } }
