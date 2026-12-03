package com.autoroid.app.core.adb

import com.autoroid.app.core.privilege.CommandResult
import com.autoroid.app.core.privilege.PrivilegeEngine
import com.autoroid.app.core.privilege.PrivilegeLevel

/**
 * Executes elevated UID-2000 ADB shell commands over Autoroid's built-in
 * Wireless ADB TLS connection without requiring the external Shizuku app.
 */
class AdbShellEngine(
    private val wirelessAdbManager: WirelessAdbManager
) : PrivilegeEngine {

    override val level: PrivilegeLevel = PrivilegeLevel.WIRELESS_ADB

    override suspend fun isAvailable(): Boolean {
        return wirelessAdbManager.isConnectedAndReady()
    }

    override suspend fun execute(command: String): CommandResult {
        return wirelessAdbManager.executeShellCommand(command)
    }
}
