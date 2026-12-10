package com.example.personal_medication_record.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.personal_medication_record.R

// 홈 화면에서 복약 알림에 필요한 시스템 권한 상태와 설정 이동 버튼을 보여 준다.
@Composable
internal fun ReminderPermissionNotice(
    // 알림 권한이 허용되어 있는지 여부(true이면 정확한 알람 권한 안내, false이면 알림 권한 안내 표시)
    notificationsAllowed: Boolean,
    // 안내 배너의 설정 이동 버튼을 눌렀을 때 권한 설정 화면을 여는 콜백
    onAction: () -> Unit,
) {
    // 현재 복약 알림에 부족한 권한 또는 시스템 설정을 설명하는 문구.
    val message = if (notificationsAllowed) R.string.reminder_exact_permission_help
        else R.string.reminder_notification_permission_help
    // 홈 알림 안내에서 관련 시스템 설정을 여는 콜백.
    val action = if (notificationsAllowed) R.string.reminder_enable_exact
        else R.string.reminder_enable_notifications
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp)) {
            Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(action))
            }
        }
    }
}
