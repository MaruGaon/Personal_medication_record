package com.example.personal_medication_record.ui.search

import android.text.Html
import android.util.Xml
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.drug.DrugPermitDetail
import com.example.personal_medication_record.domain.drug.DrugPermitPage
import com.example.personal_medication_record.domain.network.ApiFailureReason
import com.example.personal_medication_record.domain.network.ApiResult
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme
import java.io.IOException
import java.io.StringReader
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

// 허가정보 상세 화면의 라이트/다크 테마 색상 묶음
private data class PermitPalette(
    val background: Color,
    val surface: Color,
    val subSurface: Color,
    val ink: Color,
    val muted: Color,
    val blue: Color,
    val border: Color,
    val badgeBg: Color,
    val heroBase: Color,
    val heroGradStart: Color,
    val heroGradEnd: Color,
    val chipBg: Color,
)

private val LightPermitPalette = PermitPalette(
    background = Color(0xFFF4F7FC),
    surface = Color.White,
    subSurface = Color(0xFFF4F7FC),
    ink = Color(0xFF142541),
    muted = Color(0xFF52627A),
    blue = Color(0xFF1854B8),
    border = Color(0xFFE3EAF5),
    badgeBg = Color(0xFFE5EEFF),
    heroBase = Color(0xFFE4EEFF),
    heroGradStart = Color(0xFFE5EEFF),
    heroGradEnd = Color(0xFFF0F7FF),
    chipBg = Color.White,
)

private val DarkPermitPalette = PermitPalette(
    background = Color(0xFF0E1117),
    surface = Color(0xFF1A1F29),
    subSurface = Color(0xFF232A36),
    ink = Color(0xFFF1F5F9),
    muted = Color(0xFF9CA3AF),
    blue = Color(0xFF60A5FA),
    border = Color(0xFF2D3545),
    badgeBg = Color(0xFF223452),
    heroBase = Color(0xFF1B273A),
    heroGradStart = Color(0xFF1E2B40),
    heroGradEnd = Color(0xFF162030),
    chipBg = Color(0xFF253248),
)

@Composable
private fun permitPalette(): PermitPalette = if (LocalAppDarkTheme.current) DarkPermitPalette else LightPermitPalette

// 성분 코드
private val IngredientCode = Regex("""\[[A-Z]\d+]""")

private enum class PermitDocument(/* 제목 리소스 ID */ val titleRes: Int, /* 부제목 리소스 ID */ val subtitleRes: Int, /* 본문 표의 위치나 화면 항목을 식별하는 표시 */ val marker: String) {
    EFFICACY(R.string.permit_efficacy, R.string.permit_efficacy_help, "01"),
    DOSAGE(R.string.permit_dosage, R.string.permit_dosage_help, "02"),
    PRECAUTIONS(R.string.permit_precautions, R.string.permit_precautions_help, "03"),
}

// 제품명 검색 또는 품목 선택 이후 허가정보 결과·상세·문서 단계와 뒤로 가기를 연결한다.
@Composable
internal fun DrugPermitResultScreen(
    // 허가정보 API 조회에 사용할 약 제품명 검색어
    query: String,
    // 최상위 단계에서 뒤로가기를 눌렀을 때 이전 화면으로 돌아가는 콜백
    onBack: () -> Unit,
    // 화면 루트 레이아웃에 적용할 Modifier
    modifier: Modifier = Modifier,
    // 자동완성·낱알 검색·복약 상세에서 확정된 품목기준코드(있으면 해당 품목 상세를 우선 표시)
    preferredItemSeq: String? = null,
) {
    // 허가정보 조회와 페이지 캐시를 관리한다.
    val model: DrugSearchViewModel = hiltViewModel()
    // 화면 재생성 이후에도 같은 검색의 페이지 캐시를 사용한다.
    val sessionId = rememberSaveable(query, preferredItemSeq) { UUID.randomUUID().toString() }
    // 현재 열어 본 검색 결과 페이지 번호
    var pageNumber by rememberSaveable(query, preferredItemSeq) { mutableIntStateOf(1) }
    // 검색 결과 목록에서 상세로 열어 둔 품목기준코드
    var selectedItemSeq by rememberSaveable(query, preferredItemSeq) { mutableStateOf<String?>(null) }
    // 허가사항 중 현재 펼쳐 본 문서 종류(다른 검색이나 품목으로 바뀌면 초기화한다)
    var selectedDocument by rememberSaveable(query, preferredItemSeq, selectedItemSeq) { mutableStateOf<PermitDocument?>(null) }
    // 현재 세션과 페이지에 속하는 응답만 표시한다.
    val request = SearchRequest(sessionId, PermitSearch(query, preferredItemSeq), pageNumber)
    // ViewModel이 보관한 현재 허가정보 조회 상태를 화면 수명에 맞춰 관찰한다.
    val search by model.permit.state.collectAsStateWithLifecycle()
    // 다른 검색이나 페이지의 응답을 현재 화면에 표시하지 않도록 요청 키를 대조한다.
    val result = search.result.takeIf { search.request == request }
    LaunchedEffect(model, request) { model.permit.load(request) }
    // 허가정보 조회 성공 시 결과 목록과 상세 탐색에 사용하는 페이지.
    val page = remember(result) {
        (result as? ApiResult.Success<DrugPermitPage>)?.data?.let { response ->
            response.copy(
                query = response.query.decodePermitEntities(),
                items = response.items.map { it.decodeDisplayFields() },
            )
        }
    }
    val displayQuery = remember(query) { query.decodePermitEntities() }
    // 검색 결과에서 선택하거나 표시할 약품 허가정보
    val detail = page?.items?.firstOrNull { it.itemSeq == (selectedItemSeq ?: preferredItemSeq) }
        ?: page?.takeIf { preferredItemSeq == null && pageNumber == 1 && it.hasNextPage != true }
            ?.items?.singleOrNull()
    // 상세 화면에서 현재 열어 읽는 효능·용법·주의사항 구분.
    val document = selectedDocument
    // 현재 허가사항 문서를 열어 읽고 있는지 여부
    val reading = detail != null && document != null
    // 허가정보 상세 페이지의 세로 스크롤 상태
    val detailListState = key(detail?.itemSeq) { rememberLazyListState() }
    // 허가정보 검색 결과 목록의 세로 스크롤 상태
    val resultListState = key(pageNumber) { rememberLazyListState() }
    // 문서·상세·검색 화면 중 현재 단계에 맞는 뒤로 가기 동작
    val goBack = {
        when {
            selectedDocument != null -> selectedDocument = null
            selectedItemSeq != null -> selectedItemSeq = null
            else -> {
                model.permit.close(sessionId)
                onBack()
            }
        }
    }
    BackHandler(onBack = goBack)

    val palette = permitPalette()
    Column(
        modifier.fillMaxSize().background(palette.background),
    ) {
        Surface(color = palette.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = goBack) {
                    Text(stringResource(R.string.back_arrow), color = palette.blue)
                }
                Text(
                    when {
                        reading -> stringResource(requireNotNull(document).titleRes)
                        detail != null -> stringResource(R.string.permit_detail_title)
                        else -> stringResource(R.string.permit_results_title)
                    },
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink,
                )
            }
        }
        when {
            detail != null && document != null -> PermitDocumentReader(detail, document)
            detail != null -> PermitDetailContent(detail, displayQuery, detailListState) {
                selectedDocument = it
            }
            page != null && page.items.isNotEmpty() -> PermitResultList(
                page = page,
                listState = resultListState,
                onSelect = { selectedItemSeq = it.itemSeq },
                onPageChange = { pageNumber = it },
            )
            else -> Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                when (/* 의약품 허가정보 조회에서 사용하는 응답 */ val response = result) {
                    null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(28.dp), color = palette.blue)
                        Text(stringResource(R.string.permit_loading), color = palette.muted)
                    }
                    is ApiResult.Failure -> PermitCard(stringResource(R.string.permit_load_error)) {
                        // 조회 오류 종류를 사용자가 이해할 수 있게 표시할 문구.
                        val message = when (response.reason) {
                            ApiFailureReason.NETWORK, ApiFailureReason.TIMEOUT -> stringResource(R.string.permit_network_error)
                            ApiFailureReason.MISSING_API_KEY -> stringResource(R.string.permit_configuration_error)
                            else -> stringResource(R.string.permit_retry_help)
                        }
                        Text(message, color = palette.muted)
                        // 허가 조회가 실패했을 때 사용자에게 보여 줄 HTTP 또는 서비스 코드.
                        val code = response.httpCode?.let { stringResource(R.string.permit_http_code, it) }
                            ?: response.serviceCode?.let { stringResource(R.string.permit_api_code, it) }
                        code?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = palette.muted) }
                        TextButton(onClick = { model.permit.load(request, retry = true) }) { Text(stringResource(R.string.retry), color = palette.blue) }
                        if (pageNumber > 1) {
                            TextButton(onClick = { pageNumber-- }) { Text(stringResource(R.string.permit_previous_page), color = palette.blue) }
                        }
                    }
                    else -> PermitCard(stringResource(R.string.permit_empty_title)) {
                        Text(stringResource(R.string.permit_empty_message), color = palette.muted)
                        if (pageNumber > 1) {
                            TextButton(onClick = { pageNumber-- }) { Text(stringResource(R.string.permit_previous_page), color = palette.blue) }
                        }
                    }
                }
            }
        }
    }
}

// 허가정보가 여러 건일 때 제품과 페이지 이동 버튼을 표시한다.
@Composable
private fun PermitResultList(
    // 현재 페이지의 허가정보 검색 결과 목록과 페이지네이션 정보
    page: DrugPermitPage,
    // 검색 결과 LazyColumn의 스크롤 상태
    listState: LazyListState,
    // 목록에서 특정 제품 카드를 탭했을 때 선택된 허가정보 항목을 전달하는 콜백
    onSelect: (DrugPermitDetail) -> Unit,
    // 이전/다음 페이지 버튼을 눌렀을 때 이동할 페이지 번호를 전달하는 콜백
    onPageChange: (Int) -> Unit,
) {
    val palette = permitPalette()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            // 화면에 표시할 검색 결과 건수
            val count = page.totalCount?.let { stringResource(R.string.permit_result_count, it) }.orEmpty()
            Text(
                stringResource(R.string.permit_results_label, page.query, count),
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink,
                fontWeight = FontWeight.Bold,
            )
        }
        items(page.items) { detail ->
            Surface(
                onClick = { onSelect(detail) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
            ) {
                Row(
                    Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(detail.itemName, fontWeight = FontWeight.SemiBold, color = palette.ink)
                        detail.manufacturer?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = palette.muted)
                        }
                    }
                    Text(stringResource(R.string.chevron), style = MaterialTheme.typography.titleLarge, color = palette.blue)
                }
            }
        }
        if (page.pageNo > 1 || page.hasNextPage == true) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onPageChange(page.pageNo - 1) },
                        enabled = page.pageNo > 1,
                    ) { Text(stringResource(R.string.previous)) }
                    Text(stringResource(R.string.page_number, page.pageNo), color = palette.muted)
                    TextButton(
                        onClick = { onPageChange(page.pageNo + 1) },
                        enabled = page.hasNextPage == true,
                    ) { Text(stringResource(R.string.next)) }
                }
            }
        }
    }
}

// 선택한 제품의 허가정보와 효능·용법·주의사항 문서 메뉴를 그린다.
@Composable
private fun PermitDetailContent(
    // 상세 화면에 표시할 선택 의약품의 허가정보 데이터
    detail: DrugPermitDetail,
    // 상단 배너에 표시할 디코딩된 검색어 문자열
    query: String,
    // 상세 본문 LazyColumn의 스크롤 상태
    listState: LazyListState,
    // 효능·용법·주의사항 문서 항목을 눌렀을 때 선택된 문서 종류를 전달하는 콜백
    onDocumentSelected: (PermitDocument) -> Unit,
) {
    val palette = permitPalette()
    // 허가 API 원료·성분 필드를 읽기 쉬운 줄로 나눈 목록.
    val ingredients = remember(detail.ingredients) {
        detail.ingredients.orEmpty().split('|').map(String::trim).filter(String::isNotEmpty)
    }
    // 제품의 주성분 정보
    val mainIngredients = detail.mainIngredients?.replace(IngredientCode, "")?.replace("|", ", ")
    // API 응답에 표시할 본문이 들어 있는 허가사항 목록
    val availableDocuments = PermitDocument.entries.filter {
        !detail.documentText(it).isNullOrBlank()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { PermitHero(detail, query) }
        item {
            PermitCard(stringResource(R.string.permit_basic_info)) {
                PermitFact(stringResource(R.string.permit_manufacturer), detail.manufacturer)
                PermitFact(stringResource(R.string.permit_appearance), detail.appearance)
                PermitFact(stringResource(R.string.permit_item_code), detail.itemSeq)
                PermitFact(stringResource(R.string.permit_date), detail.permitDate?.let(::formatPermitDate))
            }
        }
        if (mainIngredients != null || ingredients.isNotEmpty()) {
            item {
                PermitCard(stringResource(R.string.permit_ingredients)) {
                    PermitFact(stringResource(R.string.permit_main_ingredient), mainIngredients)
                    if (ingredients.isNotEmpty()) {
                        HorizontalDivider(color = palette.border)
                        SelectionContainer {
                            Text(
                                ingredients.joinToString("\n"),
                                color = palette.ink,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
        if (availableDocuments.isNotEmpty()) {
            item {
                PermitCard(stringResource(R.string.permit_documents)) {
                    availableDocuments.forEach { document ->
                        Surface(
                            onClick = { onDocumentSelected(document) },
                            shape = RoundedCornerShape(14.dp),
                            color = palette.subSurface,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(shape = RoundedCornerShape(10.dp), color = palette.badgeBg) {
                                    Text(
                                        document.marker, Modifier.padding(9.dp),
                                        color = palette.blue, fontWeight = FontWeight.Bold,
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(document.titleRes), fontWeight = FontWeight.SemiBold, color = palette.ink)
                                    Text(stringResource(document.subtitleRes), style = MaterialTheme.typography.bodySmall, color = palette.muted)
                                }
                                Text(stringResource(R.string.chevron), style = MaterialTheme.typography.titleLarge, color = palette.blue)
                            }
                        }
                    }
                }
            }
        }
        if (detail.storageMethod != null || detail.shelfLife != null || detail.packaging != null) {
            item {
                PermitCard(stringResource(R.string.permit_storage_packaging)) {
                    PermitFact(stringResource(R.string.permit_storage), detail.storageMethod)
                    PermitFact(stringResource(R.string.permit_shelf_life), detail.shelfLife)
                    PermitFact(stringResource(R.string.permit_packaging), detail.packaging)
                }
            }
        }
        item {
            Text(
                stringResource(R.string.permit_source),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
            )
        }
    }
}

// 허가 상세 화면 맨 위에 제품명과 제조사 등 주요 정보를 표시한다.
@Composable
private fun PermitHero(
    // 제품명, 영문명, 전문/일반 의약품 구분을 표시할 허가정보 데이터
    detail: DrugPermitDetail,
    // 상단 라벨에 함께 표시할 검색어 문자열
    query: String,
) {
    val palette = permitPalette()
    Surface(shape = RoundedCornerShape(24.dp), color = palette.heroBase) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(palette.heroGradStart, palette.heroGradEnd)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.permit_query, query), style = MaterialTheme.typography.labelLarge, color = palette.blue)
                    detail.professionalClassification?.let { classification ->
                        Surface(shape = RoundedCornerShape(50), color = palette.chipBg) {
                            Text(
                                classification, Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium, color = palette.blue,
                            )
                        }
                    }
                }
                Image(
                    painter = painterResource(R.drawable.history_header_medicine),
                    contentDescription = null,
                    modifier = Modifier.size(width = 88.dp, height = 64.dp),
                )
            }
            Text(
                detail.itemName,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = palette.ink,
            )
            detail.englishName?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            }
        }
    }
}

// 허가정보 목록과 상세에서 제목과 내용을 감싸는 공용 카드다.
@Composable
private fun PermitCard(
    // 카드 상단에 굵게 표시할 섹션 제목
    title: String,
    // 카드 제목 아래에 배치할 본문 컴포저블 슬롯
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = permitPalette()
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = palette.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title, modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.ink,
            )
            content()
        }
    }
}

// 허가 상세 카드의 항목 이름과 값이 있을 때 행을 그린다.
@Composable
private fun PermitFact(
    // 항목 이름 라벨(예: 제조사, 성상, 품목기준코드)
    label: String,
    // 표시할 항목 값(null이면 행을 렌더링하지 않음)
    value: String?,
) {
    if (value == null) return
    val palette = permitPalette()
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.muted)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = palette.ink)
    }
}

// 선택한 허가사항 XML 또는 HTML을 본문 블록으로 변환해 문서 읽기 화면을 그린다.
@Composable
private fun PermitDocumentReader(
    // 문서 본문과 제품명을 읽어 올 의약품 허가정보 데이터
    detail: DrugPermitDetail,
    // 현재 화면에 표시할 허가사항 문서 종류(효능·용법·주의사항)
    document: PermitDocument,
) {
    val palette = permitPalette()
    // 가공 전 OCR 문자열
    val rawText = detail.documentText(document)
    // 문서 본문을 나눈 문단 및 표 블록 목록
    val blocks by produceState<List<PermitDocumentBlock>?>(initialValue = null, rawText) {
        value = withContext(Dispatchers.Default) {
            rawText?.toDocumentBlocks().orEmpty()
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        item {
            PermitCard(detail.itemName) {
                Text(stringResource(R.string.permit_document_source), style = MaterialTheme.typography.bodySmall, color = palette.muted)
            }
        }
        when (/* 의약품 허가정보 조회에서 사용하는 내용 */ val content = blocks) {
            null -> item {
                Text(stringResource(R.string.permit_document_loading), Modifier.padding(16.dp), color = palette.muted)
            }
            emptyList<PermitDocumentBlock>() -> item {
                Text(stringResource(R.string.permit_document_empty), Modifier.padding(16.dp), color = palette.muted)
            }
            else -> items(content) { block ->
                when (block) {
                    is PermitDocumentBlock.Table -> PermitTable(block.rows)
                    is PermitDocumentBlock.Paragraph -> SelectionContainer {
                        Text(
                            block.text,
                            Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 16.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.ink,
                        )
                    }
                    PermitDocumentBlock.UnsupportedTable -> Text(
                        stringResource(R.string.permit_table_unsupported),
                        Modifier.fillMaxWidth().background(palette.subSurface).padding(16.dp),
                        color = palette.muted,
                    )
                }
            }
        }
    }
}

// 허가사항에서 추출한 표를 모바일 화면에서 좌우로 읽을 수 있도록 표시한다.
@Composable
private fun PermitTable(
    // 표의 각 행을 구성하는 셀 문자열 목록의 리스트
    rows: List<List<String>>,
) {
    val palette = permitPalette()
    // 허가사항 표를 그릴 때 필요한 최대 열 수.
    val columns = rows.maxOf { it.size }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        // 첫 너비
        val firstWidth = maxOf(this.maxWidth * 0.36f, 108.dp)
        // 결과 표에서 첫 열을 제외한 열에 배정하는 너비
        val otherWidth = maxOf((this.maxWidth - firstWidth - columns.dp) / (columns - 1).coerceAtLeast(1), 88.dp)
        SelectionContainer {
            Column(
                Modifier.horizontalScroll(rememberScrollState()).background(palette.border).padding(1.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                rows.forEachIndexed { rowIndex, cells ->
                    Row(
                        Modifier.height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        repeat(columns) { column ->
                            // 머리글 또는 첫 열이어서 강조해야 하는 셀인지 여부
                            val highlighted = rowIndex == 0 || column == 0
                            Text(
                                text = cells.getOrElse(column) { "" },
                                modifier = Modifier
                                    .width(if (column == 0 && columns > 1) firstWidth else otherWidth)
                                    .fillMaxHeight()
                                    .background(if (highlighted) palette.subSurface else palette.surface)
                                    .padding(horizontal = 9.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                                color = palette.ink,
                            )
                        }
                    }
                }
            }
        }
    }
}

// 열어 본 효능·용법·주의사항 종류에 해당하는 API 본문을 반환한다.
private fun DrugPermitDetail.documentText(
    // 본문 원문을 꺼낼 허가사항 문서 종류
    document: PermitDocument,
): String? = when (document) {
    PermitDocument.EFFICACY -> efficacyDocument
    PermitDocument.DOSAGE -> dosageDocument
    PermitDocument.PRECAUTIONS -> precautionsDocument
}

// 허가 상세에서 날짜를 읽기 쉬운 날짜 문구로 바꾼다.
private fun formatPermitDate(
    // 포맷을 변환할 허가일자 원문 문자열(예: YYYYMMDD)
    date: String,
): String =
    if (date.length == 8 && date.all { it.isDigit() }) {
        "${date.take(4)}.${date.substring(4, 6)}.${date.takeLast(2)}"
    } else {
        date
    }

// 마크업 태그
private val markupTag = Regex("""</?[a-zA-Z][a-zA-Z0-9:_-]*(?=[\s/>])[^>]*>""")
// 한글(HWP) 메타데이터 등 허가사항 원문에 섞인 HTML 주석을 찾는 패턴
private val htmlComment = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
// 일반 문장이나 XML 파싱 결과에 남은 HTML 이름·숫자 문자 참조를 찾는다.
private val permitEntity = Regex("""&(?:[A-Za-z][A-Za-z0-9]*|#[0-9]+|#[xX][0-9a-fA-F]+);""")
// 이스케이프된 닫는 꺾쇠 문자를 찾는 패턴
private val escapedMarkupEnd = Regex("""\\u003e""", RegexOption.IGNORE_CASE)
// 이스케이프된 여는 꺾쇠 문자를 찾는 패턴
private val escapedMarkupOpen = Regex("""\\u003c""", RegexOption.IGNORE_CASE)
// HTML 셀 종료
private val htmlCellEnd = Regex("""</t[dh]\s*>""", RegexOption.IGNORE_CASE)
// 마크업 줄 종료
private val markupLineEnd = Regex("""</(?:tr|paragraph|section|article)\s*>""", RegexOption.IGNORE_CASE)
// 표 마크업
private val tableMarkup = Regex("""<(table|tbody)\b[^>]*>(.*?)</\1\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
// 표 행
private val tableRow = Regex("""<tr\b[^>]*>(.*?)</tr\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
// 표 셀
private val tableCell = Regex("""<(t[dh])\b([^>]*)>(.*?)</\1\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
// 셀 문단
private val cellParagraph = Regex("""<p\b[^>]*>(.*?)</p\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
// 셀 병합 범위
private val cellSpan = Regex("""\b(?:colspan|rowspan)\s*=\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
// 문서에서 표를 다시 넣을 위치를 찾는 내부 마커 패턴
private val tableMarker = Regex("""\uE000(\d+)\uE001""")

private sealed interface PermitDocumentBlock {
    data class Paragraph(/* 현재 화면에 표시하거나 비교할 문자열 */ val text: String) : PermitDocumentBlock
    data class Table(/* 의약품 허가정보 조회에서 사용하는 행 목록 */ val rows: List<List<String>>) : PermitDocumentBlock
    data object UnsupportedTable : PermitDocumentBlock
}

// 허가사항 원문을 화면에 표시할 문단과 표로 나눈다.
private fun String.toDocumentBlocks(): List<PermitDocumentBlock> {
    // 원본에서 읽은 입력 데이터
    val source = trim()
    // 상세 화면에서 현재 열어 읽는 효능·용법·주의사항 구분.
    val document = (if (source.startsWith("\\u003c", ignoreCase = true)) {
        source.replace(escapedMarkupOpen, "<").replace(escapedMarkupEnd, ">")
            .replace("\\\"", "\"").replace("\\r\\n", "\n").replace("\\n", "\n").replace("\\r", "\n")
    } else {
        source
    }).stripHtmlComments()
    // Tables can be plain HTML or fragments inside XML CDATA. Reserve their positions
    // before extracting prose so blank cells and line breaks survive HTML conversion.
    val tables = mutableListOf<PermitDocumentBlock>()
    // 표의 위치를 마커로 바꾼 뒤 남긴 본문
    val prose = tableMarkup.replace(document) { table ->
        // 표 또는 문단을 원문에서 변환할 때 현재 처리하는 위치.
        val index = tables.size
        tables.add(table.value.toPermitTable())
        "\uE000$index\uE001"
    }
    // 현재 화면에 표시하거나 비교할 문자열
    val text = if (prose.startsWith("<")) {
        try {
            readXmlText(prose)
        } catch (_: XmlPullParserException) {
            prose.toHtmlText()
        } catch (_: IOException) {
            prose.toHtmlText()
        }
    } else if (markupTag.containsMatchIn(prose)) {
        prose.toHtmlText()
    } else {
        prose
    }
    return buildList {
        // 허가 문서에서 현재 표시할 문단이나 표 구간의 시작 위치.
        var start = 0
        // 이 반복에서 처리하는 본문 표의 위치나 화면 항목을 식별하는 표시
        for (marker in tableMarker.findAll(text)) {
            addAll(text.substring(start, marker.range.first).toParagraphs())
            marker.groupValues[1].toIntOrNull()?.let { tables.getOrNull(it) }?.let { add(it) }
            start = marker.range.last + 1
        }
        addAll(text.substring(start).toParagraphs())
    }
}

// 허가사항 원문이나 파싱 실패 시 대체 본문에서 읽을 문단을 추린다.
private fun String.toParagraphs(): List<PermitDocumentBlock.Paragraph> =
    decodePermitEntities().stripHtmlComments().lineSequence().map(String::trim)
        .filter { it.isNotEmpty() }.map { PermitDocumentBlock.Paragraph(it) }.toList()

// 허가사항의 표 구간을 화면이 그릴 행·셀 구조로 변환한다.
private fun String.toPermitTable(): PermitDocumentBlock {
    // 허가사항 원문의 표에서 추출한 행과 열 데이터.
    val rows = mutableListOf<List<String>>()
    // 이 반복에서 처리하는 의약품 허가정보 조회에서 사용하는 행
    for (row in tableRow.findAll(this)) {
        // 허가사항 표의 한 행에서 읽은 셀 텍스트 목록.
        val cells = tableCell.findAll(row.groupValues[1]).toList()
        if (cells.isEmpty()) continue
        if (cells.any { cell -> cellSpan.findAll(cell.groupValues[2]).any { it.groupValues[1] != "1" } }) {
            return PermitDocumentBlock.UnsupportedTable
        }
        // 현재 행에 들어 있는 각 셀의 원문
        val cellContents = cells.map { it.groupValues[3].trim() }
        // 허가 문서 화면에 줄 단위로 표시할 본문 문단.
        val paragraphs = cellContents.map { html ->
            cellParagraph.findAll(html).map { it.groupValues[1].toCellText() }.toList()
        }
        // 문단 개수
        val paragraphCount = paragraphs.first().size
        // Some MFDS tables pack several aligned entries into each cell of a single row.
        // Use shared rows so a wrapping label cannot shift a number to the wrong entry.
        if (paragraphCount > 1 && paragraphs.all { it.size == paragraphCount } &&
            cellContents.all { cellParagraph.replace(it, "").decodePermitEntities().isBlank() }
        ) {
            repeat(paragraphCount) { index -> rows.add(paragraphs.map { it[index] }) }
        } else {
            rows.add(cellContents.map { it.toCellText() })
        }
    }
    return if (rows.isEmpty()) {
        PermitDocumentBlock.UnsupportedTable
    } else {
        PermitDocumentBlock.Table(rows)
    }
}

// 허가사항 표 셀 안의 마크업을 정리해 표시할 텍스트를 만든다.
private fun String.toCellText(): String = toHtmlText().decodePermitEntities().stripHtmlComments().trim()

// 원문이나 엔티티 디코딩 결과에 남은 HTML 주석(<!--[data-hwpjson]...--> 등)을 제거한다.
private fun String.stripHtmlComments(): String =
    if (contains("<!--")) htmlComment.replace(this, "") else this

// 제품 식별자와 문서 구조는 원문으로 두고, 화면에 바로 표시하는 필드만 정리한다.
private fun DrugPermitDetail.decodeDisplayFields(): DrugPermitDetail = copy(
    itemName = itemName.decodePermitEntities().trim(),
    englishName = englishName?.decodePermitEntities()?.trim(),
    manufacturer = manufacturer?.decodePermitEntities()?.trim(),
    professionalClassification = professionalClassification?.decodePermitEntities()?.trim(),
    appearance = appearance?.decodePermitEntities()?.trim(),
    storageMethod = storageMethod?.decodePermitEntities()?.trim(),
    shelfLife = shelfLife?.decodePermitEntities()?.trim(),
    packaging = packaging?.decodePermitEntities()?.trim(),
    ingredients = ingredients?.decodePermitEntities(),
    mainIngredients = mainIngredients?.decodePermitEntities(),
)

// 문자 참조만 바꿔 일반 본문의 줄바꿈과 꺾쇠 기호를 유지한다.
private fun String.decodePermitEntities(): String {
    var decoded = this
    val replacements = mutableMapOf<String, String>()
    // XML이나 API에서 한 번 더 이스케이프된 &amp;nbsp; 형태도 처리한다.
    repeat(3) {
        val next = permitEntity.replace(decoded) { match ->
            replacements.getOrPut(match.value) { match.value.decodePermitEntity() }
        }
        if (next == decoded) return decoded.replace('\u00A0', ' ').replace('\u202F', ' ')
        decoded = next
    }
    return decoded.replace('\u00A0', ' ').replace('\u202F', ' ')
}

private fun String.decodePermitEntity(): String {
    if (!startsWith("&#")) {
        return Html.fromHtml(this, Html.FROM_HTML_MODE_COMPACT).toString().ifEmpty { this }
    }
    // 숫자 참조의 공백과 개행은 HTML 파서에서 합쳐질 수 있어 문자로 직접 변환한다.
    val hexadecimal = startsWith("&#x", ignoreCase = true)
    val digits = substring(if (hexadecimal) 3 else 2, lastIndex)
    val codePoint = digits.toIntOrNull(if (hexadecimal) 16 else 10) ?: return this
    return when {
        codePoint == 9 || codePoint == 10 || codePoint == 13 -> codePoint.toChar().toString()
        codePoint in 0x20..0x10FFFF && codePoint !in 0xD800..0xDFFF -> String(Character.toChars(codePoint))
        else -> this
    }
}

// 허가 문서 XML을 읽어 문단과 제목에 표시할 텍스트를 얻는다.
private fun readXmlText(
    // XML 태그를 해석해 일반 텍스트로 추출할 허가사항 문서 원문
    document: String,
): String = buildString {
    // 허가사항 XML에서 태그와 본문 텍스트를 읽는 파서.
    val parser = Xml.newPullParser().apply { setInput(StringReader(document)) }
    while (parser.eventType != XmlPullParser.END_DOCUMENT) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> when (parser.name.lowercase()) {
                "section", "article" -> parser.getAttributeValue(null, "title")
                    ?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
                "br" -> appendLine()
            }
            XmlPullParser.TEXT -> {
                // 현재 화면에 표시하거나 비교할 문자열
                val text = parser.text.orEmpty()
                append(if (markupTag.containsMatchIn(text)) text.toHtmlText() else text)
            }
            XmlPullParser.END_TAG -> when (parser.name.lowercase()) {
                "paragraph", "article", "section", "p", "div", "li", "tr" -> appendLine()
                "td", "th" -> append("  |  ")
            }
        }
        parser.next()
    }
}

// 허가사항 HTML의 마크업을 화면에 읽을 수 있는 텍스트로 바꾼다.
private fun String.toHtmlText(): String = Html.fromHtml(
    replace(htmlCellEnd) { "${it.value} | " }.replace(markupLineEnd) { "${it.value}<br>" },
    Html.FROM_HTML_MODE_COMPACT,
).toString()
