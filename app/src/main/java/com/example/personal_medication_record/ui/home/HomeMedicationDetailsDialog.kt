package com.example.personal_medication_record.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.personal_medication_record.R

// 선택 회차의 약 정보를 확인하고, 사용자가 수정하기를 눌렀을 때만 편집으로 이동한다.
@Composable
internal fun HomeMedicationDetailsDialog(
    // 길게 눌러 상세 팝업을 연 홈 복약 카드 정보(대표 이름, 시각, 구성 약 등)
    medication: MedicationUiItem,
    // DB에서 비동기 조회한 첫 복용일과 남은 기간 요약(로딩 중이면 null)
    schedule: MedicationScheduleDetails?,
    // 일정 요약(schedule)을 아직 불러오는 중인지 여부
    isLoading: Boolean,
    // 팝업 바깥 터치, 뒤로가기, '닫기' 버튼으로 팝업을 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
    // '수정하기' 버튼을 눌렀을 때 약 수정 화면으로 이동하는 콜백
    onEdit: () -> Unit,
    // '수정하기' 버튼 활성화 여부(오늘 이후 활성 약일 때만 true)
    canEdit: Boolean = !medication.isArchived,
    // 구성 약 이름별로 약품 사전 매칭 결과(검색어·품목기준코드)를 담은 맵
    searchableMedicines: Map<String, MedicationDetailSearchTarget> = emptyMap(),
    // 사전에 일치한 구성 약을 눌렀을 때 (제품명, 품목기준코드)로 약 상세 정보 화면을 여는 콜백
    onOpenDrugDetail: ((String, String?) -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            HomeMedicationDetailsCard(
                medication = medication,
                schedule = schedule,
                isLoading = isLoading,
                canEdit = canEdit,
                searchableMedicines = searchableMedicines,
                onDismiss = onDismiss,
                onEdit = onEdit,
                onOpenDrugDetail = onOpenDrugDetail,
            )
        }
    }
}

// 상세 본문만 스크롤하고 하단의 닫기와 수정 버튼은 고정한다.
@Composable
private fun HomeMedicationDetailsCard(
    // 상세 카드에 표시할 복약 회차 정보(약 이름, 예정 시각, 구성 약 목록 등)
    medication: MedicationUiItem,
    // DB에서 조회한 첫 복용일과 남은 기간 요약(로딩 중이거나 조회 전이면 null)
    schedule: MedicationScheduleDetails?,
    // 일정 요약을 아직 불러오는 중인지 여부
    isLoading: Boolean,
    // 하단 '수정하기' 버튼을 활성화할지 여부
    canEdit: Boolean,
    // 구성 약 이름별로 약품 사전 검색 대상(제품명·품목기준코드)을 매핑한 맵
    searchableMedicines: Map<String, MedicationDetailSearchTarget>,
    // '닫기' 버튼을 눌렀을 때 팝업을 닫는 콜백
    onDismiss: () -> Unit,
    // '수정하기' 버튼을 눌렀을 때 편집 화면으로 이동하는 콜백
    onEdit: () -> Unit,
    // 사전에 일치하는 구성 약을 탭했을 때 (검색어, 품목기준코드)로 약 상세 화면을 여는 콜백
    onOpenDrugDetail: ((String, String?) -> Unit)?,
) {
    // 일정 조회 중이거나 조회할 데이터가 없을 때 표시할 안내.
    val placeholder = stringResource(
        if (isLoading) R.string.medication_loading else R.string.home_no_medication_details,
    )
    // 앱 테마의 기본 색과 서체를 상세 카드에도 사용한다.
    val colors = MaterialTheme.colorScheme
    // 상세 카드의 제목·본문·라벨에 사용할 Material 3 서체 세트
    val typography = MaterialTheme.typography
    // 상단 일정 요약과 용량 배지에 사용하는 연한 강조 배경색
    val accentBackground = colors.primary.copy(alpha = 0.09f).compositeOver(colors.surface)
    // 강조 라벨과 수정 버튼 배경에 사용하는 진한 강조색
    val accentInk = colors.onSurface.copy(alpha = 0.24f).compositeOver(colors.primary)
    // 구성약 목록과 닫기 버튼에 사용하는 중립 배경색
    val neutralBackground = colors.onSurface.copy(alpha = 0.05f).compositeOver(colors.surface)
    // 상세 카드 내부 섹션과 하단 버튼에 공통 적용할 모서리 둥글기
    val sectionShape = RoundedCornerShape(18.dp)

    Surface(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = colors.surface,
        shadowElevation = 12.dp,
    ) {
        Column(Modifier.padding(20.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.home_details_title), color = accentInk,
                            style = typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(medication.name, style = typography.headlineSmall, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() })
                    }
                    Surface(color = accentBackground, shape = sectionShape) {
                        Image(
                            painter = painterResource(R.drawable.home_medication_capsule_v1),
                            contentDescription = null,
                            modifier = Modifier.padding(8.dp).size(42.dp),
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = sectionShape,
                    color = accentBackground,
                    contentColor = colors.onSurface,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.home_details_remaining_period, schedule?.remainingPeriod ?: placeholder),
                            style = typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.home_details_first_taken, schedule?.firstTakenDate ?: placeholder),
                            style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        Text(stringResource(R.string.home_details_scheduled_time, medication.timeLabel),
                            style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        medication.takenTimeLabel?.let { time ->
                            Text(stringResource(R.string.home_details_taken_time, time),
                                style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.home_details_items), style = typography.titleSmall,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                        if (medication.detailItems.isNotEmpty()) {
                            Text(stringResource(R.string.ingredient_count, medication.detailItems.size),
                                color = colors.onSurfaceVariant, style = typography.labelLarge)
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = sectionShape,
                        color = neutralBackground,
                        contentColor = colors.onSurface,
                    ) {
                        Column {
                            if (medication.detailItems.isEmpty()) {
                                Text(stringResource(R.string.home_no_medication_details),
                                    modifier = Modifier.padding(14.dp), color = colors.onSurfaceVariant,
                                    style = typography.bodyMedium)
                            }
                            medication.detailItems.forEach { item ->
                                val searchTarget = searchableMedicines[item.name.trim()]
                                val canOpenDetail = searchTarget != null && onOpenDrugDetail != null
                                val rowModifier = if (searchTarget != null && onOpenDrugDetail != null) {
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = stringResource(R.string.home_details_open_drug_info),
                                        ) { onOpenDrugDetail(searchTarget.query, searchTarget.itemSeq) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                } else {
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
                                }
                                Row(
                                    modifier = rowModifier,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item.name,
                                        modifier = Modifier.weight(1f),
                                        style = typography.bodyMedium,
                                        color = if (canOpenDetail) accentInk else colors.onSurface,
                                        fontWeight = if (canOpenDetail) FontWeight.Medium else FontWeight.Normal,
                                    )
                                    Surface(color = accentBackground, contentColor = colors.onSurface,
                                        shape = RoundedCornerShape(12.dp)) {
                                        Text(item.doseLabel, style = typography.labelLarge,
                                            modifier = Modifier.widthIn(max = 96.dp).padding(horizontal = 10.dp, vertical = 5.dp))
                                    }
                                    if (canOpenDetail) {
                                        Text(
                                            text = stringResource(R.string.chevron),
                                            color = accentInk,
                                            style = typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(onClick = onDismiss, shape = sectionShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = neutralBackground, contentColor = colors.onSurface,
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.close))
                }
                Button(onClick = onEdit, enabled = canEdit, shape = sectionShape,
                    colors = ButtonDefaults.buttonColors(containerColor = accentInk, contentColor = colors.surface),
                    modifier = Modifier.weight(1.4f).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.home_details_edit))
                }
            }
        }
    }
}

@Preview(name = "홈 복약 상세", showBackground = true, widthDp = 393)
@Composable
private fun HomeMedicationDetailsDialogPreview() {
    MaterialTheme {
        HomeMedicationDetailsCard(
            medication = MedicationUiItem(
                id = "preview", recordId = 1L, name = "아침 약", timeLabel = "오전 8:00",
                doseLabel = "2종", isTaken = true, takenTimeLabel = "오전 8:12",
                detailItems = listOf(MedicationDetailItem("감기약", "1정"), MedicationDetailItem("비타민", "1캡슐")),
            ),
            schedule = MedicationScheduleDetails("2026년 11월 3일 (화)", "5일 · 2026년 11월 13일 (금)까지"),
            isLoading = false,
            canEdit = true,
            searchableMedicines = mapOf("감기약" to MedicationDetailSearchTarget("감기약", "200000001")),
            onDismiss = {},
            onEdit = {},
            onOpenDrugDetail = { _, _ -> },
        )
    }
}
