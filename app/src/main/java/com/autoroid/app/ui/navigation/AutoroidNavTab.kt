package com.autoroid.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.vector.ImageVector

enum class AutoroidNavTab(
    val title: String,
    val shortLabel: String,
    val icon: ImageVector,
    val subtitle: String
) {
    IMS(
        title = "IMS & Telephony",
        shortLabel = "IMS",
        icon = Icons.Rounded.CellTower,
        subtitle = "VoLTE, VoWiFi, 5G & SIM Data"
    ),
    SHIELD(
        title = "Bank Shield",
        shortLabel = "Shield",
        icon = Icons.Rounded.Shield,
        subtitle = "Timed Accessibility Protection & Firewall"
    ),
    WORKFLOWS(
        title = "Automations",
        shortLabel = "Macros",
        icon = Icons.Rounded.AutoAwesomeMotion,
        subtitle = "Elevated Workflows & Smart Triggers"
    ),
    TERMINAL(
        title = "Console",
        shortLabel = "Console",
        icon = Icons.Rounded.Terminal,
        subtitle = "Wireless ADB, Shizuku & Power Shell"
    )
}
