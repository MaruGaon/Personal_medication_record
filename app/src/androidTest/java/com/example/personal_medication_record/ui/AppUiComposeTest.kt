package com.example.personal_medication_record.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.example.personal_medication_record.ui.home.HomeScreen
import com.example.personal_medication_record.ui.home.HomeUiState
import com.example.personal_medication_record.ui.home.MedicationUiItem
import com.example.personal_medication_record.ui.home.components.DateSelectorItem
import com.example.personal_medication_record.ui.startup.PermissionGuideScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 권한 안내 화면 및 홈 화면 핵심 상호작용 Compose UI 계측 테스트. */
class AppUiComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun permissionGuideScreen_displaysRequiredAndOptionalPermissionsAndTriggersConfirm() {
        var confirmed = false
        composeRule.setContent {
            MaterialTheme {
                PermissionGuideScreen(
                    showDeniedDialog = false,
                    onConfirm = { confirmed = true },
                    onExitApp = {},
                )
            }
        }

        composeRule.onNodeWithText("약한칸 권한 안내").assertIsDisplayed()
        composeRule.onNodeWithText("필수 접근 권한").assertIsDisplayed()
        composeRule.onNodeWithText("선택 접근 권한").assertIsDisplayed()
        composeRule.onNodeWithText("확인").performClick()

        assertTrue(confirmed)
    }

    @Test
    fun permissionGuideScreen_deniedDialogTriggersAppExitOnConfirm() {
        var exited = false
        composeRule.setContent {
            MaterialTheme {
                PermissionGuideScreen(
                    showDeniedDialog = true,
                    onConfirm = {},
                    onExitApp = { exited = true },
                )
            }
        }

        composeRule.onNodeWithText("서비스 이용 알림").assertIsDisplayed()
        // 다이얼로그의 확인 버튼을 눌러 종료 콜백이 호출되는지 검증한다.
        composeRule.onNodeWithText("확인").performClick()

        assertTrue(exited)
    }

    @Test
    fun homeScreen_pastDateDisablesEditInDetailsDialog() {
        val pastState = HomeUiState(
            dates = listOf(DateSelectorItem("2026-11-25", "수", 25)),
            selectedDateKey = "2026-11-25",
            selectedDateLabel = "2026년 11월 25일 (수)",
            medications = listOf(MedicationUiItem("1", "감기약", "오전 8:00", "1정", recordId = 1L)),
            canChangeIntakeStatus = false,
            canModifyMedications = false,
            todayDateKey = "2026-11-26",
        )
        composeRule.setContent {
            MaterialTheme {
                HomeScreen(
                    uiState = pastState,
                    onDateSelected = {},
                    onAddMedication = {},
                    onEditMedication = {},
                    onDeleteMedication = {},
                )
            }
        }

        composeRule.onNodeWithText("감기약").performTouchInput { longClick() }
        composeRule.onNodeWithText("수정하기").assertIsNotEnabled()
    }

    @Test
    fun homeScreen_todayDateEnablesEditInDetailsDialog() {
        val todayState = HomeUiState(
            dates = listOf(DateSelectorItem("2026-11-26", "목", 26)),
            selectedDateKey = "2026-11-26",
            selectedDateLabel = "2026년 11월 26일 (목)",
            medications = listOf(MedicationUiItem("1", "비타민", "오전 8:00", "1정", recordId = 2L)),
            canChangeIntakeStatus = true,
            canModifyMedications = true,
            todayDateKey = "2026-11-26",
        )
        composeRule.setContent {
            MaterialTheme {
                HomeScreen(
                    uiState = todayState,
                    onDateSelected = {},
                    onAddMedication = {},
                    onEditMedication = {},
                    onDeleteMedication = {},
                )
            }
        }

        composeRule.onNodeWithText("비타민").performTouchInput { longClick() }
        composeRule.onNodeWithText("수정하기").assertIsEnabled()
    }
}
