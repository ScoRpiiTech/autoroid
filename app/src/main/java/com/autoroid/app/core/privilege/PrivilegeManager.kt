package com.autoroid.app.core.privilege

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.autoroid.app.core.adb.AdbShellEngine
import com.autoroid.app.core.adb.WirelessAdbManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PrivilegeManager(
    private val context: Context,
    private val wirelessAdbManager: WirelessAdbManager
) {

    private val rootEngine = RootEngine()
    private val shizukuEngine = ShizukuEngine()
    private val wirelessAdbEngine = AdbShellEngine(wirelessAdbManager)
    private val mutex = Mutex()

    private val _currentLevel = MutableStateFlow(PrivilegeLevel.NONE)
    val currentLevel: StateFlow<PrivilegeLevel> = _currentLevel.asStateFlow()

    private val _activeEngine = MutableStateFlow<PrivilegeEngine?>(null)
    val activeEngine: StateFlow<PrivilegeEngine?> = _activeEngine.asStateFlow()

    /**
     * Returns true when the app holds WRITE_SECURE_SETTINGS — granted once via:
     *   adb shell pm grant com.autoroid.app android.permission.WRITE_SECURE_SETTINGS
     * This persists forever in /data/system/packages.xml and survives reboots.
     * At this privilege level, Bank Mode and Pointer Location work directly via
     * ContentResolver without any Shizuku, Wireless ADB, or root shell.
     */
    fun hasDirectSettingsAccess(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
                PackageManager.PERMISSION_GRANTED

    suspend fun refresh(): PrivilegeLevel = mutex.withLock {
        // Priority 1: Check Root (KernelSU / Magisk / APatch)
        if (rootEngine.isAvailable()) {
            _activeEngine.value = rootEngine
            _currentLevel.value = PrivilegeLevel.ROOT
            return@withLock PrivilegeLevel.ROOT
        }

        // Priority 2: Check Shizuku (if user prefers external Shizuku daemon)
        if (shizukuEngine.isAvailable()) {
            _activeEngine.value = shizukuEngine
            _currentLevel.value = PrivilegeLevel.SHIZUKU
            return@withLock PrivilegeLevel.SHIZUKU
        }

        // Priority 3: Check Autoroid's built-in Wireless ADB (UID 2000 TLS + Binder Bridge)
        if (wirelessAdbEngine.isAvailable()) {
            _activeEngine.value = wirelessAdbEngine
            _currentLevel.value = PrivilegeLevel.WIRELESS_ADB
            return@withLock PrivilegeLevel.WIRELESS_ADB
        }

        // Priority 4: Direct ADB grant — WRITE_SECURE_SETTINGS was granted once via PC.
        // No shell engine needed for Settings-based features; engine stays null so that
        // shell-dependent features (IMS instrumentation, workflow taps, pm suspend) still
        // correctly report "no engine" rather than silently failing.
        if (hasDirectSettingsAccess()) {
            _activeEngine.value = null
            _currentLevel.value = PrivilegeLevel.ADB
            return@withLock PrivilegeLevel.ADB
        }

        _activeEngine.value = null
        _currentLevel.value = PrivilegeLevel.NONE
        PrivilegeLevel.NONE
    }

    suspend fun executeElevated(command: String): CommandResult {
        val engine = _activeEngine.value ?: run {
            refresh()
            _activeEngine.value
        }

        return if (engine != null) {
            engine.execute(command)
        } else {
            CommandResult(-1, "", "No active elevated privilege engine (connect Wireless ADB, Shizuku, or Root)")
        }
    }
}
