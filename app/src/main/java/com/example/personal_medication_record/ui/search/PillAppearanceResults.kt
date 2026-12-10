package com.example.personal_medication_record.ui.search

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.catalog.PillAppearanceFilters
import com.example.personal_medication_record.domain.catalog.PillAppearanceMatch
import java.util.UUID

// 낱알 특징 조건으로 조회한 페이지와 상세 검색 확인 팝업을 표시한다. 상세를 열어도 목록의 상태를 유지한다.
@Composable
internal fun PillAppearanceResults(
    // 낱알 DB 조회에 적용할 식별문자·색상·모양·제형 등 검색 조건
    filters: PillAppearanceFilters,
    // 뒤로가기 버튼이나 시스템 뒤로가기로 검색 조건 화면으로 돌아가는 콜백
    onBack: () -> Unit,
    // 화면 루트 레이아웃에 적용할 Modifier
    modifier: Modifier = Modifier,
) {
    // 현재 열어 본 검색 결과 페이지 번호
    var pageNumber by rememberSaveable { mutableIntStateOf(1) }
    // 낱알 DB 조회와 페이지 캐시를 관리한다.
    val model: DrugSearchViewModel = hiltViewModel()
    // 상세 화면을 다녀오거나 기기가 회전해도 같은 검색으로 유지한다.
    val sessionId = rememberSaveable { UUID.randomUUID().toString() }
    // 상세 검색 확인 팝업에서 사용자 선택을 기다리는 제품
    var pendingProduct by remember { mutableStateOf<PillAppearanceMatch?>(null) }
    // 상세 조회에 사용할 확정 제품명과 품목기준코드
    var detailRequest by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    // 현재 페이지
    val currentPage = pageNumber
    // 가로 스크롤
    val horizontalScroll = key(currentPage) { rememberScrollState() }
    // 세로 스크롤
    val verticalScroll = key(currentPage) { rememberLazyListState() }
    // 현재 세션과 페이지에 해당하는 검색 응답
    val pageRequest = SearchRequest(sessionId, filters, currentPage)
    // ViewModel의 낱알 DB 조회 상태를 현재 화면에서 관찰한다.
    val search by model.appearance.state.collectAsStateWithLifecycle()
    // 현재 필터와 페이지가 일치하는 응답만 결과 표에 전달한다.
    val result = search.result.takeIf { search.request == pageRequest }
    LaunchedEffect(model, pageRequest) { model.appearance.load(pageRequest) }
    // 목록을 닫을 때 현재 검색의 조회와 캐시를 정리한다.
    val leaveResults = {
        model.appearance.close(sessionId)
        onBack()
    }
    BackHandler(onBack = leaveResults)
    // 사용자가 확인 버튼으로 확정해 허가 상세 조회에 넘길 제품 요청.
    val request = detailRequest
    if (request != null) {
        // name는 현재 항목을 표시하거나 조회할 때 사용하는 이름 · itemSeq는 식약처 품목기준코드. 낱알 정보와 약품 사전을 연결하는 키
        val (name, itemSeq) = request
        DrugPermitResultScreen(
            query = name,
            onBack = { detailRequest = null },
            modifier = modifier,
            preferredItemSeq = itemSeq,
        )
        return
    }

    pendingProduct?.let { product ->
        AlertDialog(
            onDismissRequest = { pendingProduct = null },
            title = { Text(stringResource(R.string.pill_search_confirmation)) },
            text = { Text(product.name) },
            confirmButton = {
                TextButton(onClick = {
                    pendingProduct = null
                    detailRequest = product.name to product.itemSeq
                }) { Text(stringResource(R.string.yes)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingProduct = null }) { Text(stringResource(R.string.no)) }
            },
        )
    }

    // 현재 낱알 검색 조건과 페이지 번호에 맞는 결과 목록.
    val page = result?.getOrNull()
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = leaveResults) { Text(stringResource(R.string.back_arrow)) }
                Text(stringResource(R.string.pill_search_results), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (page != null && page.matches.isNotEmpty()) {
                Text(
                    stringResource(R.string.pill_results_help),
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PillResultsTable(
                    matches = page.matches,
                    loadPhoto = model::loadPhoto,
                    horizontalScroll = horizontalScroll,
                    verticalScroll = verticalScroll,
                    onLongPress = { pendingProduct = it },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    when {
                        result == null -> CircularProgressIndicator()
                        page == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.pill_results_error))
                            TextButton(onClick = { model.appearance.load(pageRequest, retry = true) }) { Text(stringResource(R.string.retry)) }
                        }
                        else -> Text(stringResource(R.string.pill_results_empty))
                    }
                }
            }
            if (result != null && (currentPage > 1 || page?.hasNext == true)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { pageNumber-- }, enabled = currentPage > 1) { Text(stringResource(R.string.previous)) }
                    Text(stringResource(R.string.page_number, currentPage))
                    TextButton(onClick = { pageNumber++ }, enabled = page?.hasNext == true) { Text(stringResource(R.string.next)) }
                }
            }
        }
    }
}

// 식별 이미지 열의 너비(dp)
private val PhotoWidth = 124.dp
// 앞·뒷면 식별 표시 한 열의 너비(dp)
private val ImprintWidth = 72.dp
// 제형 열의 너비(dp)
private val FormWidth = 132.dp
// 크기 항목 한 열의 너비(dp)
private val DimensionWidth = 64.dp
// 제품명·성분명 열의 너비(dp)
private val ProductWidth = 232.dp
// 회사명 열의 너비(dp)
private val CompanyWidth = 136.dp
// 색상 열의 너비(dp)
private val ColorWidth = 104.dp
// 가로 스크롤이 적용되는 결과 표 전체의 너비(dp)
private val TableWidth = PhotoWidth + ProductWidth + CompanyWidth + ImprintWidth * 2 +
    ColorWidth + FormWidth + DimensionWidth * 3

// 낱알 검색의 사진·제품명·회사명·식별표시·색·제형·크기를 스크롤 가능한 표로 그린다.
@Composable
private fun PillResultsTable(
    // 현재 페이지에 표로 표시할 낱알 검색 일치 결과 목록
    matches: List<PillAppearanceMatch>,
    // 낱알 사진과 식별 마크 URL을 Bitmap으로 비동기 로드하는 함수
    loadPhoto: suspend (String) -> Bitmap?,
    // 표 전체의 가로 스크롤 상태
    horizontalScroll: ScrollState,
    // 결과 행 목록 LazyColumn의 세로 스크롤 상태
    verticalScroll: LazyListState,
    // 결과 행을 길게 눌렀을 때 상세 검색 확인 팝업을 띄울 낱알 항목을 전달하는 콜백
    onLongPress: (PillAppearanceMatch) -> Unit,
    // 표 컨테이너 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    Column(modifier.horizontalScroll(horizontalScroll).width(TableWidth)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp).background(MaterialTheme.colorScheme.surfaceVariant),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillTableText(stringResource(R.string.pill_identification_image), PhotoWidth, heading = true)
            PillTableText(stringResource(R.string.product_and_ingredient), ProductWidth, heading = true, textAlign = TextAlign.Start)
            PillTableText(stringResource(R.string.manufacturer), CompanyWidth, heading = true)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PillTableText(stringResource(R.string.pill_identification_mark), ImprintWidth * 2, heading = true)
                Row {
                    PillTableText(stringResource(R.string.imprint_front), ImprintWidth)
                    PillTableText(stringResource(R.string.imprint_back), ImprintWidth)
                }
            }
            PillTableText(stringResource(R.string.colors), ColorWidth, heading = true)
            PillTableText(stringResource(R.string.dosage_form), FormWidth, heading = true)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PillTableText(stringResource(R.string.pill_dimensions), DimensionWidth * 3, heading = true)
                Row {
                    PillTableText(stringResource(R.string.pill_length), DimensionWidth)
                    PillTableText(stringResource(R.string.pill_width), DimensionWidth)
                    PillTableText(stringResource(R.string.pill_thickness), DimensionWidth)
                }
            }
        }
        HorizontalDivider()
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = verticalScroll,
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            items(matches) { match ->
                // 낱알 검색 결과 행을 길게 눌렀을 때의 접근성 설명
                val detailsLabel = stringResource(R.string.pill_details_description, match.name)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 78.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .pointerInput(match, onLongPress) {
                            detectTapGestures(onLongPress = { onLongPress(match) })
                        }
                        .semantics {
                            onLongClick(label = detailsLabel) {
                                onLongPress(match)
                                true
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(PhotoWidth).padding(8.dp), contentAlignment = Alignment.Center) {
                        PillTablePhoto(
                            match.imageUrl, loadPhoto, stringResource(R.string.pill_photo_description, match.name),
                            Modifier.size(width = 108.dp, height = 60.dp),
                            showPlaceholder = true,
                        )
                    }
                    Column(Modifier.width(ProductWidth).padding(horizontal = 8.dp, vertical = 10.dp)) {
                        Text(match.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            match.ingredient ?: stringResource(R.string.pill_ingredient_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    PillTableText(match.manufacturer, CompanyWidth)
                    ImprintCell(match.frontImprint, match.frontMarkUrl, stringResource(R.string.imprint_front), loadPhoto)
                    ImprintCell(match.backImprint, match.backMarkUrl, stringResource(R.string.imprint_back), loadPhoto)
                    PillTableText(match.colors.joinToString(" / "), ColorWidth)
                    PillTableText(match.dosageForm, FormWidth)
                    PillTableText(match.longAxis, DimensionWidth)
                    PillTableText(match.shortAxis, DimensionWidth)
                    PillTableText(match.thickness, DimensionWidth)
                }
                HorizontalDivider()
            }
        }
    }
}

// 특징 검색 결과의 공용 표 셀에 열 너비와 정렬을 적용한다.
@Composable
private fun PillTableText(
    // 셀에 표시할 문자열(null이거나 비어 있으면 빈 값 기호 표시)
    text: String?,
    // 이 열에 고정 적용할 가로 너비(dp)
    width: Dp,
    // 표 헤더 셀인지 여부(true이면 굵은 제목 스타일 적용)
    heading: Boolean = false,
    // 셀 내부 텍스트의 가로 정렬 방식
    textAlign: TextAlign = TextAlign.Center,
) {
    Text(
        text?.takeIf { it.isNotBlank() } ?: stringResource(R.string.empty_value),
        Modifier.width(width).padding(horizontal = 6.dp, vertical = 3.dp),
        textAlign = textAlign,
        style = if (heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
        fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal,
    )
}

// 낱알의 앞면 또는 뒷면 식별문자와 마크 이미지를 표시한다.
@Composable
private fun ImprintCell(
    // 낱알의 해당 면에 새겨진 식별문자(없으면 null)
    imprint: String?,
    // 낱알의 해당 면에 새겨진 마크 이미지 URL(없으면 null)
    markUrl: String?,
    // 접근성 설명에 포함할 면 구분 문구(앞면 또는 뒷면)
    side: String,
    // 마크 이미지 URL을 Bitmap으로 비동기 로드하는 함수
    loadPhoto: suspend (String) -> Bitmap?,
) {
    Column(Modifier.width(ImprintWidth), horizontalAlignment = Alignment.CenterHorizontally) {
        PillTablePhoto(markUrl, loadPhoto, stringResource(R.string.pill_mark_description, side), Modifier.size(23.dp))
        // 현재 화면에 표시하거나 비교할 문자열
        val text = imprint?.takeIf { it.isNotBlank() }
        if (text != null || markUrl.isNullOrBlank()) {
            PillTableText(text ?: stringResource(R.string.no_value), ImprintWidth)
        }
    }
}

// 특징 검색 표의 사진과 식별 마크를 캐시 로더에서 받아 표시한다.
@Composable
private fun PillTablePhoto(
    // 표시할 낱알 사진 또는 마크 이미지 URL
    url: String?,
    // 이미지 URL을 Bitmap으로 비동기 로드하는 함수
    loadPhoto: suspend (String) -> Bitmap?,
    // 이미지 접근성용 콘텐츠 설명 문자열
    description: String,
    // 이미지 크기 등 레이아웃을 지정하는 Modifier
    modifier: Modifier,
    // 이미지가 없거나 로딩 중일 때 빈 자리 표시자 박스를 그릴지 여부
    showPlaceholder: Boolean = false,
) {
    // 표의 낱알 이미지 셀에서 검증 후 로더에 넘길 URL.
    val address = url?.trim()?.takeIf { it.isNotEmpty() }
    // 비트맵
    val bitmap by key(address) {
        produceState<Bitmap?>(null) { value = address?.let { loadPhoto(it) } }
    }
    // 표의 약 이미지나 마크로 표시할 다운로드 또는 캐시 비트맵.
    val photo = bitmap
    if (photo != null) {
        Image(
            remember(photo) { photo.asImageBitmap() }, description, modifier,
            contentScale = ContentScale.Fit,
        )
    } else if (showPlaceholder) {
        Box(
            modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.empty_value), style = MaterialTheme.typography.bodySmall) }
    }
}
