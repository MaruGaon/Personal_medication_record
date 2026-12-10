package com.example.personal_medication_record.data.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.example.personal_medication_record.MainActivity
import com.example.personal_medication_record.R
import com.example.personal_medication_record.data.local.MedicationScheduleWorker
import com.example.personal_medication_record.data.local.dao.MedicationDao
import com.example.personal_medication_record.data.local.entity.IntakeRecordEntity
import com.example.personal_medication_record.data.settings.AppSettingsRepository
import com.example.personal_medication_record.domain.medication.MedicationRegistration
import com.example.personal_medication_record.domain.medication.MedicationSchedule
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// 회차 문구의 기본 크기와 알림 한 번당 증가폭(sp)
private const val RepeatBaseTextSize = 16
private const val RepeatTextSizeStep = 2
// 접힌 알림에서 큰 글자가 아래 줄을 가리지 않도록 적용하는 상한(sp)
private const val RepeatMaxTextSize = 24
// 마지막 표시 시각 키와 구분하기 위한 알림 횟수 키 접두부
private const val RepeatCountPrefix = "repeat_count:"
// 복약 회차별 태그와 함께 쓰는 알림 번호
private const val NotificationId = 1
// 남은 복용 일수 안내 알림에 사용하는 별도 알림 번호
private const val LowSupplyNotificationId = 2
// 남은 복용 일수 중복 알림 방지를 위한 설정 키 접두부
private const val LowSupplyNotifiedPrefix = "low_supply:"
// 마지막으로 일정을 보충한 날짜를 저장하는 설정 키
private const val ReconciledDate = "last_reconciled_date"

@Singleton
class MedicationReminderScheduler @Inject constructor(
    // 안드로이드 리소스와 시스템 서비스에 접근하는 컨텍스트
    @param:ApplicationContext private val context: Context,
    // 예약할 회차를 조회하고 지난 미복용 회차를 보충하는 Room DAO
    private val dao: MedicationDao,
    // 사용자가 옵션 화면에서 지정한 알림·아이콘 설정 저장소
    private val settingsRepository: AppSettingsRepository,
) {
    // 기기의 AlarmManager. 복약 시각, 다음 날 첫 알림과 자정 갱신을 등록한다.
    private val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
    // 복약 알림을 표시하거나 취소하는 안드로이드 시스템 서비스
    private val notifications = requireNotNull(context.getSystemService(NotificationManager::class.java))
    // 복용 일정별 마지막 알림 시각과 표시 횟수 및 일정 보충 기준 날짜를 저장한다.
    private val preferences = context.getSharedPreferences("medication_reminders", Context.MODE_PRIVATE)
    // 화면이 닫혀도 DB 저장 직후 예약을 갱신할 수 있는 앱 단위 작업 범위
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // 복약 DB 변경과 알림·아이콘 갱신을 순서대로 적용하는 앱 단위 잠금
    private val refreshLock = Mutex()
    // 갱신 중에 들어온 일반 요청은 하나로 합쳐 최신 DB를 다시 읽는다.
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    // 프라이버시 모드 전환 등 알림 문구 즉시 교체가 필요한 경우 표시 중인 알림을 다시 그리도록 표시한다.
    private val pendingRestore = AtomicBoolean(false)

    init {
        scope.launch {
            refreshRequests.consumeEach {
                try {
                    refresh(restoreNotifications = pendingRestore.getAndSet(false))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e("MedicationReminder", "Could not refresh reminder alarms", error)
                    MedicationScheduleWorker.enqueueRecovery(context)
                }
            }
        }
    }

    // MainActivity와 알림 갱신에서 알림 권한·앱 설정·채널 차단 상태를 확인한다.
    fun canPostNotifications(): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                notifications.getNotificationChannel(ChannelId)?.importance != NotificationManager.IMPORTANCE_NONE)

    // 권한 안내와 예약 방식 결정에 사용할 정확한 알람 허용 여부를 읽는다.
    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    // 복약 등록·수정·삭제·상태 전환 또는 화면 복귀에서 갱신 작업을 요청한다.
    fun requestRefresh(
        // 현재 표시 중인 미복용 알림의 내용도 즉시 다시 그릴지 여부
        restoreNotifications: Boolean = false,
    ) {
        if (restoreNotifications) pendingRestore.set(true)
        refreshRequests.trySend(Unit)
    }

    // 알림용 목록을 읽은 뒤 표시하기까지 다른 곳에서 해당 목록을 변경하지 않도록 한다.
    internal suspend fun <T> withScheduleLock(
        // 알림 갱신 락 안에서 실행할 DB 변경 작업
        change: suspend () -> T,
    ): T =
        refreshLock.withLock { change() }

    // 복용 완료 직후 남은 복용 기간이 사용자가 선택한 기준일(14·7·5·3·1일 중)에 해당하면 안내 알림을 표시한다.
    internal suspend fun notifyLowSupplyIfNeeded(
        // 방금 복용 완료된 회차 ID
        recordId: Long,
        // 남은 복용 일수 계산의 기준이 되는 오늘 날짜(yyyy-MM-dd)
        today: String,
    ) = withContext(Dispatchers.IO) {
        try {
            val alertDays = settingsRepository.current().lowSupplyAlertDays
            if (alertDays.isEmpty()) return@withContext
            if (!canPostNotifications()) return@withContext
            val record = dao.getIntake(recordId)?.record ?: return@withContext
            if (record.takenAt == null || record.cancelledAt != null) return@withContext
            val overview = dao.getScheduleOverview(recordId, today) ?: return@withContext
            if (overview.deletedAt != null) return@withContext
            if (overview.supplyDays == null || overview.supplyDays == MedicationRegistration.ONGOING_SUPPLY_DAYS) {
                return@withContext
            }
            if (overview.totalIntakeCount?.let { overview.completedIntakeCount >= it } == true) {
                return@withContext
            }
            val lastPendingDate = overview.lastPendingDate ?: return@withContext
            val remainingDays = remainingCalendarDays(today, lastPendingDate) ?: return@withContext
            if (remainingDays.toInt() !in alertDays) return@withContext

            val notifiedKey = "$LowSupplyNotifiedPrefix${record.groupId}:$remainingDays"
            if (preferences.getString(notifiedKey, null) == lastPendingDate) return@withContext

            ensureChannel()
            showLowSupplyNotification(record.groupId, record.groupNameSnapshot, remainingDays)
            preferences.edit { putString(notifiedKey, lastPendingDate) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("MedicationReminder", "Could not show low supply notification", error)
        }
    }

    // Room에서 기준일의 미복용 회차를 읽어 알림을 표시하거나 취소한다. 자정 보충과 다음 알림 시각을 계산하며 동시에 한 갱신만 실행한다.
    suspend fun refresh(
        // 재부팅 복구 등으로 기존 미복용 알림을 강제로 다시 표시할지 여부
        restoreNotifications: Boolean = false,
        // 날짜 변경 여부와 무관하게 일정 보충을 강제 실행할지 여부
        reconcile: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            // 이번 갱신에서 도래 여부와 반복 예약을 판정하는 기준 시각(ms)
            val now = System.currentTimeMillis()
            // 이전 날짜의 미복용과 오늘 알림 대상을 구분하는 기기 현지 날짜
            val today = MedicationSchedule.dateAt(now)
            // 강제 보충 요청이거나 오늘 날짜로 아직 보충을 실행하지 않았으면 일정 보충을 수행한다.
            val needsReconcile = reconcile || preferences.getString(ReconciledDate, null) != today
            if (needsReconcile) {
                dao.reconcileSchedules(now)
            }

            // 오늘 날짜 기준 아직 복용 완료·취소되지 않은 알림 대상 회차 목록
            val pendingRecords = dao.getPendingReminders(today)
            // 당일 알림의 종료 시각이자 다음 날짜 일정 갱신 예약 시각(ms)
            val midnight = MedicationSchedule.nextMidnightAfter(now)
            // 날짜와 시각을 문자열로 변환하거나 해석하는 포맷터
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
            // 권한과 채널 설정을 확인한 알림 표시 가능 여부
            val mayNotify = canPostNotifications()
            // 오늘 미복용 회차와 각 예정 시각 목록
            val pending = pendingRecords.mapNotNull { record ->
                format.parse("${record.scheduledDate} ${record.scheduledTime}")?.time?.let { record to it }
            }
            val settings = settingsRepository.current()
            val repeatIntervalMs = settings.repeatIntervalMinutes * 60_000L
            // 현재 시각까지 복용 예정 시각이 이미 도래한 미복용 회차 목록
            val due = pending.filter { (_, time) -> time <= now }
            // 오늘 복용 시각이 된 미완료 회차가 있으면 주홍색 아이콘으로 전환한다.
            try {
                updateLauncherIcon(due.isNotEmpty())
            } catch (error: RuntimeException) {
                Log.w("MedicationReminder", "Could not switch launcher icon", error)
            }
            // 현재 시각까지 복용 시간이 지났고 완료되지 않은 알림 태그 집합
            val dueTags = if (mayNotify) due.map { (record, _) -> notificationTag(record.id) }.toSet() else emptySet()

            // DB가 삭제·완료·날짜 변경을 반영하면 이전 알림과 반복 상태도 함께 정리한다.
            val obsoleteTags = preferences.all.filter { (tag, value) ->
                value is Long && tag.startsWith(TagPrefix) && tag !in dueTags
            }.keys
            for (tag in obsoleteTags) {
                notifications.cancel(tag, NotificationId)
            }
            // 이미 표시된 알림 중 DB에서 더 이상 유효하지 않은 복약 알림을 찾는다.
            for (active in notifications.activeNotifications) {
                // 시스템에 표시 중인 알림이 어느 복약 회차인지 구분하는 태그
                val tag = active.tag
                if (active.id == NotificationId && tag?.startsWith(TagPrefix) == true && tag !in dueTags) {
                    notifications.cancel(tag, NotificationId)
                }
            }

            // 오늘 이후 DB에 저장된 첫 미복용 회차
            val nextDay = dao.getNextDayReminder(today)
            // 다음 날짜의 첫 복약 시각에 알림과 아이콘을 갱신한다.
            val nextDayWake = nextDay?.let { format.parse("${it.scheduledDate} ${it.scheduledTime}")?.time }
            // 오늘 복약 시각과 재알림 시각 중 다음 갱신 시각(ms)
            var nextWake: Long? = null
            if (dueTags.isNotEmpty()) ensureChannel()
            // 오늘의 미복용 회차와 각각의 예정 시각을 확인한다.
            for ((record, time) in pending) {
                // 이 회차의 다음 알림 예약 시각(ms)
                val nextForRecord = if (time > now) {
                    // 알림을 꺼도 복용 시각이 되면 아이콘을 갱신해야 한다.
                    time
                } else {
                    if (!mayNotify) continue
                    // 같은 회차의 알림을 교체하고 표시 시각을 조회하는 공통 태그
                    val tag = notificationTag(record.id)
                    // 이 회차의 알림을 마지막으로 표시한 시각(ms)
                    val lastShown = preferences.getLong(tag, 0)
                    // 재알림이 켜져 있을 때 마지막 표시 시각에 설정된 간격을 더한 예약 시각(ms)
                    val repeatAt = if (repeatIntervalMs > 0L) lastShown + repeatIntervalMs else Long.MAX_VALUE
                    if (restoreNotifications || lastShown < time || lastShown > now || repeatAt <= now) {
                        // 기존 버전에서 표시 시각만 저장된 알림은 한 번 표시한 것으로 이어받는다.
                        val countKey = RepeatCountPrefix + tag
                        val previousCount = preferences.getInt(countKey, if (lastShown > 0L) 1 else 0)
                        // 실제 알림을 새로 표시할 때만 회차를 올린다.
                        val count = previousCount + 1
                        showNotification(record, midnight - now, count)
                        preferences.edit {
                            putLong(tag, now)
                            putInt(countKey, count)
                        }
                        if (repeatIntervalMs > 0L) now + repeatIntervalMs else midnight
                    } else {
                        repeatAt
                    }
                }
                if (nextForRecord < midnight) {
                    nextWake = minOf(nextWake ?: nextForRecord, nextForRecord)
                }
            }

            // 당일 갱신과 다음 날짜의 첫 복약 갱신을 독립적으로 예약한다.
            scheduleWake(ActionRefresh, nextWake)
            scheduleWake(ActionNextDay, nextDayWake)
            // 반복 기간의 마지막 복용일이 지나도 다음 기간을 만들 때까지 자정 갱신을 유지한다.
            // Doze 모드에서 자정 보충·연장과 런처 아이콘 복구가 수 시간 지연되지 않도록 AllowWhileIdle 경로로 예약한다.
            val needsMidnight = pendingRecords.isNotEmpty() || nextDay != null || dao.hasActiveOngoingSchedules()
            scheduleWake(ActionMidnight, midnight.takeIf { needsMidnight })
            preferences.edit {
                if (needsReconcile) putString(ReconciledDate, today)
                for (tag in obsoleteTags) {
                    remove(tag)
                    remove(RepeatCountPrefix + tag)
                }
            }
        }
    }

    // 실행 화면과 분리된 런처 별칭 중 오늘의 상태에 해당하는 하나만 활성화한다.
    private fun updateLauncherIcon(
        // 오늘 도래한 미복용 회차가 남아 있는지 여부
        hasPending: Boolean,
    ) {
        // 런처 activity-alias의 활성 상태를 조회·변경할 패키지 매니저
        val manager = context.packageManager
        // 설치 후 저장된 활성 상태를 유지하기 위해 기존 별칭 이름을 사용한다.
        val aliasPrefix = MainActivity::class.java.name
        // 기본(복용 완료/대기 없음) 상태에 표시할 런처 별칭 컴포넌트
        val regular = ComponentName(context, "${aliasPrefix}Launcher")
        // 미복용 알림이 남아 있을 때 표시할 강조 런처 별칭 컴포넌트
        val pending = ComponentName(context, "${aliasPrefix}PendingLauncher")
        // 현재 상태에 맞게 활성화할 대상 별칭과 비활성화할 나머지 별칭
        val selected = if (hasPending) pending else regular
        val other = if (hasPending) regular else pending

        // 지정한 런처 별칭이 현재 활성화되어 있는지 확인한다.
        fun isEnabled(
            // 활성 상태를 확인할 런처 별칭 컴포넌트
            component: ComponentName,
        ): Boolean = when (manager.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> component == regular
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }

        // 선택 별칭을 새로 켜야 하는지, 기존 별칭을 꺼야 하는지 여부
        val enableSelected = !isEnabled(selected)
        val disableOther = isEnabled(other)
        if (!enableSelected && !disableOther) return

        // 런처 아이콘 전환 시 현재 앱 프로세스가 강제 종료되지 않도록 하는 플래그
        val flags = PackageManager.DONT_KILL_APP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.setComponentEnabledSettings(listOf(
                PackageManager.ComponentEnabledSetting(selected, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags),
                PackageManager.ComponentEnabledSetting(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags),
            ))
        } else {
            // 순차 변경이 필요한 버전에서는 먼저 새 별칭을 열어 실행 진입점을 유지한다.
            if (enableSelected) manager.setComponentEnabledSetting(selected, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags)
            if (disableOther) manager.setComponentEnabledSetting(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags)
        }
    }

    // 당일 알림·다음 날짜 알림·자정 갱신을 시스템에 등록한다. 시각이 없으면 해당 예약을 취소한다.
    private fun scheduleWake(
        // 알람 발화 시 수신기에 전달할 브로드캐스트 액션 이름
        action: String,
        // 예약할 알람 시각(ms, null이면 기존 예약을 취소)
        at: Long?,
    ) {
        // 알람이 발화할 때 복약 수신기로 전달할 예약 종류를 담는다.
        val intent = Intent(context, MedicationReminderReceiver::class.java).setAction(action)
        // 시스템이 예약 시각에 전달할 알람 PendingIntent
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        if (at == null) {
            alarms.cancel(pending)
            return
        }
        if (canScheduleExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                return
            } catch (_: SecurityException) {
                // 권한 확인과 예약 사이에 권한이 철회된 경우 일반 알람으로 이어간다.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    // 첫 복약 알림을 표시하거나 채널 설정 화면을 열기 전에 시스템 알림 채널을 준비한다.
    internal fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(NotificationChannel(
                ChannelId, context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_HIGH,
            ))
        }
    }

    // 도래한 미복용 회차의 알림을 표시한다. 복용 완료 버튼의 인텐트에 회차 ID를 담는다.
    @SuppressLint("MissingPermission")
    private fun showNotification(
        // 알림으로 표시할 미복용 회차 엔티티
        record: IntakeRecordEntity,
        // 알림이 자동 만료될 때까지 남은 시간(ms)
        expiresIn: Long,
        // 이 회차의 누적 알림 표시 횟수
        count: Int,
    ) {
        // 알림의 복용 완료 동작과 해당 회차 ID를 전달하는 인텐트
        val takenIntent = Intent(context, MedicationReminderReceiver::class.java)
            .setAction(ActionTaken)
            .setData(Uri.Builder().scheme("medication-reminder").authority("taken")
                .appendPath(record.id.toString()).build())
        // 알림에서 복용 완료 처리를 요청하는 PendingIntent
        val takenAction = PendingIntent.getBroadcast(context, 0, takenIntent, PendingIntent.FLAG_IMMUTABLE)
        // 알림 본문을 탭하면 앱 화면을 여는 PendingIntent
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val hideName = settingsRepository.current().hideMedicationNameInNotification
        // 알림의 첫 줄에는 표시 횟수를, 다음 줄에는 약 이름(또는 프라이버시 문구)을 넣는다.
        val countText = context.getString(R.string.reminder_count, count)
        // 펼친 알림에 표시할 제목 문구
        val title = if (hideName) {
            context.getString(R.string.reminder_title_private)
        } else {
            context.getString(R.string.reminder_title, record.groupNameSnapshot)
        }
        // 펼친 알림에 표시할 예정 복용 시각 안내 문구
        val body = context.getString(R.string.reminder_body, record.scheduledTime)
        // 접힌 알림의 한 줄에도 약 이름(또는 프라이버시 문구)과 예정 시각을 함께 표시한다.
        val compactTitle = if (hideName) {
            context.getString(R.string.reminder_compact_title_private, record.scheduledTime)
        } else {
            context.getString(R.string.reminder_compact_title, record.groupNameSnapshot, record.scheduledTime)
        }
        // 기본 알림의 제목 크기는 시스템이 관리하므로 회차 문구는 커스텀 본문에서 표시한다.
        val compact = reminderContent(countText, compactTitle, count)
        // 확장 알림 상태에서 제목과 예정 시각 본문을 함께 보여 줄 커스텀 뷰
        val expanded = reminderContent(countText, title, count, body)
        // 미복용 회차를 표시하고 실제 복용 완료 동작을 제공하는 알림 객체.
        val notification = NotificationCompat.Builder(context, ChannelId)
            .setSmallIcon(R.drawable.ic_medication_reminder)
            .setContentTitle("$countText\n$title")
            .setContentText(body)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(compact)
            .setCustomHeadsUpContentView(compact)
            .setCustomBigContentView(expanded)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(false)
            .setTimeoutAfter(expiresIn.coerceAtLeast(1))
            .setContentIntent(openApp)
            .addAction(0, context.getString(R.string.taken), takenAction)
            .build()
        notifications.notify(notificationTag(record.id), NotificationId, notification)
    }

    // 회차와 복용 정보를 표시한다. 펼친 알림에서만 상세 안내를 별도 문단으로 넣는다.
    private fun reminderContent(
        // 알림 상단에 표시할 반복 횟수 문구
        countText: String,
        // 알림 제목(약 묶음 이름 또는 시간 포함 요약)
        title: String,
        // 글자 크기 확대 계산에 사용할 누적 알림 횟수
        count: Int,
        // 펼친 알림에 추가로 표시할 본문 문구 (접힌 알림에서는 null)
        body: String? = null,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.notification_medication_reminder).apply {
        // 첫 표시를 16sp로 시작하고, 다음 표시부터 2sp씩 키운다.
        val textSize = (RepeatBaseTextSize + (count - 1) * RepeatTextSizeStep).coerceAtMost(RepeatMaxTextSize)
        setTextViewText(R.id.reminder_count_text, countText)
        setTextViewTextSize(R.id.reminder_count_text, TypedValue.COMPLEX_UNIT_SP, textSize.toFloat())
        setTextViewText(R.id.reminder_title_text, title)
        if (body != null) {
            setTextViewText(R.id.reminder_body_text, body)
            setViewVisibility(R.id.reminder_body_text, View.VISIBLE)
        }
    }

    // 같은 회차의 반복 알림을 교체하거나 취소할 때 사용하는 고유 태그를 만든다.
    private fun notificationTag(
        // 알림 태그를 생성할 복약 회차 ID
        recordId: Long,
    ) = "$TagPrefix$recordId"

    // 남은 복용 기간(7·3·1일) 안내 알림을 표시한다. 기존 복약 알림과 태그·ID를 분리해 자동 취소되지 않도록 한다.
    @SuppressLint("MissingPermission")
    private fun showLowSupplyNotification(
        // 안내 대상 약 묶음 ID
        groupId: Long,
        // 알림 제목과 본문에 표시할 약 묶음 이름
        medicationName: String,
        // 알림에 안내할 남은 복용 일수
        remainingDays: Long,
    ) {
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val hideName = settingsRepository.current().hideMedicationNameInNotification
        val title = if (hideName) {
            context.getString(R.string.reminder_low_supply_title_private)
        } else {
            context.getString(R.string.reminder_low_supply_title, medicationName)
        }
        val body = if (hideName) {
            context.getString(R.string.reminder_low_supply_body_private, remainingDays)
        } else {
            context.getString(R.string.reminder_low_supply_body, medicationName, remainingDays)
        }
        val notification = NotificationCompat.Builder(context, ChannelId)
            .setSmallIcon(R.drawable.ic_medication_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        notifications.notify("$LowSupplyTagPrefix$groupId", LowSupplyNotificationId, notification)
    }

    // DST 오차 없이 오늘과 마지막 예정일 사이의 남은 달력 일수를 계산한다.
    private fun remainingCalendarDays(
        // 시작 기준이 되는 오늘 날짜(yyyy-MM-dd)
        today: String,
        // 마지막 복용 예정 날짜(yyyy-MM-dd)
        lastDate: String,
    ): Long? {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val start = dateFormat.parse(today) ?: return null
        val end = dateFormat.parse(lastDate) ?: return null
        return TimeUnit.MILLISECONDS.toDays(end.time - start.time)
    }

    companion object {
        // 안드로이드에서 복약 알림을 분류하는 채널 ID
        const val ChannelId = "medication_reminders"
        // 다른 알림과 복약 알림을 구분하는 태그 접두부
        private const val TagPrefix = "medication:"
        // 남은 복용 기간 안내 알림에 사용하는 별도 태그 접두부
        private const val LowSupplyTagPrefix = "medication_low_supply:"
        // 당일 알림과 재알림을 확인하는 브로드캐스트 동작 값
        internal const val ActionRefresh = "com.example.personal_medication_record.action.REFRESH_MEDICATION_REMINDERS"
        // 다음 날짜의 첫 복약 알림 시각에 보내는 브로드캐스트 동작 값
        internal const val ActionNextDay = "com.example.personal_medication_record.action.REFRESH_NEXT_DAY"
        // 자정 일정 갱신을 요청하는 브로드캐스트 동작 값
        internal const val ActionMidnight = "com.example.personal_medication_record.action.REFRESH_AT_MIDNIGHT"
        // 알림의 복용 완료 버튼에서 보내는 브로드캐스트 동작 값
        internal const val ActionTaken = "com.example.personal_medication_record.action.COMPLETE_MEDICATION_REMINDER"
    }
}
