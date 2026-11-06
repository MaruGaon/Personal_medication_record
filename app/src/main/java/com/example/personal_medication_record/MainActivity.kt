package com.example.personal_medication_record

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.personal_medication_record.data.reminder.MedicationReminderScheduler
import com.example.personal_medication_record.ui.MedicationRoot
import com.example.personal_medication_record.ui.home.HomeViewModel
import com.example.personal_medication_record.ui.home.ReminderPermissionNotice
import com.example.personal_medication_record.ui.history.HistoryViewModel
import com.example.personal_medication_record.ui.startup.DatabaseStartupScreen
import com.example.personal_medication_record.ui.startup.DatabaseStartupState
import com.example.personal_medication_record.ui.startup.DatabaseStartupViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    // Room 복약 일정을 안드로이드 알람과 동기화하는 스케줄러
    @Inject lateinit var medicationReminders: MedicationReminderScheduler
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
    // 시스템 알림 권한 요청과 결과 콜백을 연결하는 실행기
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshReminderPermissions()
    }

    // 시스템이 앱을 시작할 때 호출한다. DB 초기화 상태에 따라 Compose 앱 또는 준비 화면을 연결한다.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as? MedicationApplication)?.preloadCatalog()
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF2F80ED), background = Color(0xFFF7F9FC),
                    surface = Color.White, onSurface = Color(0xFF101827),
                ),
            ) {
                // 앱 초기 준비 진행 상태
                val startup by startupViewModel.state.collectAsStateWithLifecycle()
                if (startup == DatabaseStartupState.READY) {
                    // 필요한 복약 알림 권한을 홈에 안내하는 화면 슬롯
                    val reminderNotice: (@Composable () -> Unit)? = if (notificationsAllowed && exactAlarmsAllowed) {
                        null
                    } else {
                        @Composable {
                            ReminderPermissionNotice(
                                notificationsAllowed = notificationsAllowed,
                                onAction = if (notificationsAllowed) ::requestExactAlarms else ::requestNotifications,
                            )
                        }
                    }
                    MedicationRoot(
                        homeViewModel,
                        historyViewModel,
                        reminderPermissionNotice = reminderNotice,
                    )
                } else {
                    DatabaseStartupScreen(startup, startupViewModel::initialize)
                }
            }
        }
    }

    // 앱이 다시 앞에 보일 때 알림·정확한 알람 권한과 예약을 갱신한다.
    override fun onResume() {
        super.onResume()
        refreshReminderPermissions()
    }

    // 권한 변경 콜백과 화면 복귀 시 시스템 권한을 읽어 홈의 안내 상태와 알림 예약에 반영한다.
    private fun refreshReminderPermissions() {
        notificationsAllowed = medicationReminders.canPostNotifications()
        exactAlarmsAllowed = medicationReminders.canScheduleExact()
        medicationReminders.requestRefresh()
    }

    // 홈의 권한 버튼에서 호출한다. 런타임 요청이 가능한 경우 권한을 요청하고, 그 외에는 앱 알림 설정을 연다.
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
        // 설정
        val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        }
        startActivity(settings)
    }

    // 홈의 정확한 알람 권한 버튼에서 호출한다. 지원 버전에서 시스템의 예약 권한 설정을 연다.
    private fun requestExactAlarms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", packageName, null)))
        }
    }
}

/** 홈 화면 아이콘의 별칭이 꺼져도 복약 화면이 함께 종료되지 않도록 실행 경로를 분리한다. */
class MedicationLauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 아이콘 별칭과 다른 태스크에서 고정된 MainActivity를 열거나 기존 화면으로 돌아간다.
        val mainIntent = Intent.makeMainActivity(ComponentName(this, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(mainIntent)
        finish()
    }
}
