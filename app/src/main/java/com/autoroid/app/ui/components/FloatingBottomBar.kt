package com.autoroid.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autoroid.app.ui.navigation.AutoroidNavTab
import com.autoroid.app.ui.theme.CyberCyan
import com.autoroid.app.ui.theme.NeonGreen
import com.autoroid.app.ui.theme.TextMuted
import com.autoroid.app.ui.theme.TextPrimary

@Composable
fun FloatingBottomBar(
    currentTab: AutoroidNavTab,
    onTabSelected: (AutoroidNavTab) -> Unit,
    isBankModeActive: Boolean = false,
    isElevatedActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tabs = AutoroidNavTab.entries
    val selectedIndex = tabs.indexOf(currentTab).coerceAtLeast(0)
    val haptics = LocalHapticFeedback.current

    // Gentle breathing pulse for live status dots
    val pulseTransition = rememberInfiniteTransition(label = "statusDotPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val outerShape = RoundedCornerShape(30.dp)
    val pillShape = RoundedCornerShape(23.dp)

    // Specular frosted glass border (brighter at top edge, soft at bottom)
    val glassBorderBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.20f),
            Color.White.copy(alpha = 0.06f),
            Color.White.copy(alpha = 0.03f)
        )
    )

    val glassFillBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xEB151C26),
            Color(0xF50B0F16)
        )
    )

    val activePillFillBrush = Brush.verticalGradient(
        colors = listOf(
            CyberCyan.copy(alpha = 0.20f),
            NeonGreen.copy(alpha = 0.11f)
        )
    )

    val activePillBorderBrush = Brush.verticalGradient(
        colors = listOf(
            CyberCyan.copy(alpha = 0.58f),
            NeonGreen.copy(alpha = 0.18f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(
                    elevation = 24.dp,
                    shape = outerShape,
                    spotColor = Color.Black.copy(alpha = 0.75f),
                    ambientColor = Color.Black
                )
                .clip(outerShape)
                .background(glassFillBrush)
                .border(width = 1.dp, brush = glassBorderBrush, shape = outerShape),
            color = Color.Transparent,
            shape = outerShape
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            ) {
                val slotWidth = maxWidth / tabs.size

                // Single fluid sliding glass indicator pill
                val indicatorOffset by animateDpAsState(
                    targetValue = slotWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.74f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "slidingPillOffset"
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(slotWidth)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .background(activePillFillBrush)
                        .border(width = 1.dp, brush = activePillBorderBrush, shape = pillShape)
                ) {
                    // Subtle top-center specular accent beam inside the gliding pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 1.dp)
                            .width(28.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(CyberCyan.copy(alpha = 0.85f))
                    )
                }

                // Interactive Tab Items Row
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { tab ->
                        val isSelected = tab == currentTab
                        val interactionSource = remember { MutableInteractionSource() }

                        val iconTint by animateColorAsState(
                            targetValue = if (isSelected) CyberCyan else TextMuted,
                            animationSpec = tween(200),
                            label = "iconTint"
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (isSelected) TextPrimary else TextMuted,
                            animationSpec = tween(200),
                            label = "labelColor"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 0.96f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "iconScale"
                        )

                        val showLiveDot = when (tab) {
                            AutoroidNavTab.SHIELD -> isBankModeActive
                            AutoroidNavTab.TERMINAL -> isElevatedActive
                            else -> false
                        }
                        val liveDotColor = when (tab) {
                            AutoroidNavTab.SHIELD -> NeonGreen
                            AutoroidNavTab.TERMINAL -> CyberCyan
                            else -> Color.Transparent
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(pillShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) {
                                    if (!isSelected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTabSelected(tab)
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.title,
                                    tint = iconTint,
                                    modifier = Modifier
                                        .size(21.dp)
                                        .scale(iconScale)
                                )
                                if (showLiveDot) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 5.dp, y = (-2).dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(liveDotColor.copy(alpha = pulseAlpha))
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tab.shortLabel,
                                color = labelColor,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                letterSpacing = 0.2.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
