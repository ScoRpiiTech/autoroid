package com.autoroid.app.core.privilege

import android.content.pm.PackageManager
import android.os.IBinder
import com.autoroid.app.AutoroidApp
import com.autoroid.app.core.adb.bridge.AdbBinderBridge
import com.autoroid.app.core.adb.bridge.AdbBinderWrapper
import kotlinx.coroutines.delay
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper

/**
 * Abstracts privileged UID-2000 Binder wrapping across both Shizuku and
 * Autoroid's built-in Wireless ADB Binder bridge.
 */
object PrivilegedBinder {

    fun isShizukuReady(): Boolean {
        return runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isWirelessAdbBridgeReady(): Boolean {
        return AdbBinderBridge.isAlive()
    }

    fun isAvailable(): Boolean {
        return isShizukuReady() || isWirelessAdbBridgeReady()
    }

    suspend fun ensureReady(): Boolean {
        if (isShizukuReady()) return true
        if (isWirelessAdbBridgeReady()) return true
        return runCatching {
            AutoroidApp.instance.wirelessAdbManager.ensureBinderBridge()
        }.getOrDefault(false)
    }

    /**
     * Blocking wait used inside synchronous Instrumentation.onCreate() callbacks.
     */
    fun waitUntilReady(timeoutMs: Long = 5_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isAvailable()) return true
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {
                break
            }
        }
        return isAvailable()
    }

    suspend fun awaitReady(timeoutMs: Long = 5_000L): Boolean {
        if (ensureReady()) return true
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isAvailable()) return true
            delay(100)
        }
        return isAvailable()
    }

    /**
     * Wraps a raw system service [binder] retrieved from ServiceManager so transactions
     * are proxied through UID 2000 (Shizuku or Autoroid's Wireless ADB bridge).
     */
    fun wrap(binder: IBinder): IBinder {
        if (isShizukuReady()) {
            return ShizukuBinderWrapper(binder)
        }
        val bridge = AdbBinderBridge.getServerBinder()
        if (bridge != null) {
            return AdbBinderWrapper(binder, bridge)
        }
        throw IllegalStateException("Neither Shizuku nor Wireless ADB Binder bridge is active")
    }
}
