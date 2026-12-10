package com.example.personal_medication_record.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.PillAppearanceFilters
import com.example.personal_medication_record.ui.localizedContentDescription
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// 검색 필터를 저장 가능한 값으로 변환하고 복원하는 객체
private val filtersSaver = listSaver<PillAppearanceFilters, Any>(
    save = {
        listOf(it.frontImprint, it.backImprint, it.frontExact, it.backExact, it.productName,
            it.manufacturer, it.colors.joinToString("|"), it.shapes.joinToString("|"), it.dosageForm, it.scoreLine)
    },
    restore = {
        PillAppearanceFilters(it[0] as String, it[1] as String, it[2] as Boolean, it[3] as Boolean,
            it[4] as String, it[5] as String, (it[6] as String).split("|").filter(String::isNotEmpty).toSet(),
            (it[7] as String).split("|").flatMap(::shapeGroup).toSet(), it[8] as String, it[9] as String)
    },
)

// 낱알 특징 검색 화면의 라이트/다크 테마 색상 묶음
private data class AppearanceSearchPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val surface: Color,
    val blue: Color,
    val buttonBlue: Color,
    val ink: Color,
    val hint: Color,
    val border: Color,
    val headerCircle: Color,
    val labelChipBg: Color,
    val chipSelectedBg: Color,
    val chipUnselectedBg: Color,
    val transparentDotBg: Color,
    val shapeMarkColor: Color,
)

private val LightAppearanceSearchPalette = AppearanceSearchPalette(
    bgTop = Color(0xFFEAF0FB),
    bgBottom = Color(0xFFF5F6FC),
    surface = Color.White,
    blue = Color(0xFF2167F3),
    buttonBlue = Color(0xFF2167F3),
    ink = Color(0xFF18253D),
    hint = Color(0xFF656E80),
    border = Color(0xFFD5DAE5),
    headerCircle = Color(0xFFDFEAFC),
    labelChipBg = Color(0xFFEDF1FC),
    chipSelectedBg = Color(0xFFEAF1FF),
    chipUnselectedBg = Color(0xFFFCFCFE),
    transparentDotBg = Color(0xFFF1F2F5),
    shapeMarkColor = Color(0xFF8E929C),
)

private val DarkAppearanceSearchPalette = AppearanceSearchPalette(
    bgTop = Color(0xFF0E1117),
    bgBottom = Color(0xFF121721),
    surface = Color(0xFF1A1F29),
    blue = Color(0xFF60A5FA),
    buttonBlue = Color(0xFF2F76FF),
    ink = Color(0xFFF1F5F9),
    hint = Color(0xFF9CA3AF),
    border = Color(0xFF343D4E),
    headerCircle = Color(0xFF1E2B40),
    labelChipBg = Color(0xFF242C3B),
    chipSelectedBg = Color(0xFF1D2E4D),
    chipUnselectedBg = Color(0xFF232A36),
    transparentDotBg = Color(0xFF2D3545),
    shapeMarkColor = Color(0xFFA8B3C4),
)

@Composable
private fun appearanceSearchPalette(): AppearanceSearchPalette =
    if (LocalAppDarkTheme.current) DarkAppearanceSearchPalette else LightAppearanceSearchPalette

// 특징 검색 입력란과 버튼의 모서리 모양
private val FieldShape = RoundedCornerShape(8.dp)

// 검색 홈의 특징 검색 카드에서 연다. 입력 조건을 유지하며 검색 버튼을 누르면 결과 화면을 표시한다.
@Composable
internal fun PillAppearanceSearchScreen(
    // 상단 뒤로가기 버튼을 눌렀을 때 검색 홈으로 돌아가는 콜백
    onBack: () -> Unit,
    // 화면 루트 레이아웃에 적용할 Modifier
    modifier: Modifier = Modifier,
) {
    // 미리보기에서는 실제 검색 화면을 열지 않는다.
    val isPreview = LocalInspectionMode.current
    // 낱알 검색에 전달할 식별문자·제품명·색상 등 입력 조건.
    var filters by rememberSaveable(stateSaver = filtersSaver) { mutableStateOf(PillAppearanceFilters()) }
    // 표시 처리 결과 목록
    var showResults by rememberSaveable { mutableStateOf(false) }
    // 입력 양식 스크롤
    val formScroll = rememberScrollState()
    if (showResults) {
        PillAppearanceResults(
            filters = filters,
            onBack = { showResults = false },
            modifier = modifier,
        )
        return
    }
    // 입력란 포커스를 이동하거나 해제하는 Compose 객체
    val focusManager = LocalFocusManager.current
    val palette = appearanceSearchPalette()
    Column(
        modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)),
        ).imePadding(),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(formScroll)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            AppearanceHeader(onBack)
            SearchSection(stringResource(R.string.pill_imprint_section)) {
                ImprintField(stringResource(R.string.pill_front_imprint), filters.frontImprint, filters.frontExact,
                    { filters = filters.copy(frontImprint = it) }, { filters = filters.copy(frontExact = it) })
                ImprintField(stringResource(R.string.pill_back_imprint), filters.backImprint, filters.backExact,
                    { filters = filters.copy(backImprint = it) }, { filters = filters.copy(backExact = it) })
            }
            SearchSection {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionTitle(stringResource(R.string.product_name))
                        SearchInput(filters.productName, { filters = filters.copy(productName = it) },
                            stringResource(R.string.product_name_hint))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionTitle(stringResource(R.string.manufacturer))
                        SearchInput(filters.manufacturer, { filters = filters.copy(manufacturer = it) }, stringResource(R.string.manufacturer_hint))
                    }
                }
            }
            SearchSection(stringResource(R.string.colors)) {
                Text(stringResource(R.string.pill_colors_help), color = palette.hint, fontSize = 12.sp)
                OptionGrid(pillColors.keys.toList()) { name, chipModifier ->
                    // labelRes는 화면 표시 문구 리소스 ID · swatch는 색상 버튼 옆에 보여 줄 색 견본
                    val (labelRes, swatch) = pillColors.getValue(name)
                    OptionChip(stringResource(labelRes), name in filters.colors, {
                        // UI 색상 버튼에서 활성화한 낱알 색 조건 집합.
                        val colors = filters.colors
                        filters = filters.copy(colors = if (name in colors) colors - name else colors + name)
                    }, chipModifier, icon = { ColorDot(swatch) })
                }
            }
            SearchSection(stringResource(R.string.pill_shape)) {
                OptionGrid(pillShapes.keys.toList()) { name, chipModifier ->
                    // 현재 사용자가 선택한 항목
                    val selected = name in filters.shapes
                    OptionChip(stringResource(pillShapes.getValue(name)), selected, {
                        filters = filters.copy(shapes = if (selected) emptySet() else shapeGroup(name))
                    }, chipModifier, icon = if (name == "기타") null else ({ ShapeMark(name) }))
                }
            }
            SearchSection(stringResource(R.string.pill_form_and_score)) {
                OptionRow(stringResource(R.string.dosage_form), dosageForms, filters.dosageForm) {
                    filters = filters.copy(dosageForm = it)
                }
                OptionRow(stringResource(R.string.pill_score_line), scoreLines, filters.scoreLine) {
                    filters = filters.copy(scoreLine = it)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(palette.bgBottom).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { filters = PillAppearanceFilters(); focusManager.clearFocus() },
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                shape = FieldShape,
                border = BorderStroke(1.dp, palette.border),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = palette.surface, contentColor = palette.ink),
            ) { Text(stringResource(R.string.reset_filters), fontWeight = FontWeight.Bold) }
            Button(
                onClick = {
                    focusManager.clearFocus()
                    if (!isPreview) showResults = true
                },
                enabled = filters.hasCriteria,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                shape = FieldShape,
                colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBlue, contentColor = Color.White),
            ) { Text(stringResource(R.string.search), fontWeight = FontWeight.Bold) }
        }
    }
}

// 낱알 검색 폼의 제목, 안내 및 일러스트를 그린다.
@Composable
private fun AppearanceHeader(
    // 상단 왼쪽 뒤로가기 아이콘 버튼을 눌렀을 때 호출하는 콜백
    onBack: () -> Unit,
) {
    val palette = appearanceSearchPalette()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.localizedContentDescription(stringResource(R.string.back))) {
            Canvas(Modifier.size(18.dp)) {
                // 검색 폼의 아이콘 또는 구획을 그릴 때 사용하는 왼쪽 좌표.
                val left = Offset(size.width * .3f, size.height * .5f)
                drawLine(palette.ink, Offset(size.width * .7f, size.height * .12f), left, 2.dp.toPx(), StrokeCap.Round)
                drawLine(palette.ink, left, Offset(size.width * .7f, size.height * .88f), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.pill_search_title), color = palette.ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.pill_search_help), color = palette.hint, fontSize = 13.sp)
        }
        Box(Modifier.size(86.dp).background(palette.headerCircle, CircleShape)) {
            Image(painterResource(R.drawable.history_header_medicine), contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }
}

// 낱알 검색의 관련 조건을 한 카드에 묶는다.
@Composable
private fun SearchSection(
    // 섹션 카드 상단에 표시할 제목(생략하면 제목 없이 본문만 표시)
    title: String? = null,
    // 섹션 카드 내부에 세로로 배치할 입력 항목 컴포저블 슬롯
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = appearanceSearchPalette()
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = palette.surface, shadowElevation = 1.dp) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (title != null) SectionTitle(title)
            content()
        }
    }
}

// 특징 검색 폼에서 입력 조건 묶음의 제목을 표시한다.
@Composable
private fun SectionTitle(
    // 섹션 카드 상단에 굵게 표시할 제목 문자열
    text: String,
) {
    val palette = appearanceSearchPalette()
    Text(text, color = palette.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
}

// 앞면·뒷면 식별문자 필드와 정확히 일치 옵션을 그린다.
@Composable
private fun ImprintField(
    // 입력란 힌트와 접근성 설명에 사용할 앞면/뒷면 식별문자 라벨
    label: String,
    // 현재 입력된 식별문자 문자열
    value: String,
    // 입력한 식별문자와 정확히 일치하는 항목만 검색할지 여부
    exact: Boolean,
    // 식별문자 입력이 변경될 때 새 문자열을 전달하는 콜백
    onValue: (String) -> Unit,
    // '정확히 일치' 체크박스 상태가 바뀔 때 새 Boolean 값을 전달하는 콜백
    onExact: (Boolean) -> Unit,
) {
    val palette = appearanceSearchPalette()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchInput(value, onValue, label, Modifier.weight(1f))
        Row(
            Modifier.heightIn(min = 36.dp).localizedContentDescription(stringResource(R.string.pill_imprint_exact, label.substringBefore(' ')))
                .toggleable(exact, role = Role.Checkbox, onValueChange = onExact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Checkbox(
                exact,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = palette.blue, uncheckedColor = palette.hint),
            )
            Text(stringResource(R.string.pill_exact), color = palette.ink, fontSize = 12.sp)
        }
    }
}

// 낱알 검색에서 공통으로 쓰는 텍스트 입력란을 표시한다.
@Composable
private fun SearchInput(
    // 입력란에 현재 표시할 텍스트 값
    value: String,
    // 텍스트가 변경될 때 새 문자열을 전달하는 콜백
    onValue: (String) -> Unit,
    // 값이 비어 있을 때 표시할 힌트 및 접근성 설명 문자열
    hint: String,
    // 입력란 크기·가중치 등 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    val palette = appearanceSearchPalette()
    // OCR 문자열 스타일
    val textStyle = MaterialTheme.typography.bodySmall.copy(color = palette.ink)
    BasicTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(palette.blue),
        decorationBox = { field ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 36.dp).border(1.dp, palette.border, FieldShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(hint, style = textStyle.copy(color = palette.hint), maxLines = 1)
                field()
            }
        },
    )
}

// 색상과 모양 옵션을 사용 가능한 너비에 맞게 줄 단위로 배치한다.
@Composable
private fun OptionGrid(
    // 격자 형태로 배치할 옵션 키 목록
    options: List<String>,
    // 격자 전체 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
    // 한 행에 배치할 수 있는 최대 열 개수
    maxColumns: Int = 5,
    // 화면 너비에 따라 열 수를 계산할 때 보장할 칩 최소 너비(dp)
    minimumChipWidth: Dp = 58.dp,
    // 각 옵션 키와 셀 Modifier를 받아 개별 칩 UI를 그리는 컴포저블 슬롯
    chip: @Composable (String, Modifier) -> Unit,
) {
    // 특징 검색에서 옵션이나 아이콘 요소 사이에 둘 간격.
    val gap = 6.dp
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // 검색 옵션을 화면 너비에 맞춰 배치할 열 수.
        val columns = ((this.maxWidth + gap) / (minimumChipWidth + gap)).toInt().coerceIn(1, maxColumns)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            options.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { chip(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// 낱알 검색에서 여러 선택 옵션을 한 행에 배치한다.
@Composable
private fun OptionRow(
    // 행 왼쪽 배지에 표시할 옵션 그룹 이름(예: 제형, 분할선)
    label: String,
    // DB 검색 값과 화면 표시용 문자열 리소스 ID를 매핑한 선택지 맵
    options: Map<String, Int>,
    // 현재 선택된 옵션의 DB 키(선택 없음이면 빈 문자열)
    selected: String,
    // 옵션 칩을 눌렀을 때 새로 선택된 키(재클릭 해제 시 빈 문자열)를 전달하는 콜백
    onSelected: (String) -> Unit,
) {
    val palette = appearanceSearchPalette()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.background(palette.labelChipBg, FieldShape).padding(horizontal = 8.dp, vertical = 5.dp),
            color = palette.hint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        OptionGrid(options.keys.toList(), modifier = Modifier.weight(1f), maxColumns = 4, minimumChipWidth = 62.dp) { option, chipModifier ->
            OptionChip(stringResource(options.getValue(option)), option == selected,
                { onSelected(if (option == selected) "" else option) }, chipModifier)
        }
    }
}

// 특징 검색 옵션 한 개의 선택 상태와 클릭 이벤트를 표시한다.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionChip(
    // 칩 안에 표시할 옵션 이름 문자열
    label: String,
    // 이 옵션 칩이 현재 선택된 상태인지 여부
    selected: Boolean,
    // 칩을 탭했을 때 선택 상태를 토글하는 콜백
    onClick: () -> Unit,
    // 칩 너비 등 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
    // 라벨 앞에 함께 표시할 색상 견본 또는 모양 아이콘 슬롯(없으면 null)
    icon: (@Composable () -> Unit)? = null,
) {
    val palette = appearanceSearchPalette()
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.heightIn(min = 32.dp),
        shape = FieldShape,
        color = if (selected) palette.chipSelectedBg else palette.chipUnselectedBg,
        border = BorderStroke(1.dp, if (selected) palette.blue else palette.border),
    ) {
        Row(Modifier.padding(PaddingValues(horizontal = 4.dp, vertical = 4.dp)),
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            icon?.invoke()
            Text(label, color = if (selected) palette.blue else palette.ink, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// 낱알 색상 목록
private val pillColors = linkedMapOf(
    "노랑" to (R.string.color_yellow to Color(0xFFF2C829)),
    "주황" to (R.string.color_orange to Color(0xFFF58823)),
    "분홍" to (R.string.color_pink to Color(0xFFF49BBC)),
    "빨강" to (R.string.color_red to Color(0xFFE71935)),
    "갈색" to (R.string.color_brown to Color(0xFF825331)),
    "연두" to (R.string.color_light_green to Color(0xFFA7C94A)),
    "초록" to (R.string.color_green to Color(0xFF199A62)),
    "청록" to (R.string.color_teal to Color(0xFF11A6A9)),
    "파랑" to (R.string.color_blue to Color(0xFF145BEB)),
    "남색" to (R.string.color_navy to Color(0xFF113971)),
    "자주" to (R.string.color_magenta to Color(0xFF992960)),
    "보라" to (R.string.color_purple to Color(0xFF824AD2)),
    "흰색" to (R.string.color_white to Color.White),
    "회색" to (R.string.color_gray to Color(0xFF9298A1)),
    "검정" to (R.string.color_black to Color(0xFF171B21)),
    "투명" to (R.string.color_clear to Color.Transparent),
)

// 색상 선택 칩 옆에 색상 견본을 그린다.
@Composable
private fun ColorDot(
    // 원형 견본으로 표시할 낱알 색상 값
    color: Color,
) {
    val palette = appearanceSearchPalette()
    Canvas(Modifier.size(10.dp)) {
        drawCircle(if (color == Color.Transparent) palette.transparentDotBg else color)
        if (color == Color.White || color == Color.Transparent || color == Color(0xFF171B21)) {
            drawCircle(palette.border, style = Stroke(width = 1.dp.toPx()))
        }
        if (color == Color.Transparent) drawLine(palette.border, Offset(size.width * .2f, size.height * .2f),
            Offset(size.width * .8f, size.height * .8f), 1.dp.toPx())
    }
}

// 낱알 모양 목록
private val pillShapes = linkedMapOf(
    "원형" to R.string.shape_round, "타원형" to R.string.shape_oval,
    "장방형" to R.string.shape_oblong, "삼각형" to R.string.shape_triangle,
    "사각형" to R.string.shape_square, "마름모형" to R.string.shape_diamond,
    "오각형" to R.string.shape_pentagon, "육각형" to R.string.shape_hexagon,
    "팔각형" to R.string.shape_octagon, "기타" to R.string.other,
)

// 제형의 DB 값과 화면 표시 리소스를 연결한 선택 목록
private val dosageForms = linkedMapOf(
    "정제" to R.string.form_tablet, "경질캡슐" to R.string.form_hard_capsule,
    "연질캡슐" to R.string.form_soft_capsule, "기타" to R.string.other,
)

// 분할선의 DB 값과 화면 표시 리소스를 연결한 선택 목록
private val scoreLines = linkedMapOf(
    "없음" to R.string.no_value, "(+)형" to R.string.score_cross,
    "(-)형" to R.string.score_straight, "기타" to R.string.other,
)

// 타원형과 장방형을 함께 검색하도록 UI 선택 값을 DB 모양 조건 집합으로 바꾼다.
private fun shapeGroup(
    // UI에서 사용자가 선택한 낱알 모양 이름
    name: String,
): Set<String> = when (name) {
    "" -> emptySet()
    "타원형", "장방형" -> setOf("타원형", "장방형")
    else -> setOf(name)
}

// 모양 선택 칩에 사용할 낱알 윤곽 아이콘을 그린다.
@Composable
private fun ShapeMark(
    // Canvas에 윤곽을 그릴 낱알 모양 이름(원형, 타원형, 장방형 등)
    name: String,
) {
    // 낱알 검색의 선택 칩 또는 모양 아이콘에 사용하는 표시 색.
    val color = appearanceSearchPalette().shapeMarkColor
    Canvas(Modifier.size(12.dp)) {
        // 가로 크기
        val horizontalSize = Size(size.width, size.height * .6f)
        when (name) {
            "원형" -> drawCircle(color, radius = size.minDimension * .43f)
            "타원형" -> drawOval(color, topLeft = Offset(0f, size.height * .2f), size = horizontalSize)
            "장방형" -> drawRoundRect(color, topLeft = Offset(0f, size.height * .2f),
                size = horizontalSize, cornerRadius = CornerRadius(2.dp.toPx()))
            "사각형" -> drawRect(color, topLeft = Offset(size.width * .12f, size.height * .12f),
                size = Size(size.width * .76f, size.height * .76f))
            else -> {
                // 배치에 적용하는 방향의 범위
                val sides = when (name) {
                    "삼각형" -> 3
                    "마름모형" -> 4
                    "오각형" -> 5
                    "육각형" -> 6
                    else -> 8
                }
                // 선택 칩의 모양 아이콘 윤곽을 그릴 Canvas 경로.
                val path = Path()
                repeat(sides) { i ->
                    // 모양 그림을 지정된 방향으로 그릴 때 Canvas에 적용할 각도.
                    val angle = 2 * PI * i / sides - PI / 2
                    // 특징 검색 아이콘을 그릴 요소의 가로 좌표.
                    val x = center.x + size.width * .47f * cos(angle).toFloat()
                    // 특징 검색 아이콘을 그릴 요소의 세로 좌표.
                    val y = center.y + size.height * .47f * sin(angle).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, color)
            }
        }
    }
}

// Android Studio에서 특징 검색 폼의 기본 상태를 확인한다.
@Preview(showBackground = true, widthDp = 384, heightDp = 720)
@Composable
private fun PillAppearanceSearchPreview() {
    MaterialTheme { PillAppearanceSearchScreen(onBack = {}) }
}
