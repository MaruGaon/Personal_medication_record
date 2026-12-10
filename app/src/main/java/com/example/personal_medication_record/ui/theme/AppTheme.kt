package com.example.personal_medication_record.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.personal_medication_record.data.settings.AppThemeMode

/** 앱 옵션(시스템 설정 / 라이트 / 다크)이 반영된 현재 다크 테마 여부. */
val LocalAppDarkTheme = compositionLocalOf { false }

private val AppLightColorScheme = lightColorScheme(
    primary = Color(0xFF2F80ED),
    onPrimary = Color.White,
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF101827),
    surface = Color.White,
    onSurface = Color(0xFF101827),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF52627A),
    outline = Color(0xFFDCE1ED),
)

private val AppDarkColorScheme = darkColorScheme(
    primary = Color(0xFF5CA4FF),
    onPrimary = Color(0xFF0A192F),
    background = Color(0xFF0E1117),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF1A1F29),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF252B37),
    onSurfaceVariant = Color(0xFFA0AEC0),
    outline = Color(0xFF343C4C),
)

/** 선택된 테마 모드에 따라 라이트/다크 MaterialTheme과 LocalAppDarkTheme을 제공한다. */
@Composable
fun MedicationAppTheme(
    // 사용자가 옵션에서 선택한 화면 테마 모드(시스템 설정 / 라이트 / 다크)
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    // 테마가 적용될 하위 컴포저블 콘텐츠
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    CompositionLocalProvider(LocalAppDarkTheme provides isDark) {
        MaterialTheme(
            colorScheme = if (isDark) AppDarkColorScheme else AppLightColorScheme,
            content = content,
        )
    }
}
