package com.autoroid.app.ui.screens.tabs

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autoroid.app.feature.accessibility.AccessibilityController
import com.autoroid.app.feature.freezer.model.FrozenApp
import com.autoroid.app.feature.freezer.ui.AppFreezerCard
import com.autoroid.app.feature.netcut.model.NetCutApp
import com.autoroid.app.feature.netcut.ui.NetCutCard
import com.autoroid.app.ui.theme.AmberWarn
import com.autoroid.app.ui.theme.CardBorder
import com.autoroid.app.ui.theme.CardSurface
import com.autoroid.app.ui.theme.CyberCyan
import com.autoroid.app.ui.theme.DarkSurface
import com.autoroid.app.ui.theme.DeepBackground
import com.autoroid.app.ui.theme.NeonGreen
import com.autoroid.app.ui.theme.NeonRed
import com.autoroid.app.ui.theme.TextMuted
import com.autoroid.app.ui.theme.TextPrimary
import com.autoroid.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShieldScreenView(
    isActive: Boolean,
    activeServices: List<String>,
    pausedServices: List<String>,
    timerDurationMinutes: Int,
    timerEndTimeMs: Long,
    onSetTimerDuration: (Int) -> Unit,
    onExtendTimer: (Int) -> Unit,
    onPinQuickTile: () -> Unit,
    frozenApps: List<FrozenApp>,
    isFreezerBusy: Boolean,
    onFreezeApp: (String) -> Unit,
    onUnfreezeApp: (String) -> Unit,
    onSetAutoFreeze: (String, Boolean) -> Unit,
    onLaunchApp: (String) -> Unit,
    onRefreshFreezer: () -> Unit,
    netCutApps: List<NetCutApp>,
    isNetCutBusy: Boolean,
    onToggleNetCut: (String, Boolean) -> Unit,
    onRefreshNetCut: () -> Unit,
    onToggle: () -> Unit,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAllClear = !isActive && activeServices.isEmpty()

    // Live 1-second ticker while Bank Shield countdown is running
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isActive, timerEndTimeMs) {
        if (isActive && timerEndTimeMs > 0L) {
            while (true) {
                nowMs = System.currentTimeMillis()
                if (nowMs >= timerEndTimeMs) break
                delay(1000L)
            }
        }
    }

    val remainingMs = if (isActive && timerEndTimeMs > 0L) {
        (timerEndTimeMs - nowMs).coerceAtLeast(0L)
    } else {
        0L
    }
    val hasActiveTimer = isActive && timerEndTimeMs > 0L && remainingMs > 0L
    val totalDurationMs = (timerDurationMinutes.coerceAtLeast(1) * 60_000L).toFloat()
    val progress = if (hasActiveTimer) {
        (remainingMs.toFloat() / totalDurationMs).coerceIn(0f, 1f)
    } else {
        1f
    }

    val countdownText = remember(remainingMs) {
        val totalSec = (remainingMs / 1000L).toInt()
        val mins = totalSec / 60
        val secs = totalSec % 60
        String.format("%02d:%02d", mins, secs)
    }

    val statusColor by animateColorAsState(
        targetValue = when {
            isActive -> NeonGreen
            isAllClear -> CyberCyan
            else -> AmberWarn
        },
        label = "statusColor"
    )

    val statusTitle = when {
        isActive -> "Shield Engaged"
        isAllClear -> "All Clear"
        else -> "Services Exposed"
    }

    val statusSubtitle = when {
        hasActiveTimer -> "${pausedServices.size} service(s) paused • Auto-restoring when timer ends"
        isActive -> "${pausedServices.size} service(s) paused • Manual restore active"
        isAllClear -> "0 running accessibility services. Safe for banking apps."
        else -> "${activeServices.size} active accessibility service(s) visible to banking apps."
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Bank Shield Card with Live Countdown Ring & Timer Selector
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, if (isActive) statusColor.copy(alpha = 0.45f) else CardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "BANK SHIELD",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = TextSecondary,
                                letterSpacing = 1.2.sp
                            )
                        }

                        IconButton(onClick = onHelpClick, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Default.HelpOutline,
                                contentDescription = "Shield Guide",
                                tint = TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Precision Circular Ring (Live Countdown Arc when Timed)
                    Box(
                        modifier = Modifier.size(124.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 5.dp.toPx()
                            drawArc(
                                color = CardBorder,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = statusColor,
                                startAngle = -90f,
                                sweepAngle = 360f * progress,
                                useCenter = false,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (hasActiveTimer) {
                                Text(
                                    text = countdownText,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "REMAINING",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.sp,
                                    color = NeonGreen
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(statusColor.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when {
                                            isActive -> Icons.Default.Lock
                                            isAllClear -> Icons.Default.CheckCircle
                                            else -> Icons.Default.LockOpen
                                        },
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = statusTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = TextPrimary
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = statusSubtitle,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Auto-Disable Timer Selector (when idle) OR Quick Extend (+5m) when active
                    if (!isActive) {
                        Surface(
                            color = DarkSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = CyberCyan,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Auto-Disable Timer",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = if (timerDurationMinutes > 0) "${timerDurationMinutes}m" else "Manual",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = CyberCyan
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AccessibilityController.TIMER_PRESETS_MINUTES.forEach { mins ->
                                        val selected = timerDurationMinutes == mins
                                        Surface(
                                            color = if (selected) NeonGreen.copy(alpha = 0.16f) else DeepBackground,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) NeonGreen.copy(alpha = 0.7f) else CardBorder
                                            ),
                                            modifier = Modifier.clickable { onSetTimerDuration(mins) }
                                        ) {
                                            Text(
                                                text = if (mins == 0) "Manual" else "${mins}m",
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) NeonGreen else TextSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // Primary Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onToggle,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isActive) NeonRed else if (isAllClear) DarkSurface else NeonGreen,
                                contentColor = if (isActive || isAllClear) Color.White else Color(0xFF041311)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = if (isActive) Icons.Default.LockOpen else Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isActive -> "Restore Now"
                                    isAllClear -> "Refresh State"
                                    timerDurationMinutes > 0 -> "Engage (${timerDurationMinutes}m)"
                                    else -> "Engage Bank Shield"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        if (isActive) {
                            OutlinedButton(
                                onClick = { onExtendTimer(5) },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.55f)),
                                modifier = Modifier.height(50.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add 5 Minutes",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "5m",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = CyberCyan
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Android Bar Quick Switch (1-Tap Pin to Quick Settings)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CyberCyan.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Top Bar Quick Switch",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Toggle Bank Shield & live timer right from Android's top Quick Settings bar.",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            lineHeight = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onPinQuickTile,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Pin Tile",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CyberCyan
                        )
                    }
                }
            }
        }

        // Active / Paused Services Inspection Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "ACCESSIBILITY REGISTRY",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        letterSpacing = 1.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (activeServices.isEmpty() && pausedServices.isEmpty()) {
                        Surface(
                            color = DarkSurface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = NeonGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Clean system: No third-party accessibility services running.",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    if (activeServices.isNotEmpty()) {
                        Text(
                            text = "Running Services (${activeServices.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AmberWarn
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        activeServices.forEach { service ->
                            val simpleName = service.substringAfterLast("/").removePrefix(".")
                            Surface(
                                color = DarkSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.5.dp, AmberWarn.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(AmberWarn)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = simpleName,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    if (pausedServices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Paused & Preserved (${pausedServices.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NeonGreen
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        pausedServices.forEach { service ->
                            val simpleName = service.substringAfterLast("/").removePrefix(".")
                            Surface(
                                color = DarkSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.5.dp, NeonGreen.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(NeonGreen)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = simpleName,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // App Freezer & Deep Sleep
        item {
            AppFreezerCard(
                apps = frozenApps,
                isBusy = isFreezerBusy,
                onFreezeApp = onFreezeApp,
                onUnfreezeApp = onUnfreezeApp,
                onSetAutoFreeze = onSetAutoFreeze,
                onLaunchApp = onLaunchApp,
                onRefresh = onRefreshFreezer
            )
        }

        // NetCut Firewall
        item {
            NetCutCard(
                apps = netCutApps,
                isBusy = isNetCutBusy,
                onToggleBlock = onToggleNetCut,
                onRefresh = onRefreshNetCut
            )
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
