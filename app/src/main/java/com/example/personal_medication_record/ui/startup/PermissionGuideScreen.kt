package com.example.personal_medication_record.ui.startup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.personal_medication_record.R

// 앱 필수·선택 접근 권한을 안내하고, 확인 클릭 시 시스템 권한 요청을 시작하는 화면.
@Composable
internal fun PermissionGuideScreen(
    // 필수 권한이 거부되어 앱 종료 안내 팝업을 띄울지 여부
    showDeniedDialog: Boolean,
    // 하단 '확인' 버튼을 눌렀을 때 시스템 권한 요청 흐름을 시작하는 콜백
    onConfirm: () -> Unit,
    // 뒤로가기 또는 필수 권한 거부 팝업 확인 시 앱을 종료하는 콜백
    onExitApp: () -> Unit,
    // 화면 루트 레이아웃에 적용할 Modifier
    modifier: Modifier = Modifier,
) {
    // 권한 안내 화면에서 뒤로가기를 누르면 필수 권한 없이 진입하지 않고 앱을 종료한다.
    BackHandler(onBack = onExitApp)

    // 권한 안내 소제목·확인 버튼에 공통으로 사용하는 브랜드 강조색
    val accentBlue = Color(0xFF2F80ED)
    // 본문 제목과 권한 이름에 사용하는 어두운 글자색
    val inkPrimary = Color(0xFF1F2937)
    // 권한 설명 문구에 사용하는 보조 회색 글자색
    val inkSecondary = Color(0xFF4B5563)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.permission_guide_title),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary,
                )
                Text(
                    text = stringResource(R.string.permission_guide_subtitle),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = inkSecondary,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(R.string.permission_required_section),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentBlue,
                )
                PermissionGuideRow(
                    name = stringResource(R.string.permission_notification_name),
                    description = stringResource(R.string.permission_notification_desc),
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                )
                PermissionGuideRow(
                    name = stringResource(R.string.permission_exact_alarm_name),
                    description = stringResource(R.string.permission_exact_alarm_desc),
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(R.string.permission_optional_section),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentBlue,
                )
                PermissionGuideRow(
                    name = stringResource(R.string.permission_camera_name),
                    description = stringResource(R.string.permission_camera_desc),
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                )
            }
        }

        Button(
            onClick = onConfirm,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RectangleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = accentBlue,
                contentColor = Color.White,
            ),
        ) {
            Text(
                text = stringResource(R.string.confirm),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    if (showDeniedDialog) {
        // 필수 권한 거부 시 안내 문구를 보여 주고 확인을 누르면 앱을 종료한다.
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
            shape = RoundedCornerShape(12.dp),
            containerColor = Color.White,
            title = {
                Text(
                    text = stringResource(R.string.permission_denied_dialog_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.permission_denied_dialog_message),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = inkSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = onExitApp) {
                    Text(
                        text = stringResource(R.string.confirm),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentBlue,
                    )
                }
            },
        )
    }
}

// 개별 접근 권한의 이름과 사용 목적을 2열 형태로 배치한다.
@Composable
private fun PermissionGuideRow(
    // 왼쪽 열에 표시할 권한 이름(예: 알림, 알람 및 리마인더, 카메라)
    name: String,
    // 오른쪽 열에 표시할 해당 권한의 사용 목적 설명
    description: String,
    // 권한 이름에 적용할 기본 진한 글자색
    inkPrimary: Color,
    // 권한 설명 문구에 적용할 보조 회색 글자색
    inkSecondary: Color,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "·  $name",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = inkPrimary,
            modifier = Modifier.width(96.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = description,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = inkSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}

// Android Studio에서 권한 안내 화면 기본 상태를 미리 확인한다.
@Preview(name = "권한 안내 화면", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun PermissionGuideScreenPreview() {
    MaterialTheme {
        PermissionGuideScreen(showDeniedDialog = false, onConfirm = {}, onExitApp = {})
    }
}

// Android Studio에서 필수 권한 거부 시 종료 팝업 상태를 미리 확인한다.
@Preview(name = "필수 권한 거부 알림", showBackground = true, widthDp = 393, heightDp = 760)
@Composable
private fun PermissionGuideDeniedPreview() {
    MaterialTheme {
        PermissionGuideScreen(showDeniedDialog = true, onConfirm = {}, onExitApp = {})
    }
}
