package com.autoroid.app.feature.workflow.runner

import android.content.Context
import android.content.Intent
import com.autoroid.app.AutoroidApp
import com.autoroid.app.core.privilege.PrivilegeManager
import com.autoroid.app.feature.workflow.model.Workflow
import com.autoroid.app.feature.workflow.model.WorkflowStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.regex.Pattern

data class ExecutionState(
    val workflowId: String? = null,
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val statusMessage: String = "Idle",
    val isRunning: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null
)

class WorkflowRunner(
    private val context: Context,
    private val privilegeManager: PrivilegeManager
) {
    private val _executionState = MutableStateFlow(ExecutionState())
    val executionState: StateFlow<ExecutionState> = _executionState.asStateFlow()

    suspend fun executeWorkflow(workflow: Workflow): Boolean = withContext(Dispatchers.IO) {
        val total = workflow.steps.size
        _executionState.value = ExecutionState(
            workflowId = workflow.id,
            currentStepIndex = 0,
            totalSteps = total,
            statusMessage = "Starting \"${workflow.name}\"...",
            isRunning = true
        )

        for ((index, step) in workflow.steps.withIndex()) {
            _executionState.value = ExecutionState(
                workflowId = workflow.id,
                currentStepIndex = index + 1,
                totalSteps = total,
                statusMessage = "Step ${index + 1}/$total: ${step.displaySummary}",
                isRunning = true
            )

            val success = executeStep(step)
            if (!success) {
                _executionState.value = ExecutionState(
                    workflowId = workflow.id,
                    currentStepIndex = index + 1,
                    totalSteps = total,
                    statusMessage = "Failed at Step ${index + 1}",
                    isRunning = false,
                    isSuccess = false,
                    error = "Failed: ${step.displaySummary}"
                )
                return@withContext false
            }
        }

        _executionState.value = ExecutionState(
            workflowId = workflow.id,
            currentStepIndex = total,
            totalSteps = total,
            statusMessage = "Completed \"${workflow.name}\" successfully!",
            isRunning = false,
            isSuccess = true
        )
        true
    }

    private suspend fun executeStep(step: WorkflowStep): Boolean {
        return when (step) {
            is WorkflowStep.LaunchApp -> launchApp(step.packageName)
            is WorkflowStep.TapCoordinate -> {
                val res = privilegeManager.executeElevated("input tap ${step.x} ${step.y}")
                res.isSuccess
            }
            is WorkflowStep.SmartClickText -> smartClickTextWithRetry(step.targetText, maxAttempts = 3, retryDelayMs = 500L)
            is WorkflowStep.WaitForText -> waitForText(step.targetText, step.timeoutMs, step.tapWhenFound)
            is WorkflowStep.TypeText -> typeText(step.text)
            is WorkflowStep.PressKey -> pressKey(step.keyName)
            is WorkflowStep.BankShield -> executeBankShield(step.enable, step.durationMinutes)
            is WorkflowStep.SwitchDataSim -> executeSwitchDataSim(step.targetSlotIndex)
            is WorkflowStep.AppFreeze -> executeAppFreeze(step.packageName, step.freeze)
            is WorkflowStep.NetCutToggle -> executeNetCut(step.packageName, step.block)
            is WorkflowStep.Delay -> {
                delay(step.durationMs)
                true
            }
            is WorkflowStep.Swipe -> {
                val res = privilegeManager.executeElevated(
                    "input swipe ${step.startX} ${step.startY} ${step.endX} ${step.endY} ${step.durationMs}"
                )
                res.isSuccess
            }
            is WorkflowStep.ShellCommand -> {
                val res = privilegeManager.executeElevated(step.command)
                res.isSuccess
            }
        }
    }

    private suspend fun launchApp(packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        // If we have elevated shell, use am start (works from background reliably)
        if (privilegeManager.currentLevel.value.hasShellAccess) {
            val cmd = if (launchIntent?.component != null) {
                val component = launchIntent.component!!.flattenToShortString()
                "am start -n $component"
            } else {
                "monkey -p $packageName -c android.intent.category.LAUNCHER 1"
            }
            val res = privilegeManager.executeElevated(cmd)
            if (res.isSuccess) return true
        }
        // Fallback: direct Android startActivity (works even without shell elevation)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
        } else {
            false
        }
    }

    private suspend fun executeBankShield(enable: Boolean, durationMinutes: Int): Boolean {
        val controller = AutoroidApp.instance.accessibilityController
        val res = if (enable) {
            controller.enableBankMode(durationMinutes)
        } else {
            controller.disableBankMode()
        }
        return res.isSuccess
    }

    private suspend fun executeSwitchDataSim(targetSlotIndex: Int): Boolean {
        val telephony = AutoroidApp.instance.telephonyController
        telephony.refreshSimState()
        val slots = telephony.simSlots.value
        if (slots.isEmpty()) return false

        val targetSubId = if (targetSlotIndex >= 0) {
            slots.firstOrNull { it.slotIndex == targetSlotIndex }?.subscriptionId ?: return false
        } else {
            val currentSub = telephony.activeDataSubId.value
            val alternate = slots.firstOrNull { it.subscriptionId != currentSub } ?: return false
            alternate.subscriptionId
        }
        return telephony.switchToSubId(targetSubId).isSuccess
    }

    private suspend fun executeAppFreeze(packageName: String, freeze: Boolean): Boolean {
        if (packageName.isBlank()) return false
        val freezer = AutoroidApp.instance.appFreezerManager
        return if (freeze) {
            freezer.freezeApp(packageName)
        } else {
            freezer.unfreezeApp(packageName)
        }
    }

    private suspend fun executeNetCut(packageName: String, block: Boolean): Boolean {
        if (packageName.isBlank()) return false
        val netCut = AutoroidApp.instance.netCutManager
        return netCut.setInternetBlocked(packageName, block)
    }

    private suspend fun typeText(text: String): Boolean {
        if (text.isEmpty()) return true
        // Android `input text` treats %s as space; single-quote to prevent shell expansion
        val escaped = text.replace("'", "'\\''").replace(" ", "%s")
        val res = privilegeManager.executeElevated("input text '$escaped'")
        return res.isSuccess
    }

    private suspend fun pressKey(keyName: String): Boolean {
        val normalized = keyName.trim().uppercase()
        val keyCode = when (normalized) {
            "RECENTS" -> "KEYCODE_APP_SWITCH"
            else -> if (normalized.startsWith("KEYCODE_")) normalized else "KEYCODE_$normalized"
        }
        val res = privilegeManager.executeElevated("input keyevent $keyCode")
        return res.isSuccess
    }

    private fun unescapeXml(text: String): String {
        return text.replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
    }

    private suspend fun smartClickTextWithRetry(
        targetText: String,
        maxAttempts: Int = 3,
        retryDelayMs: Long = 500L
    ): Boolean {
        repeat(maxAttempts) { attempt ->
            val center = findTextCoordinates(targetText)
            if (center != null) {
                val tapRes = privilegeManager.executeElevated("input tap ${center.first} ${center.second}")
                return tapRes.isSuccess
            }
            if (attempt < maxAttempts - 1) delay(retryDelayMs)
        }
        return false
    }

    private suspend fun waitForText(
        targetText: String,
        timeoutMs: Long,
        tapWhenFound: Boolean
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1000L)
        while (System.currentTimeMillis() <= deadline) {
            val center = findTextCoordinates(targetText)
            if (center != null) {
                return if (tapWhenFound) {
                    privilegeManager.executeElevated("input tap ${center.first} ${center.second}").isSuccess
                } else {
                    true
                }
            }
            delay(600L)
        }
        return false
    }

    private suspend fun findTextCoordinates(targetText: String): Pair<Int, Int>? {
        val tmpDumpPath = "/data/local/tmp/autoroid_ui.xml"
        try {
            val dumpRes = privilegeManager.executeElevated("uiautomator dump $tmpDumpPath")
            if (!dumpRes.isSuccess && !dumpRes.stdout.contains("UI hierchary dumped")) {
                privilegeManager.executeElevated("uiautomator dump /sdcard/window_dump.xml")
            }

            var xmlRes = privilegeManager.executeElevated("cat $tmpDumpPath")
            if (!xmlRes.isSuccess || xmlRes.stdout.isBlank()) {
                xmlRes = privilegeManager.executeElevated("cat /sdcard/window_dump.xml")
            }

            val xml = xmlRes.stdout
            if (xml.isBlank()) return null

            val nodePattern = Pattern.compile("<node[^>]*?bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"[^>]*?>")
            val matcher = nodePattern.matcher(xml)

            var fallbackMatch: Pair<Int, Int>? = null

            while (matcher.find()) {
                val nodeSnippet = matcher.group(0) ?: continue
                val textAttrMatch = Regex("""\btext="([^"]*)"""").find(nodeSnippet)?.groupValues?.get(1)?.let { unescapeXml(it) } ?: ""
                val descAttrMatch = Regex("""\bcontent-desc="([^"]*)"""").find(nodeSnippet)?.groupValues?.get(1)?.let { unescapeXml(it) } ?: ""

                val x1 = matcher.group(1)?.toIntOrNull() ?: continue
                val y1 = matcher.group(2)?.toIntOrNull() ?: continue
                val x2 = matcher.group(3)?.toIntOrNull() ?: continue
                val y2 = matcher.group(4)?.toIntOrNull() ?: continue

                if (x2 <= x1 || y2 <= y1) continue

                val centerX = (x1 + x2) / 2
                val centerY = (y1 + y2) / 2

                val isExact = textAttrMatch.equals(targetText, ignoreCase = true) ||
                        descAttrMatch.equals(targetText, ignoreCase = true)
                if (isExact) {
                    return Pair(centerX, centerY)
                }

                if (fallbackMatch == null) {
                    val isSubstring = textAttrMatch.contains(targetText, ignoreCase = true) ||
                            descAttrMatch.contains(targetText, ignoreCase = true)
                    if (isSubstring) {
                        fallbackMatch = Pair(centerX, centerY)
                    }
                }
            }

            return fallbackMatch
        } finally {
            privilegeManager.executeElevated("rm -f $tmpDumpPath /sdcard/window_dump.xml")
        }
    }
}
