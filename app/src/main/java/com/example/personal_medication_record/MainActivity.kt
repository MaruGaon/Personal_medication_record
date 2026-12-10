package com.example.personal_medication_record

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.data.reminder.MedicationReminderScheduler
import com.example.personal_medication_record.data.settings.AppSettingsRepository
import com.example.personal_medication_record.ui.MedicationRoot
import com.example.personal_medication_record.ui.home.HomeViewModel
import com.example.personal_medication_record.ui.history.HistoryViewModel
import com.example.personal_medication_record.ui.startup.DatabaseStartupScreen
import com.example.personal_medication_record.ui.startup.DatabaseStartupState
import com.example.personal_medication_record.ui.startup.DatabaseStartupViewModel
import com.example.personal_medication_record.ui.startup.PermissionGuideScreen
import com.example.personal_medication_record.ui.theme.LocalAppDarkTheme
import com.example.personal_medication_record.ui.theme.MedicationAppTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    // Room 복약 일정을 안드로이드 알람과 동기화하는 스케줄러
    @Inject lateinit var medicationReminders: MedicationReminderScheduler
    // 앱 테마 등 사용자 옵션 설정을 제공하는 저장소
    @Inject lateinit var appSettings: AppSettingsRepository
    // 개인 복약 DB 초기화 상태를 관리하는 ViewModel
    private val startupViewModel: DatabaseStartupViewModel by viewModels()
    // 홈 날짜 선택과 복약 목록 상태를 관리하는 ViewModel
    private val homeViewModel: HomeViewModel by viewModels()
    // 월별 복약 통계와 최근 복용 기록을 관리하는 ViewModel
    private val historyViewModel: HistoryViewModel by viewModels()
    // 시스템에 복약 알림을 표시할 수 있는지 여부
    private var notificationsAllowed by mutableStateOf(false)
    // 정확한 시각으로 알람을 예약할 수 있는지 여부
    private var exactAlarmsAllowed by mutableStateOf(false)
    // 필수 권한이 거부되어 서비스 이용 불가 종료 팝업을 띄울지 여부
    private var showRequiredPermissionDeniedDialog by mutableStateOf(false)
    // 시스템 알림 권한 요청과 결과 콜백을 연결하는 실행기
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshReminderPermissions()
        if (!notificationsAllowed) {
            showRequiredPermissionDeniedDialog = true
        } else if (!exactAlarmsAllowed) {
            requestExactAlarms()
        }
    }
    // 시스템 알림 설정 화면에서 돌아왔을 때 허용 여부를 재확인하는 실행기
    private val notificationSettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshReminderPermissions()
        if (!notificationsAllowed) {
            showRequiredPermissionDeniedDialog = true
        } else if (!exactAlarmsAllowed) {
            requestExactAlarms()
        }
    }
    // 시스템 정확한 알람 설정 화면에서 돌아왔을 때 허용 여부를 재확인하는 실행기
    private val exactAlarmSettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshReminderPermissions()
        if (!exactAlarmsAllowed) {
            showRequiredPermissionDeniedDialog = true
        }
    }

    // 시스템이 앱을 시작할 때 호출한다. DB 초기화와 필수 권한 허용 상태에 따라 화면을 분기한다.
    override fun onCreate(
        // 시스템이 이전 액티비티 상태를 복원할 때 전달하는 번들(최초 실행이면 null)
        savedInstanceState: Bundle?,
    ) {
        super.onCreate(savedInstanceState)
        (application as? MedicationApplication)?.preloadCatalog()
        // 첫 프레임부터 권한 상태를 반영해 이미 허용된 경우 권한 안내 화면이 깜빡이지 않게 한다.
        notificationsAllowed = medicationReminders.canPostNotifications()
        exactAlarmsAllowed = medicationReminders.canScheduleExact()
        enableEdgeToEdge()
        setContent {
            val settings by appSettings.settings.collectAsStateWithLifecycle()
            MedicationAppTheme(themeMode = settings.themeMode) {
                val isDark = LocalAppDarkTheme.current
                LaunchedEffect(isDark) {
                    val barStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }
                // 앱 초기 준비 진행 상태
                val startup by startupViewModel.state.collectAsStateWithLifecycle()
                if (startup != DatabaseStartupState.READY) {
                    DatabaseStartupScreen(startup, startupViewModel::initialize)
                } else if (!notificationsAllowed || !exactAlarmsAllowed) {
                    PermissionGuideScreen(
                        showDeniedDialog = showRequiredPermissionDeniedDialog,
                        onConfirm = ::requestRequiredPermissions,
                        onExitApp = ::finishAffinity,
                    )
                } else {
                    MedicationRoot(
                        homeViewModel,
                        historyViewModel,
                        reminderPermissionNotice = null,
                    )
                }
            }
        }
    }

    // 앱이 다시 앞에 보일 때 알림·정확한 알람 권한과 예약을 갱신한다.
    override fun onResume() {
        super.onResume()
        refreshReminderPermissions()
    }

    // 권한 변경 콜백과 화면 복귀 시 시스템 권한을 읽어 권한 안내 상태와 알림 예약에 반영한다.
    private fun refreshReminderPermissions() {
        notificationsAllowed = medicationReminders.canPostNotifications()
        exactAlarmsAllowed = medicationReminders.canScheduleExact()
        if (notificationsAllowed && exactAlarmsAllowed) {
            showRequiredPermissionDeniedDialog = false
        }
        medicationReminders.requestRefresh()
    }

    // 권한 안내 화면의 확인 버튼에서 호출한다. 미허용된 필수 권한(알림 → 정확한 알람)을 순서대로 요청한다.
    private fun requestRequiredPermissions() {
        if (!notificationsAllowed) {
            requestNotifications()
        } else if (!exactAlarmsAllowed) {
            requestExactAlarms()
        }
    }

    // 알림 권한 런타임 요청이 가능하면 팝업을 띄우고, 그 외에는 앱 알림 설정 화면을 연다.
    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // 앱 설정 저장소
            val preferences = getPreferences(MODE_PRIVATE)
            // 실제로 요청한 값 또는 요청이 발생했는지 추적하는 상태
            val requested = "notification_permission_requested"
            if (!preferences.getBoolean(requested, false) ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                preferences.edit { putBoolean(requested, true) }
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        // 시스템 알림 설정 화면 인텐트
        val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        }
        try {
            notificationSettingsLauncher.launch(settings)
        } catch (_: ActivityNotFoundException) {
            showRequiredPermissionDeniedDialog = true
        }
    }

    // 정확한 알람 권한 설정 화면을 연다. 지원 버전이 아니면 즉시 허용 상태로 갱신한다.
    private fun requestExactAlarms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                exactAlarmSettingsLauncher.launch(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", packageName, null)),
                )
            } catch (_: ActivityNotFoundException) {
                showRequiredPermissionDeniedDialog = true
            }
        } else {
            refreshReminderPermissions()
        }
    }
}

/** 홈 화면 아이콘의 별칭이 꺼져도 복약 화면이 함께 종료되지 않도록 실행 경로를 분리한다. */
class MedicationLauncherActivity : Activity() {
    override fun onCreate(
        // 시스템이 이전 액티비티 상태를 복원할 때 전달하는 번들(최초 실행이면 null)
        savedInstanceState: Bundle?,
    ) {
        super.onCreate(savedInstanceState)
        // 아이콘 별칭과 다른 태스크에서 고정된 MainActivity를 열거나 기존 화면으로 돌아간다.
        val mainIntent = Intent.makeMainActivity(ComponentName(this, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(mainIntent)
        finish()
    }
}
