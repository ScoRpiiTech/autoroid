package com.autoroid.app.feature.accessibility

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import com.autoroid.app.R
import com.autoroid.app.core.privilege.CommandResult
import com.autoroid.app.core.privilege.PrivilegeManager
import com.autoroid.app.feature.tiles.BankModeTileService
import com.autoroid.app.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ceil

class AccessibilityController(
    private val context: Context,
    private val privilegeManager: PrivilegeManager
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("autoroid_bank_mode", Context.MODE_PRIVATE)

    private val _isBankModeEngaged = MutableStateFlow(false)
    val isBankModeActive: StateFlow<Boolean> = _isBankModeEngaged.asStateFlow()

    private val _activeServicesList = MutableStateFlow<List<String>>(emptyList())
    val activeServicesList: StateFlow<List<String>> = _activeServicesList.asStateFlow()

    private val _pausedServicesList = MutableStateFlow<List<String>>(emptyList())
    val pausedServicesList: StateFlow<List<String>> = _pausedServicesList.asStateFlow()

    private val _timerDurationMinutes = MutableStateFlow(DEFAULT_TIMER_MINUTES)
    val timerDurationMinutes: StateFlow<Int> = _timerDurationMinutes.asStateFlow()

    private val _timerEndTimeMs = MutableStateFlow(0L)
    val timerEndTimeMs: StateFlow<Long> = _timerEndTimeMs.asStateFlow()

    companion object {
        private const val KEY_SAVED_SERVICES = "saved_accessibility_services"
        private const val KEY_BANK_MODE_ENGAGED = "is_bank_mode_engaged"
        private const val KEY_TIMER_DURATION_MINUTES = "bank_mode_timer_minutes"
        private const val KEY_TIMER_END_TIME_MS = "bank_mode_timer_end_ms"

        const val DEFAULT_TIMER_MINUTES = 5
        val TIMER_PRESETS_MINUTES = listOf(2, 5, 10, 15, 30, 0) // 0 = Manual (No auto-disable)

        private const val CHANNEL_ID = "autoroid_bank_shield_timer"
        private const val NOTIF_ID_ACTIVE = 4101
        private const val NOTIF_ID_RESTORED = 4102
        private const val ALARM_REQUEST_CODE = 4100

        private const val CMD_GET_SERVICES = "settings get secure enabled_accessibility_services"
        private const val CMD_SET_SERVICES = "settings put secure enabled_accessibility_services"
        private const val CMD_SET_ENABLED = "settings put secure accessibility_enabled"
    }

    init {
        ensureNotificationChannel()
        val saved = prefs.getString(KEY_SAVED_SERVICES, "") ?: ""
        _pausedServicesList.value = saved.split(":").filter { it.isNotBlank() }
        _isBankModeEngaged.value = prefs.getBoolean(KEY_BANK_MODE_ENGAGED, false) && _pausedServicesList.value.isNotEmpty()
        _timerDurationMinutes.value = prefs.getInt(KEY_TIMER_DURATION_MINUTES, DEFAULT_TIMER_MINUTES)
        _timerEndTimeMs.value = if (_isBankModeEngaged.value) prefs.getLong(KEY_TIMER_END_TIME_MS, 0L) else 0L
    }

    fun setTimerDurationMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(0, 120)
        prefs.edit().putInt(KEY_TIMER_DURATION_MINUTES, clamped).apply()
        _timerDurationMinutes.value = clamped
    }

    // ---------------------------------------------------------------------------
    // Internal helpers — prefer direct ContentResolver when WRITE_SECURE_SETTINGS
    // is held (ADB-grant path); fall back to shell for Root/Shizuku.
    // ---------------------------------------------------------------------------

    private fun readServicesDirectly(): String? = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    }.getOrNull()

    private fun writeServicesDirectly(value: String): Boolean = runCatching {
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value)
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, if (value.isBlank()) 0 else 1)
        true
    }.getOrDefault(false)

    private fun restoreServicesDirectly(value: String): Boolean = runCatching {
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value)
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        true
    }.getOrDefault(false)

    private val useDirectApi: Boolean
        get() = privilegeManager.hasDirectSettingsAccess()

    // ---------------------------------------------------------------------------

    suspend fun onBoot() {
        checkAndRestoreExpiredTimer()
    }

    suspend fun checkAndRestoreExpiredTimer() {
        val engaged = prefs.getBoolean(KEY_BANK_MODE_ENGAGED, false)
        val endMs = prefs.getLong(KEY_TIMER_END_TIME_MS, 0L)
        if (engaged && endMs > 0L) {
            val now = System.currentTimeMillis()
            if (now >= endMs) {
                disableBankMode()
                postRestoredNotification()
            } else {
                scheduleAutoRestoreAlarm(endMs)
                postActiveNotification(endMs, _pausedServicesList.value.size)
            }
        }
    }

    suspend fun refreshState() {
        // Auto-restore immediately if a background timer expired while asleep
        val savedEndMs = prefs.getLong(KEY_TIMER_END_TIME_MS, 0L)
        if (prefs.getBoolean(KEY_BANK_MODE_ENGAGED, false) && savedEndMs > 0L && System.currentTimeMillis() >= savedEndMs) {
            disableBankMode()
            return
        }

        val saved = prefs.getString(KEY_SAVED_SERVICES, "") ?: ""
        val savedList = saved.split(":").filter { it.isNotBlank() }
        _pausedServicesList.value = savedList

        val rawServices: String? = if (useDirectApi) {
            readServicesDirectly()
        } else {
            val result = privilegeManager.executeElevated(CMD_GET_SERVICES)
            if (result.isSuccess) result.stdout.trim().takeIf { it != "null" } else null
        }

        if (rawServices != null) {
            val clean = if (rawServices == "null") "" else rawServices
            val currentServices = if (clean.isBlank()) emptyList() else clean.split(":").filter { it.isNotBlank() }
            _activeServicesList.value = currentServices

            if (currentServices.isNotEmpty()) {
                _isBankModeEngaged.value = false
                _timerEndTimeMs.value = 0L
                prefs.edit()
                    .putBoolean(KEY_BANK_MODE_ENGAGED, false)
                    .putLong(KEY_TIMER_END_TIME_MS, 0L)
                    .apply()
                cancelAutoRestoreAlarm()
                dismissActiveNotification()
            } else {
                val wasEngaged = prefs.getBoolean(KEY_BANK_MODE_ENGAGED, false) && savedList.isNotEmpty()
                _isBankModeEngaged.value = wasEngaged
                _timerEndTimeMs.value = if (wasEngaged) prefs.getLong(KEY_TIMER_END_TIME_MS, 0L) else 0L
            }
        }
        requestTileRefresh()
    }

    /**
     * Activates Bank Mode:
     * 1. Backs up current enabled accessibility services list
     * 2. Clears all accessibility services & disables master switch
     * 3. Arms auto-disable timer if durationMinutes > 0
     */
    suspend fun enableBankMode(durationMinutes: Int = _timerDurationMinutes.value): CommandResult {
        val currentServices: List<String>
        val clean: String

        if (useDirectApi) {
            val raw = readServicesDirectly() ?: ""
            clean = if (raw == "null") "" else raw
            currentServices = if (clean.isBlank()) emptyList() else clean.split(":").filter { it.isNotBlank() }
        } else {
            val queryResult = privilegeManager.executeElevated(CMD_GET_SERVICES)
            val current = queryResult.stdout.trim()
            clean = if (current == "null") "" else current
            currentServices = if (clean.isBlank()) emptyList() else clean.split(":").filter { it.isNotBlank() }
        }

        if (currentServices.isEmpty()) {
            _isBankModeEngaged.value = false
            _timerEndTimeMs.value = 0L
            prefs.edit()
                .putBoolean(KEY_BANK_MODE_ENGAGED, false)
                .putLong(KEY_TIMER_END_TIME_MS, 0L)
                .apply()
            requestTileRefresh()
            return CommandResult(0, "No active accessibility services to pause", "")
        }

        val endTimeMs = if (durationMinutes > 0) {
            System.currentTimeMillis() + durationMinutes * 60_000L
        } else {
            0L
        }

        prefs.edit()
            .putString(KEY_SAVED_SERVICES, clean)
            .putBoolean(KEY_BANK_MODE_ENGAGED, true)
            .putLong(KEY_TIMER_END_TIME_MS, endTimeMs)
            .apply()
        _pausedServicesList.value = currentServices

        val success = if (useDirectApi) {
            writeServicesDirectly("")
        } else {
            privilegeManager.executeElevated("$CMD_SET_SERVICES \"\"").isSuccess
                .also { privilegeManager.executeElevated("$CMD_SET_ENABLED 0") }
        }

        _isBankModeEngaged.value = true
        _activeServicesList.value = emptyList()
        _timerEndTimeMs.value = endTimeMs

        if (success) {
            if (endTimeMs > 0L) {
                scheduleAutoRestoreAlarm(endTimeMs)
            } else {
                cancelAutoRestoreAlarm()
            }
            postActiveNotification(endTimeMs, currentServices.size)
            requestTileRefresh()
        }

        val timerSuffix = if (durationMinutes > 0) " (auto-restore in ${durationMinutes}m)" else " (manual restore)"
        return if (success) {
            CommandResult(0, "Bank Mode activated — ${currentServices.size} service(s) paused$timerSuffix", "")
        } else {
            CommandResult(1, "", "Failed to write accessibility settings")
        }
    }

    /**
     * Extends an active Bank Shield countdown by [extraMinutes] (default +5 min).
     */
    fun extendTimer(extraMinutes: Int = 5): Boolean {
        if (!_isBankModeEngaged.value) return false
        val now = System.currentTimeMillis()
        val base = maxOf(now, _timerEndTimeMs.value)
        val newEnd = base + extraMinutes * 60_000L
        prefs.edit().putLong(KEY_TIMER_END_TIME_MS, newEnd).apply()
        _timerEndTimeMs.value = newEnd
        scheduleAutoRestoreAlarm(newEnd)
        postActiveNotification(newEnd, _pausedServicesList.value.size)
        requestTileRefresh()
        return true
    }

    /**
     * Deactivates Bank Mode and restores previously saved accessibility services.
     */
    suspend fun disableBankMode(): CommandResult {
        cancelAutoRestoreAlarm()
        dismissActiveNotification()

        val saved = prefs.getString(KEY_SAVED_SERVICES, "") ?: ""
        val savedList = saved.split(":").filter { it.isNotBlank() }

        val result = if (savedList.isNotEmpty()) {
            if (useDirectApi) {
                val ok = restoreServicesDirectly(saved)
                if (ok) CommandResult(0, "Bank Mode deactivated — ${savedList.size} service(s) restored", "")
                else CommandResult(1, "", "Failed to restore accessibility settings via direct API")
            } else {
                val restoreResult = privilegeManager.executeElevated("$CMD_SET_SERVICES \"$saved\"")
                privilegeManager.executeElevated("$CMD_SET_ENABLED 1")
                restoreResult
            }
        } else {
            CommandResult(0, "No previous services to restore", "")
        }

        prefs.edit()
            .putString(KEY_SAVED_SERVICES, "")
            .putBoolean(KEY_BANK_MODE_ENGAGED, false)
            .putLong(KEY_TIMER_END_TIME_MS, 0L)
            .apply()

        _isBankModeEngaged.value = false
        _pausedServicesList.value = emptyList()
        _timerEndTimeMs.value = 0L

        refreshState()
        return result
    }

    suspend fun toggleBankMode(): CommandResult {
        return if (_isBankModeEngaged.value) {
            disableBankMode()
        } else {
            enableBankMode(_timerDurationMinutes.value)
        }
    }

    fun getRemainingMinutesLabel(): String? {
        val endMs = _timerEndTimeMs.value
        if (!_isBankModeEngaged.value || endMs <= 0L) return null
        val remainingMs = (endMs - System.currentTimeMillis()).coerceAtLeast(0L)
        if (remainingMs == 0L) return "Restoring..."
        val mins = ceil(remainingMs / 60_000.0).toInt()
        return if (remainingMs < 60_000L) "<1m left" else "${mins}m left"
    }

    // ---------------------------------------------------------------------------
    // AlarmManager & Notifications
    // ---------------------------------------------------------------------------

    private fun buildAutoRestorePendingIntent(): PendingIntent {
        val intent = Intent(context, BankModeTimerReceiver::class.java).apply {
            action = BankModeTimerReceiver.ACTION_AUTO_RESTORE
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleAutoRestoreAlarm(triggerAtMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildAutoRestorePendingIntent()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    private fun cancelAutoRestoreAlarm() {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(buildAutoRestorePendingIntent())
    }

    private fun ensureNotificationChannel() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Bank Shield Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live countdown and quick actions while Bank Shield is active"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postActiveNotification(endTimeMs: Long, pausedCount: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureNotificationChannel()

        val openIntent = PendingIntent.getActivity(
            context,
            4110,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val restoreIntent = PendingIntent.getBroadcast(
            context,
            4111,
            Intent(context, BankModeTimerReceiver::class.java).apply {
                action = BankModeTimerReceiver.ACTION_AUTO_RESTORE
                putExtra(BankModeTimerReceiver.EXTRA_FROM_NOTIFICATION, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val extendIntent = PendingIntent.getBroadcast(
            context,
            4112,
            Intent(context, BankModeTimerReceiver::class.java).apply {
                action = BankModeTimerReceiver.ACTION_EXTEND_TIMER
                putExtra(BankModeTimerReceiver.EXTRA_EXTEND_MINUTES, 5)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Bank Shield Active")
            .setContentText(
                if (endTimeMs > 0L) "$pausedCount service(s) paused • Auto-restoring soon"
                else "$pausedCount service(s) paused • Manual restore"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "+5 Min", extendIntent)
            .addAction(0, "Restore Now", restoreIntent)

        if (endTimeMs > 0L) {
            builder.setWhen(endTimeMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        try {
            nm.notify(NOTIF_ID_ACTIVE, builder.build())
        } catch (_: SecurityException) {}
    }

    private fun dismissActiveNotification() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.cancel(NOTIF_ID_ACTIVE)
    }

    fun postRestoredNotification() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureNotificationChannel()
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Bank Shield Auto-Disabled")
            .setContentText("Your accessibility services have been restored.")
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NOTIF_ID_RESTORED, notif)
        } catch (_: SecurityException) {}
    }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                context,
                ComponentName(context, BankModeTileService::class.java)
            )
        } catch (_: Exception) {}
    }
}
