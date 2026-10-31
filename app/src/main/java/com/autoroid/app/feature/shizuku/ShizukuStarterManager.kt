package com.autoroid.app.feature.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.autoroid.app.core.privilege.PrivilegeLevel
import com.autoroid.app.core.privilege.PrivilegeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class ShizukuStarterManager(
    private val context: Context,
    private val privilegeManager: PrivilegeManager
) {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _wirelessAdbPort = MutableStateFlow<Int?>(null)
    val wirelessAdbPort: StateFlow<Int?> = _wirelessAdbPort.asStateFlow()

    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private suspend fun getProp(prop: String): String {
        // Try via privilegeManager if active engine exists
        val elevated = try {
            privilegeManager.executeElevated("getprop $prop").stdout.trim()
        } catch (e: Exception) { "" }
        if (elevated.isNotBlank()) return elevated

        // Fall back to standard unprivileged process exec
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("getprop", prop))
            val out = process.inputStream.bufferedReader().readText().trim()
            process.waitFor()
            out
        } catch (e: Exception) {
            ""
        }
    }

    suspend fun refreshStatus() = withContext(Dispatchers.IO) {
        val running = try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            false
        }
        _isRunning.value = running

        // Check wireless ADB port across modern TLS and legacy TCP system properties
        try {
            val candidateProps = listOf(
                "adb.tls.port",
                "service.adb.tls.port",
                "service.adb.tcp.port"
            )
            var resolvedPort: Int? = null
            for (prop in candidateProps) {
                val portStr = getProp(prop)
                val port = portStr.toIntOrNull()
                if (port != null && port > 0) {
                    resolvedPort = port
                    break
                }
            }
            _wirelessAdbPort.value = resolvedPort
        } catch (e: Exception) {
            _wirelessAdbPort.value = null
        }
    }

    suspend fun startShizuku(): Boolean = withContext(Dispatchers.IO) {
        Log.i(TAG, "Attempting to start Shizuku daemon...")

        // Dynamically locate the Shizuku native starter binary from its installed package library dir
        val nativeLibStarter = try {
            val appInfo = context.packageManager.getApplicationInfo(SHIZUKU_PACKAGE, 0)
            "${appInfo.nativeLibraryDir}/libshizuku.so"
        } catch (e: Exception) {
            null
        }

        // Method 1: Execute Shizuku starter binary across modern Android 16/17 and legacy paths
        val starterPaths = listOfNotNull(
            nativeLibStarter,
            "/data/local/tmp/shizuku",
            "sh /data/local/tmp/shizuku",
            "/data/user_de/0/moe.shizuku.privileged.api/bin/shizuku_starter",
            "/data/user/0/moe.shizuku.privileged.api/bin/shizuku_starter",
            "sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh",
            "sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh"
        )

        for (cmd in starterPaths) {
            val res = privilegeManager.executeElevated(cmd)
            if (res.isSuccess) {
                Log.i(TAG, "Shizuku starter command succeeded via: $cmd")
                kotlinx.coroutines.delay(1000)
                refreshStatus()
                if (_isRunning.value) return@withContext true
            }
        }

        // Method 2: Launch Shizuku app if installed
        openShizukuApp()
        false
    }

    fun openShizukuApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    companion object {
        private const val TAG = "ShizukuStarterManager"
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}
