package com.autoroid.app.feature.workflow.runner

import android.content.Context
import android.provider.Settings
import com.autoroid.app.core.privilege.PrivilegeManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Toggles the pointer_location developer overlay (shows real-time X/Y tap coordinates).
 *
 * Priority:
 *  1. Direct Settings.System API when WRITE_SECURE_SETTINGS is granted (ADB-grant path).
 *     WRITE_SECURE_SETTINGS also covers Settings.System writes on modern Android.
 *  2. Elevated shell fallback (Root / Shizuku) via settings put system ...
 */
class PointerLocationHelper(
    private val context: Context,
    private val privilegeManager: PrivilegeManager
) {

    private val _isPointerLocationActive = MutableStateFlow(false)
    val isPointerLocationActive: StateFlow<Boolean> = _isPointerLocationActive.asStateFlow()

    companion object {
        private const val CMD_GET = "settings get system pointer_location"
        private const val CMD_SET = "settings put system pointer_location"
    }

    private val useDirectApi: Boolean
        get() = privilegeManager.hasDirectSettingsAccess()

    suspend fun refreshState() {
        if (useDirectApi) {
            val value = runCatching {
                Settings.System.getInt(context.contentResolver, "pointer_location", 0)
            }.getOrDefault(0)
            _isPointerLocationActive.value = value == 1
        } else {
            val res = privilegeManager.executeElevated(CMD_GET)
            if (res.isSuccess) {
                _isPointerLocationActive.value = res.stdout.trim() == "1"
            }
        }
    }

    suspend fun toggle(): Boolean {
        val willEnable = !_isPointerLocationActive.value
        val success = if (useDirectApi) {
            runCatching {
                Settings.System.putInt(context.contentResolver, "pointer_location", if (willEnable) 1 else 0)
            }.getOrDefault(false)
        } else {
            privilegeManager.executeElevated("$CMD_SET ${if (willEnable) "1" else "0"}").isSuccess
        }
        if (success) {
            _isPointerLocationActive.value = willEnable
        }
        return _isPointerLocationActive.value
    }
}
