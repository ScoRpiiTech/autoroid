package com.autoroid.app.core.adb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.autoroid.app.AutoroidApp
import com.autoroid.app.R
import com.autoroid.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service enabling Shizuku-style inline notification pairing for
 * Android 11+ Wireless Debugging. Because Android stops the pairing port the
 * moment Settings' pairing popup closes, keeping discovery + RemoteInput in a
 * notification lets the user enter the 6-digit code while the popup stays open.
 */
class AdbPairingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AutoroidApp.instance.wirelessAdbManager.stopDiscovery()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PAIR_SUBMIT -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val code = results?.getCharSequence(KEY_PAIRING_CODE)?.toString()?.trim().orEmpty()
                handlePairingSubmission(code)
                return START_NOT_STICKY
            }

            else -> {
                startSearchingNotification()
                beginWatchingDiscovery()
                return START_NOT_STICKY
            }
        }
    }

    private fun startSearchingNotification() {
        val notification = buildSearchingNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun beginWatchingDiscovery() {
        val wirelessAdb = AutoroidApp.instance.wirelessAdbManager
        wirelessAdb.startDiscovery()

        observerJob?.cancel()
        observerJob = serviceScope.launch {
            wirelessAdb.pairingPort.collectLatest { port ->
                if (port != null && port > 0) {
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildEnterCodeNotification(port, statusNote = null)
                    )
                } else {
                    notificationManager.notify(NOTIFICATION_ID, buildSearchingNotification())
                }
            }
        }
    }

    private fun handlePairingSubmission(code: String) {
        val wirelessAdb = AutoroidApp.instance.wirelessAdbManager
        val discoveredPort = wirelessAdb.pairingPort.value

        if (code.length != 6 || !code.all { it.isDigit() }) {
            notificationManager.notify(
                NOTIFICATION_ID,
                buildEnterCodeNotification(
                    discoveredPort,
                    statusNote = "Please enter the exact 6-digit pairing code."
                )
            )
            return
        }

        notificationManager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentTitle("Pairing Wireless ADB...")
                .setContentText("Connecting on port ${discoveredPort ?: "auto"}...")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        )

        serviceScope.launch(Dispatchers.IO) {
            val res = wirelessAdb.pairAndConnect(
                pairingCode = code,
                pairingPortOverride = discoveredPort
            )
            if (res.isSuccess) {
                AutoroidApp.instance.privilegeManager.refresh()
                AutoroidApp.instance.telephonyController.refreshSimState()
                wirelessAdb.stopDiscovery()
                observerJob?.cancel()

                stopForeground(STOP_FOREGROUND_DETACH)
                notificationManager.notify(NOTIFICATION_ID, buildSuccessNotification())
                stopSelf()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Pairing failed"
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildEnterCodeNotification(wirelessAdb.pairingPort.value, statusNote = err)
                )
            }
        }
    }

    private fun buildSearchingNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AdbPairingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Wireless ADB: Waiting for Pairing")
            .setContentText("In Developer Options, enable Wireless debugging & tap 'Pair device with pairing code'.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "1. Turn ON Wireless debugging.\n" +
                            "2. Tap 'Pair device with pairing code'.\n" +
                            "Keep that popup open — this notification will prompt for the 6-digit code as soon as the port appears."
                )
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun buildEnterCodeNotification(port: Int?, statusNote: String?): Notification {
        val remoteInput = RemoteInput.Builder(KEY_PAIRING_CODE)
            .setLabel("6-digit pairing code")
            .build()

        val replyPendingIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AdbPairingService::class.java).setAction(ACTION_PAIR_SUBMIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val enterCodeAction = NotificationCompat.Action.Builder(
            0,
            "Enter Pairing Code",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .build()

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AdbPairingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (port != null) {
            "Pairing Service Found (Port $port)"
        } else {
            "Enter Wireless ADB Pairing Code"
        }
        val body = statusNote ?: "Tap 'Enter Pairing Code' below and type the 6-digit code shown on screen."

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(enterCodeAction)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun buildSuccessNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            3,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Wireless ADB Connected (UID 2000)")
            .setContentText("Binder bridge is active. Tap to return to Autoroid and patch IMS.")
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Wireless ADB Pairing",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Live Wireless Debugging pairing code prompt"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.autoroid.app.adb.ACTION_START_PAIRING"
        const val ACTION_PAIR_SUBMIT = "com.autoroid.app.adb.ACTION_SUBMIT_PAIRING"
        const val ACTION_STOP = "com.autoroid.app.adb.ACTION_STOP_PAIRING"
        private const val KEY_PAIRING_CODE = "key_pairing_code"
        private const val CHANNEL_ID = "autoroid_adb_pairing"
        private const val NOTIFICATION_ID = 4091

        fun start(context: Context) {
            val intent = Intent(context, AdbPairingService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
