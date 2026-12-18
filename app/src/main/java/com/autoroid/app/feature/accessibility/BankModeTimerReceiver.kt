package com.autoroid.app.feature.accessibility

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.autoroid.app.AutoroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Wakeful receiver handling Bank Shield auto-disable timer expiration
 * and notification quick actions (+5 min / Restore Now).
 */
class BankModeTimerReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_AUTO_RESTORE = "com.autoroid.app.action.BANK_MODE_AUTO_RESTORE"
        const val ACTION_EXTEND_TIMER = "com.autoroid.app.action.BANK_MODE_EXTEND_TIMER"
        const val EXTRA_EXTEND_MINUTES = "extra_extend_minutes"
        const val EXTRA_FROM_NOTIFICATION = "from_notification"
        private const val TAG = "BankModeTimerReceiver"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Autoroid:BankModeTimer")
        try {
            wakeLock?.acquire(10_000L)
        } catch (_: Exception) {}

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? AutoroidApp ?: return@launch
                when (action) {
                    ACTION_AUTO_RESTORE -> {
                        val fromNotif = intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)
                        Log.i(TAG, "Bank Mode timer triggered (manualFromNotif=$fromNotif)")
                        val res = app.accessibilityController.disableBankMode()
                        if (res.isSuccess && !fromNotif) {
                            app.accessibilityController.postRestoredNotification()
                        }
                    }
                    ACTION_EXTEND_TIMER -> {
                        val extra = intent.getIntExtra(EXTRA_EXTEND_MINUTES, 5)
                        Log.i(TAG, "Extending Bank Mode timer by +${extra}m")
                        app.accessibilityController.extendTimer(extra)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling $action: ${e.message}", e)
            } finally {
                try {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                } catch (_: Exception) {}
                pendingResult.finish()
            }
        }
    }
}
