package com.example.personal_medication_record.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.personal_medication_record.R
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme

enum class MainTab(/* 화면 표시 문구 리소스 ID */ val labelRes: Int) {
    SEARCH(R.string.search),
    HOME(R.string.tab_home),
    HISTORY(R.string.tab_history),
}

/** 화면 바닥과 여백을 두고 배치하는 하단바. 화면 전환은 호출부의 콜백에 위임한다. */
// 검색·홈·기록의 선택 상태를 표시하고 탭 클릭을 앱 화면 이동 이벤트로 전달한다.
@Composable
fun FloatingBottomNavigationBar(
    // 현재 활성화되어 강조 표시할 메인 하단 탭
    selectedTab: MainTab,
    // 사용자가 하단 탭을 눌렀을 때 전환할 탭을 전달하는 콜백
    onTabSelected: (MainTab) -> Unit,
    // 하단 바 외부 레이아웃을 지정하는 Modifier
    modifier: Modifier = Modifier,
) {
    val isDark = LocalAppDarkTheme.current
    Box(
        modifier = modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Surface(
            color = if (isDark) Color(0xFF1A1F29) else Color.White,
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MainTab.entries.forEach { tab ->
                    // 현재 사용자가 선택한 항목
                    val selected = selectedTab == tab
                    // 배경
                    val background by animateColorAsState(
                        when {
                            selected -> Color(0xFF1677FF)
                            isDark -> Color(0xFF252B37)
                            else -> Color(0xFFF3F5F8)
                        },
                        label = "tabBackground",
                    )
                    // 전경
                    val foreground by animateColorAsState(
                        when {
                            selected -> Color.White
                            isDark -> Color(0xFF9CA3AF)
                            else -> Color(0xFF536074)
                        },
                        label = "tabForeground",
                    )
                    Row(
                        modifier = Modifier.weight(if (selected) 1.3f else 1f)
                            .height(60.dp).clip(RoundedCornerShape(20.dp))
                            .background(background)
                            .selectable(selected = selected, role = Role.Tab, onClick = { onTabSelected(tab) })
                            .testTag("tab_${tab.name.lowercase()}"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(
                                when (tab) {
                                    MainTab.SEARCH -> R.drawable.ic_nav_search
                                    MainTab.HOME -> R.drawable.ic_nav_home
                                    MainTab.HISTORY -> R.drawable.ic_nav_history
                                },
                            ),
                            contentDescription = null,
                            tint = foreground,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(stringResource(tab.labelRes), color = foreground, fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

// 검색·홈·기록이 있는 플로팅 하단 바를 Android Studio에서 미리 보여 준다.
@Preview(showBackground = true, backgroundColor = 0xFFF7F9FC, widthDp = 393)
@Composable
private fun FloatingBottomNavigationBarPreview() {
    FloatingBottomNavigationBar(selectedTab = MainTab.HOME, onTabSelected = {})
}
