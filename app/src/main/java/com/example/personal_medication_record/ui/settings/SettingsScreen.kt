package com.example.personal_medication_record.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.BuildConfig
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.reminder.MedicationReminderScheduler
import com.example.personal_medication_record.data.settings.AppSettings
import com.example.personal_medication_record.data.settings.AppThemeMode
import com.example.personal_medication_record.data.settings.HomeMedicationSortOrder
import com.example.personal_medication_record.ui.localizedContentDescription
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

// 삼성 One UI 라이트·다크 설정 화면 배경색
private val OneUiBackground: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF000000) else Color(0xFFF6F6F8)
// One UI 카드 표면색
private val OneUiCardSurface: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
// One UI 다이얼로그 표면색
private val OneUiDialogSurface: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF242426) else Color(0xFFFCFCFE)
// One UI 기본 본문·제목 글자색
private val OneUiInk: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFFF5F5F7) else Color(0xFF010102)
// One UI 보조 설명·섹션 헤더 글자색
private val OneUiSecondaryInk: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF9CA3AF) else Color(0xFF6B7280)
// One UI 시그니처 강조 블루
private val OneUiBlue: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF3B9EFF) else Color(0xFF0381FE)
// One UI 카드 내부 구분선 색상
private val OneUiDivider: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF2C2C2E) else Color(0xFFE9ECF1)
// One UI 비활성 스위치 트랙 색상
private val OneUiSwitchOffTrack: Color
    @Composable get() = if (LocalAppDarkTheme.current) Color(0xFF4B5563) else Color(0xFFC7CBD1)

/** Hilt ViewModel과 연결되는 옵션 화면 진입점. */
@Composable
internal fun SettingsScreen(
    // 상단 뒤로가기 버튼이나 시스템 뒤로가기로 옵션 화면을 닫는 콜백
    onBack: () -> Unit,
    // 외부(Scaffold 패딩 등)에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    SettingsContent(
        settings = settings,
        appVersion = BuildConfig.VERSION_NAME,
        onBack = onBack,
        onRepeatIntervalSelected = viewModel::setRepeatIntervalMinutes,
        onLowSupplyAlertDaysSelected = viewModel::setLowSupplyAlertDays,
        onHideMedicationNameChanged = viewModel::setHideMedicationNameInNotification,
        onHomeSortOrderSelected = viewModel::setHomeMedicationSortOrder,
        onThemeModeSelected = viewModel::setThemeMode,
        onOpenLockScreenNotifications = {
            viewModel.prepareNotificationChannel()
            context.openLockScreenNotificationSettings()
        },
        onOpenSystemNotifications = { context.openNotificationSettings() },
        onOpenAppPermissions = { context.openAppDetailsSettings() },
        modifier = modifier,
    )
}

/** 삼성 One UI 스타일(확장형 헤더 + 26dp 둥근 그룹 카드)의 순수 UI 옵션 화면. */
@Composable
internal fun SettingsContent(
    // 화면에 표시할 현재 앱 설정 값(재알림 간격, 남은 기간 알림 기준일, 프라이버시 모드, 홈 정렬 방식)
    settings: AppSettings,
    // '앱 정보' 카드에 표시할 앱 버전 문자열(BuildConfig.VERSION_NAME)
    appVersion: String,
    // 상단 툴바 뒤로가기 버튼 클릭 시 옵션 화면을 닫는 콜백
    onBack: () -> Unit,
    // 재알림 간격 선택 다이얼로그에서 고른 분 단위 값(0이면 사용 안 함)을 저장하는 콜백
    onRepeatIntervalSelected: (Int) -> Unit,
    // 남은 기간 알림 기준일 다중 선택 다이얼로그에서 확정한 일수 집합을 저장하는 콜백
    onLowSupplyAlertDaysSelected: (Set<Int>) -> Unit,
    // '알림 약 이름 숨기기(프라이버시 모드)' 스위치 토글 시 새 상태를 저장하는 콜백
    onHideMedicationNameChanged: (Boolean) -> Unit,
    // 홈 화면 약 목록 정렬 방식 선택 다이얼로그에서 고른 정렬 기준을 저장하는 콜백
    onHomeSortOrderSelected: (HomeMedicationSortOrder) -> Unit,
    // 화면 테마 선택 다이얼로그에서 고른 테마 모드(시스템 설정 / 라이트 / 다크)를 저장하는 콜백
    onThemeModeSelected: (AppThemeMode) -> Unit,
    // '잠금화면 알림 내용 설정' 행 클릭 시 Android 알림 채널 설정(잠금화면 표시) 화면을 여는 콜백
    onOpenLockScreenNotifications: () -> Unit,
    // '시스템 알림 설정' 행 클릭 시 Android 앱 알림 설정 화면을 여는 콜백
    onOpenSystemNotifications: () -> Unit,
    // '앱 권한 설정' 행 클릭 시 Android 앱 상세 설정 화면을 여는 콜백
    onOpenAppPermissions: () -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val collapseThresholdPx = with(density) { 108.dp.toPx() }
    val collapseFraction by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / collapseThresholdPx).coerceIn(0f, 1f)
            }
        }
    }
    var pickingRepeatInterval by rememberSaveable { mutableStateOf(false) }
    var pickingLowSupplyDays by rememberSaveable { mutableStateOf(false) }
    var pickingHomeSortOrder by rememberSaveable { mutableStateOf(false) }
    var pickingThemeMode by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().background(OneUiBackground).testTag("settings_screen"),
    ) {
        // 상단 고정 One UI 툴바(스크롤을 내리면 작은 제목이 서서히 나타난다)
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).localizedContentDescription(stringResource(R.string.back))
                    .testTag("settings_back"),
            ) {
                OneUiBackIcon(OneUiInk, Modifier.size(22.dp))
            }
            Text(
                text = stringResource(R.string.settings_title),
                color = OneUiInk,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp).alpha(collapseFraction),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            // One UI 특유의 여유로운 상단 확장형 제목 영역
            item(key = "expanded_header") {
                Box(
                    modifier = Modifier.fillMaxWidth().height(124.dp).padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        color = OneUiInk,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alpha((1f - collapseFraction * 1.35f).coerceIn(0f, 1f))
                            .semantics { heading() },
                    )
                }
            }

            // 1. 알림 그룹
            item(key = "section_notification") {
                OneUiSectionHeader(stringResource(R.string.settings_section_notification))
                OneUiSettingsCard {
                    OneUiActionRow(
                        title = stringResource(R.string.settings_repeat_interval),
                        subtitle = repeatIntervalLabel(settings.repeatIntervalMinutes),
                        subtitleColor = OneUiBlue,
                        onClick = { pickingRepeatInterval = true },
                        modifier = Modifier.testTag("settings_repeat_interval"),
                    )
                    OneUiItemDivider()
                    OneUiActionRow(
                        title = stringResource(R.string.settings_low_supply_alert),
                        subtitle = lowSupplyAlertDaysLabel(settings.lowSupplyAlertDays),
                        subtitleColor = OneUiBlue,
                        onClick = { pickingLowSupplyDays = true },
                        modifier = Modifier.testTag("settings_low_supply_alert"),
                    )
                    OneUiItemDivider()
                    OneUiSwitchRow(
                        title = stringResource(R.string.settings_hide_medication_name),
                        subtitle = stringResource(R.string.settings_hide_medication_name_desc),
                        checked = settings.hideMedicationNameInNotification,
                        onCheckedChange = onHideMedicationNameChanged,
                        modifier = Modifier.testTag("settings_hide_medication_name"),
                    )
                    OneUiItemDivider()
                    OneUiActionRow(
                        title = stringResource(R.string.settings_lockscreen_notification),
                        subtitle = stringResource(R.string.settings_lockscreen_notification_desc),
                        onClick = onOpenLockScreenNotifications,
                        showChevron = true,
                        modifier = Modifier.testTag("settings_lockscreen_notification"),
                    )
                    OneUiItemDivider()
                    OneUiActionRow(
                        title = stringResource(R.string.settings_system_notification),
                        subtitle = stringResource(R.string.settings_system_notification_desc),
                        onClick = onOpenSystemNotifications,
                        showChevron = true,
                    )
                }
            }

            // 2. 홈 화면 그룹
            item(key = "section_home") {
                Spacer(Modifier.height(20.dp))
                OneUiSectionHeader(stringResource(R.string.settings_section_home))
                OneUiSettingsCard {
                    OneUiActionRow(
                        title = stringResource(R.string.settings_theme_mode),
                        subtitle = themeModeLabel(settings.themeMode),
                        subtitleColor = OneUiBlue,
                        onClick = { pickingThemeMode = true },
                        modifier = Modifier.testTag("settings_theme_mode"),
                    )
                    OneUiItemDivider()
                    OneUiActionRow(
                        title = stringResource(R.string.settings_home_sort_order),
                        subtitle = homeSortOrderLabel(settings.homeMedicationSortOrder),
                        subtitleColor = OneUiBlue,
                        onClick = { pickingHomeSortOrder = true },
                        modifier = Modifier.testTag("settings_home_sort_order"),
                    )
                }
            }

            // 3. 앱 정보 그룹
            item(key = "section_info") {
                Spacer(Modifier.height(20.dp))
                OneUiSectionHeader(stringResource(R.string.settings_section_info))
                OneUiSettingsCard {
                    OneUiActionRow(
                        title = stringResource(R.string.settings_app_permissions),
                        subtitle = stringResource(R.string.settings_app_permissions_desc),
                        onClick = onOpenAppPermissions,
                        showChevron = true,
                    )
                    OneUiItemDivider()
                    OneUiInfoRow(
                        title = stringResource(R.string.settings_app_version),
                        value = appVersion,
                    )
                }
            }
        }
    }

    if (pickingRepeatInterval) {
        OneUiRepeatIntervalDialog(
            selectedMinutes = settings.repeatIntervalMinutes,
            onSelect = { minutes ->
                pickingRepeatInterval = false
                onRepeatIntervalSelected(minutes)
            },
            onDismiss = { pickingRepeatInterval = false },
        )
    }

    if (pickingLowSupplyDays) {
        OneUiLowSupplyDaysDialog(
            initialSelectedDays = settings.lowSupplyAlertDays,
            onConfirm = { days ->
                pickingLowSupplyDays = false
                onLowSupplyAlertDaysSelected(days)
            },
            onDismiss = { pickingLowSupplyDays = false },
        )
    }

    if (pickingHomeSortOrder) {
        OneUiHomeSortOrderDialog(
            selectedOrder = settings.homeMedicationSortOrder,
            onSelect = { order ->
                pickingHomeSortOrder = false
                onHomeSortOrderSelected(order)
            },
            onDismiss = { pickingHomeSortOrder = false },
        )
    }

    if (pickingThemeMode) {
        OneUiThemeModeDialog(
            selectedMode = settings.themeMode,
            onSelect = { mode ->
                pickingThemeMode = false
                onThemeModeSelected(mode)
            },
            onDismiss = { pickingThemeMode = false },
        )
    }
}

@Composable
private fun OneUiSectionHeader(
    // 설정 카드 그룹 상단에 표시할 섹션 제목 문자열
    title: String,
) {
    Text(
        text = title,
        color = OneUiSecondaryInk,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(start = 28.dp, end = 24.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun OneUiSettingsCard(
    // 둥근 설정 카드 내부에 세로로 배치할 설정 항목 Composable 콘텐츠
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        shape = RoundedCornerShape(26.dp),
        color = OneUiCardSurface,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun OneUiItemDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        thickness = 0.8.dp,
        color = OneUiDivider,
    )
}

@Composable
private fun OneUiActionRow(
    // 설정 행의 주 제목 문자열
    title: String,
    // 제목 아래에 표시할 현재 설정값 또는 보조 설명 문자열
    subtitle: String,
    // 설정 행을 눌렀을 때 실행할 동작 콜백
    onClick: () -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 보조 설명 문구에 적용할 글자 색상
    subtitleColor: Color = OneUiSecondaryInk,
    // 오른쪽 끝에 이동 화살표(>)를 표시할지 여부
    showChevron: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = OneUiInk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = subtitleColor, fontSize = 13.sp)
        }
        if (showChevron) {
            Text(
                text = stringResource(R.string.chevron),
                color = OneUiSecondaryInk,
                fontSize = 20.sp,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun OneUiSwitchRow(
    // 스위치 설정 행의 주 제목 문자열
    title: String,
    // 제목 아래에 표시할 기능 설명 문자열
    subtitle: String,
    // 현재 스위치의 켜짐/꺼짐 상태
    checked: Boolean,
    // 행 또는 스위치를 눌러 상태가 바뀔 때 새 Boolean 값을 전달하는 콜백
    onCheckedChange: (Boolean) -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 66.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = OneUiInk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = OneUiSecondaryInk, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = OneUiBlue,
                checkedBorderColor = OneUiBlue,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = OneUiSwitchOffTrack,
                uncheckedBorderColor = OneUiSwitchOffTrack,
            ),
        )
    }
}

@Composable
private fun OneUiInfoRow(
    // 왼쪽에 표시할 정보 항목 이름
    title: String,
    // 오른쪽에 표시할 읽기 전용 정보 값 문자열
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, color = OneUiInk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(value, color = OneUiSecondaryInk, fontSize = 14.sp)
    }
}

@Composable
private fun OneUiRepeatIntervalDialog(
    // 현재 선택되어 있는 재알림 간격(분 단위, 0이면 사용 안 함)
    selectedMinutes: Int,
    // 라디오 항목에서 새 재알림 간격(분)을 선택했을 때 호출하는 콜백
    onSelect: (Int) -> Unit,
    // 취소 버튼이나 바깥 터치로 다이얼로그를 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = OneUiDialogSurface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_repeat_interval_dialog_title),
                        color = OneUiInk,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    AppSettings.SUPPORTED_REPEAT_MINUTES.forEach { minutes ->
                        val selected = minutes == selectedMinutes
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .clickable(role = Role.RadioButton) { onSelect(minutes) }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelect(minutes) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = OneUiBlue,
                                    unselectedColor = OneUiSecondaryInk,
                                ),
                            )
                            Text(
                                text = repeatIntervalLabel(minutes),
                                color = if (selected) OneUiBlue else OneUiInk,
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.cancel),
                                color = OneUiBlue,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiBackIcon(
    // 뒤로가기 화살표 선에 적용할 색상
    tint: Color,
    // 아이콘 크기를 포함한 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val stroke = 2.2.dp.toPx()
        val midY = size.height * 0.5f
        drawLine(tint, Offset(size.width * 0.66f, size.height * 0.16f), Offset(size.width * 0.30f, midY), stroke, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.30f, midY), Offset(size.width * 0.66f, size.height * 0.84f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun repeatIntervalLabel(
    // 화면 문구로 변환할 재알림 간격(분 단위, 0 이하면 사용 안 함)
    minutes: Int,
): String = if (minutes > 0) {
    stringResource(R.string.settings_repeat_interval_minutes, minutes)
} else {
    stringResource(R.string.settings_repeat_interval_off)
}

@Composable
private fun OneUiHomeSortOrderDialog(
    // 현재 선택되어 있는 홈 화면 약 목록 정렬 방식
    selectedOrder: HomeMedicationSortOrder,
    // 정렬 방식을 골랐을 때 선택된 값을 전달하는 콜백
    onSelect: (HomeMedicationSortOrder) -> Unit,
    // 다이얼로그를 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = OneUiDialogSurface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_home_sort_order_dialog_title),
                        color = OneUiInk,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    HomeMedicationSortOrder.entries.forEach { order ->
                        val selected = order == selectedOrder
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                                .clickable(role = Role.RadioButton) { onSelect(order) }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelect(order) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = OneUiBlue,
                                    unselectedColor = OneUiSecondaryInk,
                                ),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = homeSortOrderLabel(order),
                                    color = if (selected) OneUiBlue else OneUiInk,
                                    fontSize = 16.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Text(
                                    text = homeSortOrderDescription(order),
                                    color = OneUiSecondaryInk,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.cancel),
                                color = OneUiBlue,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiLowSupplyDaysDialog(
    // 다이얼로그를 열 때 미리 체크되어 있을 남은 기간 알림 기준일 집합
    initialSelectedDays: Set<Int>,
    // '확인' 버튼 클릭 시 최종 선택한 기준일 집합을 전달하는 콜백
    onConfirm: (Set<Int>) -> Unit,
    // 다이얼로그를 취소하고 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
) {
    var selectedDays by rememberSaveable { mutableStateOf(initialSelectedDays.toIntArray()) }
    val selectedSet = selectedDays.toSet()
    val allSelected = AppSettings.SUPPORTED_LOW_SUPPLY_ALERT_DAYS.all { it in selectedSet }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = OneUiDialogSurface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_low_supply_alert_dialog_title),
                        color = OneUiInk,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    AppSettings.SUPPORTED_LOW_SUPPLY_ALERT_DAYS.forEach { day ->
                        val checked = day in selectedSet
                        val toggle = {
                            selectedDays = (if (checked) selectedSet - day else selectedSet + day).toIntArray()
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .clickable(role = Role.Checkbox, onClick = toggle)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { toggle() },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = OneUiBlue,
                                    uncheckedColor = OneUiSecondaryInk,
                                    checkmarkColor = Color.White,
                                ),
                            )
                            Text(
                                text = stringResource(R.string.settings_low_supply_alert_day_option, day),
                                color = if (checked) OneUiBlue else OneUiInk,
                                fontSize = 16.sp,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                selectedDays = if (allSelected) {
                                    intArrayOf()
                                } else {
                                    AppSettings.SUPPORTED_LOW_SUPPLY_ALERT_DAYS.toIntArray()
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(if (allSelected) R.string.settings_clear_all else R.string.settings_select_all),
                                color = OneUiSecondaryInk,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = onDismiss) {
                                Text(
                                    text = stringResource(R.string.cancel),
                                    color = OneUiSecondaryInk,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            TextButton(onClick = { onConfirm(selectedSet) }) {
                                Text(
                                    text = stringResource(R.string.confirm),
                                    color = OneUiBlue,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun lowSupplyAlertDaysLabel(
    // 화면 요약 문구로 변환할 남은 기간 알림 기준일 집합
    days: Set<Int>,
): String {
    val ordered = AppSettings.SUPPORTED_LOW_SUPPLY_ALERT_DAYS.filter { it in days }
    if (ordered.isEmpty()) return stringResource(R.string.settings_repeat_interval_off)
    val joined = ordered.joinToString(" · ") { "${it}일" }
    return stringResource(R.string.settings_low_supply_alert_summary, joined)
}

@Composable
private fun OneUiThemeModeDialog(
    // 현재 선택되어 있는 앱 화면 테마 모드
    selectedMode: AppThemeMode,
    // 테마 모드를 골랐을 때 선택된 값을 전달하는 콜백
    onSelect: (AppThemeMode) -> Unit,
    // 다이얼로그를 닫을 때 호출하는 콜백
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = OneUiDialogSurface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme_mode_dialog_title),
                        color = OneUiInk,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    AppThemeMode.entries.forEach { mode ->
                        val selected = mode == selectedMode
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .clickable(role = Role.RadioButton) { onSelect(mode) }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelect(mode) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = OneUiBlue,
                                    unselectedColor = OneUiSecondaryInk,
                                ),
                            )
                            Text(
                                text = themeModeLabel(mode),
                                color = if (selected) OneUiBlue else OneUiInk,
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.cancel),
                                color = OneUiBlue,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun themeModeLabel(
    // 화면 문구로 변환할 앱 테마 모드
    mode: AppThemeMode,
): String = when (mode) {
    AppThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
    AppThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
    AppThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
}

@Composable
private fun homeSortOrderLabel(
    // 화면 문구로 변환할 홈 약 목록 정렬 방식
    order: HomeMedicationSortOrder,
): String = when (order) {
    HomeMedicationSortOrder.UNTAKEN_FIRST -> stringResource(R.string.settings_home_sort_untaken_first)
    HomeMedicationSortOrder.SCHEDULED_TIME -> stringResource(R.string.settings_home_sort_scheduled_time)
}

@Composable
private fun homeSortOrderDescription(
    // 선택 다이얼로그에 표시할 보조 설명 대상 정렬 방식
    order: HomeMedicationSortOrder,
): String = when (order) {
    HomeMedicationSortOrder.UNTAKEN_FIRST -> stringResource(R.string.settings_home_sort_untaken_first_desc)
    HomeMedicationSortOrder.SCHEDULED_TIME -> stringResource(R.string.settings_home_sort_scheduled_time_desc)
}

private fun Context.openLockScreenNotificationSettings() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, MedicationReminderScheduler.ChannelId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(channelIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // 기기에서 채널 설정 화면을 지원하지 않으면 앱 알림 설정으로 폴백한다.
        }
    }
    openNotificationSettings()
}

private fun Context.openNotificationSettings() {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    }
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        openAppDetailsSettings()
    }
}

private fun Context.openAppDetailsSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Preview(name = "삼성 One UI 스타일 옵션 화면", showBackground = true, widthDp = 393, heightDp = 780)
@Composable
private fun SettingsScreenPreview() {
    MaterialTheme {
        SettingsContent(
            settings = AppSettings(),
            appVersion = "1.0",
            onBack = {},
            onRepeatIntervalSelected = {},
            onLowSupplyAlertDaysSelected = {},
            onHideMedicationNameChanged = {},
            onHomeSortOrderSelected = {},
            onThemeModeSelected = {},
            onOpenLockScreenNotifications = {},
            onOpenSystemNotifications = {},
            onOpenAppPermissions = {},
        )
    }
}
