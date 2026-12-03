package com.autoroid.app.core.privilege

enum class PrivilegeLevel(val label: String) {
    ROOT("Root (UID 0)"),
    SHIZUKU("Shizuku (ADB UID 2000)"),
    WIRELESS_ADB("Wireless ADB (UID 2000)"),
    ADB("ADB Settings Grant"),
    NONE("No Elevated Privileges");

    /** True when an active UID-0 or UID-2000 shell/Binder engine is available. */
    val hasShellAccess: Boolean
        get() = this == ROOT || this == SHIZUKU || this == WIRELESS_ADB
}

data class CommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}
