package com.example.personal_medication_record.ui.startup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.personal_medication_record.R

// Room DB를 여는 동안 준비 화면을 표시하고 실패 시 재시도 이벤트를 전달한다.
@Composable
fun DatabaseStartupScreen(
    // Room DB 초기화·마이그레이션의 현재 진행 상태(로딩·준비 완료·실패)
    state: DatabaseStartupState,
    // DB 열기 실패 시 '다시 시도' 버튼을 눌렀을 때 초기화를 재시도하는 콜백
    onRetry: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            if (state == DatabaseStartupState.FAILED) {
                Text(stringResource(R.string.storage_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            } else {
                CircularProgressIndicator()
                Text(stringResource(R.string.storage_preparing))
            }
        }
    }
}
