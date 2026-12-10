package com.example.personal_medication_record.ui.medication

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.ui.localizedContentDescription
import java.util.Locale

// 입력 양식 파란색
internal val FormBlue = Color(0xFF2566ED)
// 입력 양식 글자색
internal val FormInk = Color(0xFF17265B)
// 입력 양식 테두리
internal val FormBorder = Color(0xFFDCE1ED)

// 대표 이름과 개별 약 이름에 사용하는 공통 OutlinedTextField를 그린다.
@Composable
internal fun MedicationNameField(
    // 입력란에 표시할 현재 약 이름 문자열
    value: String,
    // 사용자가 입력값을 바꿀 때 새 문자열을 전달하는 콜백
    onValueChange: (String) -> Unit,
    // 입력란이 비어 있을 때 표시할 힌트 문구
    placeholder: String,
    // 입력란 라벨과 접근성 설명에 사용할 문구
    description: String,
    // 입력란 왼쪽에 표시할 아이콘 종류
    icon: AddFormIconType,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 입력란 오른쪽 삭제 버튼 클릭 시 호출할 콜백(null이면 버튼 숨김)
    onRemove: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, singleLine = true,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp).semantics { contentDescription = description },
        textStyle = TextStyle(fontSize = 16.sp, color = FormInk),
        label = { Text(description) },
        placeholder = { Text(placeholder, fontSize = 15.sp, color = Color(0xFF737B91)) },
        leadingIcon = { AddFormIcon(icon, Color(0xFF96A1BB), Modifier.size(24.dp)) },
        trailingIcon = if (onRemove != null) {
            { IconButton(onClick = onRemove, modifier = Modifier.localizedContentDescription(stringResource(R.string.delete_medication_name))) {
                AddFormIcon(AddFormIconType.CLOSE, Color(0xFF8793AA), Modifier.size(16.dp))
            } }
        } else null,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = FormBlue, unfocusedBorderColor = FormBorder,
            focusedLabelColor = FormBlue, unfocusedLabelColor = Color(0xFF667085),
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, cursorColor = FormBlue),
    )
}

// 약 등록에서는 복용 일수, 수정에서는 추가·차감하거나 기간으로 전환할 복용 일수를 입력받는다.
@Composable
internal fun MedicationSupplyDaysField(
    // 입력란에 표시할 복용 일수 문자열(숫자 또는 빈 문자열)
    value: String,
    // 입력 값이 바뀔 때 숫자 문자열을 초안에 반영하는 콜백
    onValueChange: (String) -> Unit,
    // 입력 결과 예정 회차 수가 최대 허용치(3,000회)를 초과해 오류를 표시할지 여부
    exceedsIntakeLimit: Boolean,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
    // 약 수정 화면인지 여부(false면 신규 등록용 복용 일수 입력)
    isEditing: Boolean = false,
    // 계속 복용 약을 수정 중인지 여부(true면 기간 지정 전환용 라벨·안내 표시)
    isOngoingEdit: Boolean = false,
    // 기간 지정 약 수정에서 '일수 빼기' 모드가 선택되었는지 여부(false면 일수 추가)
    subtractMode: Boolean = false,
    // '일수 추가 / 일수 빼기' 모드 전환 버튼을 눌렀을 때 새 모드(true=빼기)를 전달하는 콜백
    onSubtractModeChanged: ((Boolean) -> Unit)? = null,
    // 현재 모드에서 입력 가능한 최대 일수(0이면 입력란 비활성화 및 사유 안내 표시)
    maxDays: Int = MedicationRegistration.MAX_SUPPLY_DAYS,
) {
    // 토스트 안내 표시에 사용하는 안드로이드 컨텍스트
    val context = LocalContext.current
    // 연속 입력 시 이전 토스트가 대기열에 쌓이지 않도록 직전 토스트를 보관해 즉시 교체한다.
    var activeToast by remember { mutableStateOf<Toast?>(null) }
    DisposableEffect(Unit) {
        onDispose { activeToast?.cancel() }
    }
    val isSubtracting = isEditing && !isOngoingEdit && subtractMode
    val canInputDays = maxDays > 0
    // 일수나 예정 회차 수가 허용 범위를 벗어났을 때 표시할 안내
    val error = when {
        value.isNotEmpty() && (!canInputDays || (value.toIntOrNull() ?: 0) !in 1..maxDays) ->
            stringResource(R.string.supply_days_invalid, maxDays.coerceAtLeast(1))
        exceedsIntakeLimit -> stringResource(R.string.supply_intake_limit, MedicationRegistration.MAX_INTAKE_COUNT)
        else -> null
    }
    // 입력 가능 일수가 0일 때 입력칸 비활성화 이유를 안내하는 문구
    val limitNotice = if (!canInputDays) {
        if (isSubtracting) stringResource(R.string.edit_subtract_supply_days_empty)
        else stringResource(R.string.supply_days_max, MedicationRegistration.MAX_SUPPLY_DAYS)
    } else null
    val labelRes = when {
        !isEditing -> R.string.supply_days
        isOngoingEdit -> R.string.edit_ongoing_supply_days
        isSubtracting -> R.string.edit_subtract_supply_days
        else -> R.string.edit_add_supply_days
    }
    val placeholderRes = when {
        !isEditing -> R.string.supply_days_hint
        isOngoingEdit -> R.string.edit_ongoing_supply_days_hint
        isSubtracting -> R.string.edit_subtract_supply_days_hint
        else -> R.string.edit_add_supply_days_hint
    }
    val descriptionRes = when {
        !isEditing -> R.string.supply_days_description
        isOngoingEdit -> R.string.edit_ongoing_supply_days
        isSubtracting -> R.string.edit_subtract_supply_days
        else -> R.string.edit_add_supply_days
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isEditing && !isOngoingEdit && onSubtractModeChanged != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SupplyDaysModeButton(
                    label = stringResource(R.string.edit_supply_days_add_mode),
                    selected = !subtractMode,
                    onClick = { onSubtractModeChanged(false) },
                    modifier = Modifier.weight(1f).testTag("supply_days_mode_add"),
                )
                SupplyDaysModeButton(
                    label = stringResource(R.string.edit_supply_days_subtract_mode),
                    selected = subtractMode,
                    onClick = { onSubtractModeChanged(true) },
                    modifier = Modifier.weight(1f).testTag("supply_days_mode_subtract"),
                )
            }
        }
        OutlinedTextField(
            value = value,
            enabled = canInputDays,
            onValueChange = { input ->
                if (!canInputDays) {
                    onValueChange("")
                    return@OutlinedTextField
                }
                // 붙여 넣은 숫자가 정수 범위를 넘는 경우도 일수 상한으로 보정한다.
                val exceedsMax = input.isNotEmpty() && input.all { it in '0'..'9' } &&
                    (input.toIntOrNull() ?: Int.MAX_VALUE) > maxDays
                if (exceedsMax) {
                    onValueChange(maxDays.toString())
                    val toastRes = if (isSubtracting) R.string.edit_subtract_supply_days_max else R.string.supply_days_max
                    activeToast?.cancel()
                    activeToast = Toast.makeText(context, context.getString(toastRes, maxDays), Toast.LENGTH_SHORT).apply {
                        show()
                    }
                } else {
                    onValueChange(input)
                }
            },
            singleLine = true,
            label = { Text(stringResource(labelRes)) },
            placeholder = {
                Text(stringResource(placeholderRes), fontSize = 15.sp, color = Color(0xFF737B91))
            },
            suffix = { Text(stringResource(R.string.supply_days_suffix)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = error != null,
            supportingText = (error ?: limitNotice)?.let { message -> { Text(message) } },
            textStyle = TextStyle(fontSize = 16.sp, color = FormInk),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .localizedContentDescription(stringResource(descriptionRes))
                .testTag("medication_supply_days"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = FormBlue, unfocusedBorderColor = FormBorder,
                focusedLabelColor = FormBlue, unfocusedLabelColor = Color(0xFF667085),
                focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, cursorColor = FormBlue),
        )
    }
}

// 약 수정 화면에서 복용 일수 추가·빼기 모드를 전환하는 선택 버튼이다.
@Composable
private fun SupplyDaysModeButton(
    // 버튼 중앙에 표시할 모드 이름(예: 일수 추가, 일수 빼기)
    label: String,
    // 현재 이 모드가 선택되어 있는지 여부
    selected: Boolean,
    // 선택되지 않은 상태에서 버튼을 눌렀을 때 모드를 전환하는 콜백
    onClick: () -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = selected, role = Role.RadioButton, onValueChange = { if (!selected) onClick() }),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) FormBlue else Color(0xFFF3F6FB),
        border = BorderStroke(1.dp, if (selected) FormBlue else FormBorder),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else Color(0xFF52627A),
            )
        }
    }
}

// 개별 약의 1회 복용량과 정·포·캡슐 단위 선택을 그린다.
@Composable
internal fun MedicationDoseField(
    // 현재 복용량·단위·유효성 정보를 담은 개별 약 입력 상태
    input: MedicationNameInput,
    // 복용량 입력 문자열이 바뀔 때 호출하는 콜백
    onValueChange: (String) -> Unit,
    // 단위 드롭다운에서 정·포·캡슐 중 하나를 선택했을 때 호출하는 콜백
    onUnitChanged: (String) -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    // 약의 1회 복용량 입력을 검증했을 때 오류인지 여부.
    val invalid = input.doseAmount.isNotEmpty() && !input.hasValidDose
    // 단위 화면 표시 문구
    val unitLabel = doseUnitLabelRes(input.doseUnit)?.let { stringResource(it) } ?: input.doseUnit
    // 단위 목록 펼쳐진
    var unitsExpanded by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = input.doseAmount, onValueChange = onValueChange, singleLine = true,
        label = { Text(stringResource(R.string.dose_count)) },
        trailingIcon = {
            Box {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { unitsExpanded = true }
                        .padding(horizontal = 8.dp)
                        .localizedContentDescription(stringResource(R.string.dose_unit_description, unitLabel))
                        .testTag("medicine_unit_${input.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(unitLabel, color = FormBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    AddFormIcon(AddFormIconType.DOWN, FormBlue, Modifier.size(12.dp))
                }
                DropdownMenu(expanded = unitsExpanded, onDismissRequest = { unitsExpanded = false }) {
                    MedicationDoseUnits.forEach { unit ->
                        DropdownMenuItem(
                            text = { Text(doseUnitLabelRes(unit)?.let { stringResource(it) } ?: unit) },
                            onClick = { onUnitChanged(unit); unitsExpanded = false },
                            modifier = Modifier.testTag("medicine_unit_${input.id}_option_$unit"),
                        )
                    }
                }
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = invalid,
        supportingText = if (invalid) { { Text(stringResource(R.string.dose_positive)) } } else null,
        textStyle = TextStyle(fontSize = 16.sp, color = FormInk),
        modifier = modifier.heightIn(min = 64.dp).localizedContentDescription(stringResource(R.string.dose_count_description, unitLabel)),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = FormBlue, unfocusedBorderColor = FormBorder,
            focusedLabelColor = FormBlue, unfocusedLabelColor = Color(0xFF667085),
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, cursorColor = FormBlue),
    )
}

// 약 등록·수정에서 일요일부터 토요일까지 복용 요일을 고르는 버튼을 그린다.
@Composable
internal fun WeekdaySelector(
    // 현재 선택되어 있는 복용 요일 집합
    selected: Set<MedicationWeekday>,
    // 요일 버튼을 눌렀을 때 선택 상태를 토글할 요일을 전달하는 콜백
    onToggle: (MedicationWeekday) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        MedicationWeekday.entries.forEach { day ->
            // 약 입력 폼에서 해당 요일을 현재 복용일로 골랐는지 여부.
            val checked = day in selected
            Box(
                modifier = Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (checked) Color(0xFFD9E7FF) else Color.White)
                    .border(1.dp, if (checked) Color(0xFFA8C9FF) else FormBorder, RoundedCornerShape(12.dp))
                    .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(day) })
                    .localizedContentDescription(stringResource(R.string.weekday_full, stringResource(day.labelRes)))
                    .testTag("weekday_${day.isoDay}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(day.labelRes), fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    color = if (checked) Color(0xFF174FD1) else Color(0xFF58617B),
                    modifier = Modifier.clearAndSetSemantics {})
            }
        }
    }
}

// 약 등록·수정의 복용 시간 한 행에서 시·분 선택과 제거 이벤트를 연결한다.
@Composable
internal fun MedicationTimeRow(
    // 행 식별자와 현재 시·분 값을 담은 복용 시간 입력 상태
    input: MedicationTimeInput,
    // 시 또는 분 드롭다운에서 새 시각을 골랐을 때 호출하는 콜백
    onTimeChanged: (MedicationTime) -> Unit,
    // 이 복용 시간 행을 삭제할 때 호출하는 콜백(null이면 삭제 버튼 숨김)
    onRemove: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TimeDropdown(input.time.hour, 0..23, stringResource(R.string.hour_unit), "hour_${input.id}",
            onSelected = { onTimeChanged(input.time.copy(hour = it)) }, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.time_separator), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = FormInk)
        TimeDropdown(input.time.minute, 0..59, stringResource(R.string.minute_unit), "minute_${input.id}",
            onSelected = { onTimeChanged(input.time.copy(minute = it)) }, modifier = Modifier.weight(1f))
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp).localizedContentDescription(stringResource(R.string.delete_intake_time))) {
                AddFormIcon(AddFormIconType.CLOSE, Color(0xFF8793AA), Modifier.size(16.dp))
            }
        }
    }
}

// 복용 시간 행이 사용하는 시 또는 분 선택 메뉴를 그린다.
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun TimeDropdown(
    // 현재 선택되어 있는 시(0~23) 또는 분(0~59) 숫자
    value: Int,
    // 드롭다운 목록에 표시할 선택 가능 숫자 범위
    range: IntRange,
    // 입력란 라벨과 접근성 설명에 사용할 단위 문자열(시/분)
    unit: String,
    // 테스트 태그 생성에 사용할 필드 식별 문자열
    tag: String,
    // 드롭다운에서 새 시 또는 분 값을 선택했을 때 호출하는 콜백
    onSelected: (Int) -> Unit,
    // 외부에서 전달하는 레이아웃 Modifier
    modifier: Modifier,
) {
    // 시간 또는 단위 선택 메뉴를 열어 둔 상태.
    var expanded by remember { mutableStateOf(false) }
    // 약 입력 요소의 포커스를 정리하는 Compose 관리자.
    val focus = LocalFocusManager.current
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { focus.clearFocus(); expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = String.format(Locale.ROOT, "%02d", value), onValueChange = {},
            readOnly = true, singleLine = true,
            label = { Text(unit) },
            textStyle = TextStyle(fontSize = 25.sp, fontWeight = FontWeight.Bold, color = FormInk),
            trailingIcon = { AddFormIcon(AddFormIconType.DOWN, Color(0xFF8A93AF), Modifier.size(16.dp)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .localizedContentDescription(stringResource(R.string.time_picker_description, unit, value, unit)).testTag("time_$tag"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = FormBlue, unfocusedBorderColor = FormBorder,
                focusedLabelColor = FormBlue, unfocusedLabelColor = Color(0xFF667085),
                focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 280.dp).widthIn(min = 96.dp)) {
            range.forEach { option ->
                DropdownMenuItem(
                    text = { Text(String.format(Locale.ROOT, "%02d", option)) },
                    onClick = { onSelected(option); expanded = false },
                    modifier = Modifier.testTag("${tag}_option_$option"),
                )
            }
        }
    }
}

// 약 등록·수정에서 복용 시간을 하나 더 추가하는 버튼을 표시한다.
@Composable
internal fun AddTimeButton(
    // 복용 시간 추가 버튼을 눌렀을 때 새 시간 행을 추가하는 콜백
    onClick: () -> Unit,
) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFFEBF2FF))
        .clickable(role = Role.Button, onClick = onClick)
        .localizedContentDescription(stringResource(R.string.add_intake_time)).testTag("add_time"), contentAlignment = Alignment.Center) {
        AddFormIcon(AddFormIconType.PLUS, FormBlue, Modifier.size(26.dp))
    }
}

// 약 등록·수정에 새 약 이름·복용량 묶음을 추가하는 버튼을 그린다.
@Composable
internal fun AddMedicineButton(
    // 약 추가 버튼을 눌렀을 때 새 개별 약 입력 카드를 추가하는 콜백
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFF6F9FF))
        .drawBehind {
            // 너비
            val width = 1.5.dp.toPx()
            drawRoundRect(Color(0xFFCDDEFF), Offset(width / 2, width / 2),
                Size(size.width - width, size.height - width), CornerRadius(18.dp.toPx()),
                style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx()))))
        }
        .clickable(role = Role.Button, onClick = onClick)
        .localizedContentDescription(stringResource(R.string.add_medication_group_description)).testTag("add_medicine"), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AddFormIcon(AddFormIconType.PLUS, FormBlue, Modifier.size(24.dp))
            Text(stringResource(R.string.add_medication_input), color = FormBlue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

internal enum class AddFormIconType { BACK, PENCIL, PILL, DOWN, PLUS, CLOSE, CAMERA, IMAGE }

// 약 등록과 수정의 입력란 및 버튼에서 쓸 간단한 그림 아이콘을 그린다.
@Composable
internal fun AddFormIcon(
    // 그릴 아이콘의 종류
    type: AddFormIconType,
    // 아이콘 선과 도형에 적용할 색상
    color: Color,
    // 아이콘 크기를 포함한 레이아웃 Modifier
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        // 처리 영역의 너비
        val w = size.width
        // 처리 영역의 높이
        val h = size.height
        // 약 추가 양식 아이콘에 사용하는 선의 두께.
        val stroke = 2.2.dp.toPx()
        // 양식 아이콘을 그릴 때 기준 좌표의 선을 실제 Canvas 크기에 맞춘다.
        fun line(
            // 선 시작점의 가로 비율(0f~1f)
            x1: Float,
            // 선 시작점의 세로 비율(0f~1f)
            y1: Float,
            // 선 끝점의 가로 비율(0f~1f)
            x2: Float,
            // 선 끝점의 세로 비율(0f~1f)
            y2: Float,
        ) =
            drawLine(color, Offset(w * x1, h * y1), Offset(w * x2, h * y2), stroke, StrokeCap.Round)
        when (type) {
            AddFormIconType.BACK -> { line(.7f, .1f, .3f, .5f); line(.3f, .5f, .7f, .9f) }
            AddFormIconType.DOWN -> { line(.15f, .35f, .5f, .7f); line(.5f, .7f, .85f, .35f) }
            AddFormIconType.PLUS -> { line(.5f, .05f, .5f, .95f); line(.05f, .5f, .95f, .5f) }
            AddFormIconType.CLOSE -> { line(.15f, .15f, .85f, .85f); line(.85f, .15f, .15f, .85f) }
            AddFormIconType.CAMERA -> {
                drawRoundRect(color, Offset(w * .08f, h * .28f), Size(w * .84f, h * .59f),
                    CornerRadius(w * .09f), style = Stroke(stroke))
                line(.28f, .28f, .36f, .12f)
                line(.36f, .12f, .64f, .12f)
                line(.64f, .12f, .72f, .28f)
                drawCircle(color, radius = w * .17f, center = Offset(w * .5f, h * .57f), style = Stroke(stroke))
                drawCircle(color, radius = w * .025f, center = Offset(w * .78f, h * .42f))
            }
            AddFormIconType.IMAGE -> {
                drawRoundRect(color, Offset(w * .08f, h * .12f), Size(w * .84f, h * .76f),
                    CornerRadius(w * .08f), style = Stroke(stroke))
                drawCircle(color, radius = w * .07f, center = Offset(w * .3f, h * .35f))
                line(.12f, .74f, .38f, .49f); line(.38f, .49f, .55f, .65f)
                line(.55f, .65f, .7f, .46f); line(.7f, .46f, .88f, .68f)
            }
            AddFormIconType.PENCIL -> {
                line(.12f, .7f, .7f, .12f); line(.7f, .12f, .88f, .3f); line(.88f, .3f, .3f, .88f)
                line(.3f, .88f, .08f, .92f); line(.08f, .92f, .12f, .7f); line(.58f, .24f, .76f, .42f)
            }
            AddFormIconType.PILL -> rotate(42f) {
                drawRoundRect(color, Offset(w * .26f, h * .04f), Size(w * .48f, h * .92f),
                    CornerRadius(w * .24f), style = Stroke(stroke))
                drawLine(color, Offset(w * .26f, h * .5f), Offset(w * .74f, h * .5f), stroke)
            }
        }
    }
}
