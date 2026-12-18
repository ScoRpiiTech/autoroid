package com.autoroid.app.feature.workflow.model

import org.json.JSONObject

sealed interface WorkflowStep {
    val stepType: String
    val displaySummary: String
    fun toJson(): JSONObject

    data class LaunchApp(
        val packageName: String,
        val appLabel: String = ""
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Open ${appLabel.ifBlank { packageName }}"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("package", packageName)
            put("label", appLabel)
        }

        companion object {
            const val TYPE = "LAUNCH_APP"
            fun fromJson(json: JSONObject) = LaunchApp(
                packageName = json.optString("package", ""),
                appLabel = json.optString("label", "")
            )
        }
    }

    data class TapCoordinate(
        val x: Int,
        val y: Int,
        val note: String = ""
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Tap ($x, $y)${if (note.isNotBlank()) " [$note]" else ""}"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("x", x)
            put("y", y)
            put("note", note)
        }

        companion object {
            const val TYPE = "TAP_COORDINATE"
            fun fromJson(json: JSONObject) = TapCoordinate(
                x = json.optInt("x", 0),
                y = json.optInt("y", 0),
                note = json.optString("note", "")
            )
        }
    }

    data class SmartClickText(
        val targetText: String
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Click text \"$targetText\""

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("targetText", targetText)
        }

        companion object {
            const val TYPE = "SMART_CLICK_TEXT"
            fun fromJson(json: JSONObject) = SmartClickText(
                targetText = json.optString("targetText", "")
            )
        }
    }

    data class WaitForText(
        val targetText: String,
        val timeoutMs: Long = 6000L,
        val tapWhenFound: Boolean = true
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String =
            if (tapWhenFound) "Wait & tap \"$targetText\" (${timeoutMs / 1000}s)"
            else "Wait for \"$targetText\" (${timeoutMs / 1000}s)"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("targetText", targetText)
            put("timeoutMs", timeoutMs)
            put("tapWhenFound", tapWhenFound)
        }

        companion object {
            const val TYPE = "WAIT_FOR_TEXT"
            fun fromJson(json: JSONObject) = WaitForText(
                targetText = json.optString("targetText", ""),
                timeoutMs = json.optLong("timeoutMs", 6000L),
                tapWhenFound = json.optBoolean("tapWhenFound", true)
            )
        }
    }

    data class TypeText(
        val text: String
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Type \"$text\""

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("text", text)
        }

        companion object {
            const val TYPE = "TYPE_TEXT"
            fun fromJson(json: JSONObject) = TypeText(
                text = json.optString("text", "")
            )
        }
    }

    data class PressKey(
        val keyName: String = "BACK"
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Press key $keyName"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("keyName", keyName)
        }

        companion object {
            const val TYPE = "PRESS_KEY"
            val SUPPORTED_KEYS = listOf("BACK", "HOME", "RECENTS", "ENTER", "POWER", "VOLUME_UP", "VOLUME_DOWN", "MEDIA_PLAY_PAUSE")
            fun fromJson(json: JSONObject) = PressKey(
                keyName = json.optString("keyName", "BACK")
            )
        }
    }

    data class BankShield(
        val enable: Boolean = true,
        val durationMinutes: Int = 5
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = when {
            !enable -> "Bank Shield: Restore Services"
            durationMinutes > 0 -> "Bank Shield: Engage (${durationMinutes}m timer)"
            else -> "Bank Shield: Engage (Manual)"
        }

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("enable", enable)
            put("durationMinutes", durationMinutes)
        }

        companion object {
            const val TYPE = "BANK_SHIELD"
            fun fromJson(json: JSONObject) = BankShield(
                enable = json.optBoolean("enable", true),
                durationMinutes = json.optInt("durationMinutes", 5)
            )
        }
    }

    data class SwitchDataSim(
        val targetSlotIndex: Int = -1 // -1 = Toggle Alternate SIM, 0 = SIM 1, 1 = SIM 2
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = when (targetSlotIndex) {
            0 -> "Switch Data SIM -> Slot 1"
            1 -> "Switch Data SIM -> Slot 2"
            else -> "Switch Data SIM -> Alternate"
        }

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("targetSlotIndex", targetSlotIndex)
        }

        companion object {
            const val TYPE = "SWITCH_DATA_SIM"
            fun fromJson(json: JSONObject) = SwitchDataSim(
                targetSlotIndex = json.optInt("targetSlotIndex", -1)
            )
        }
    }

    data class AppFreeze(
        val packageName: String,
        val appLabel: String = "",
        val freeze: Boolean = true
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String =
            "${if (freeze) "Freeze" else "Unfreeze"} ${appLabel.ifBlank { packageName }}"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("package", packageName)
            put("label", appLabel)
            put("freeze", freeze)
        }

        companion object {
            const val TYPE = "APP_FREEZE"
            fun fromJson(json: JSONObject) = AppFreeze(
                packageName = json.optString("package", ""),
                appLabel = json.optString("label", ""),
                freeze = json.optBoolean("freeze", true)
            )
        }
    }

    data class NetCutToggle(
        val packageName: String,
        val appLabel: String = "",
        val block: Boolean = true
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String =
            "NetCut: ${if (block) "Block" else "Allow"} ${appLabel.ifBlank { packageName }}"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("package", packageName)
            put("label", appLabel)
            put("block", block)
        }

        companion object {
            const val TYPE = "NETCUT_TOGGLE"
            fun fromJson(json: JSONObject) = NetCutToggle(
                packageName = json.optString("package", ""),
                appLabel = json.optString("label", ""),
                block = json.optBoolean("block", true)
            )
        }
    }

    data class Delay(
        val durationMs: Long
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Wait ${durationMs}ms"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("durationMs", durationMs)
        }

        companion object {
            const val TYPE = "DELAY"
            fun fromJson(json: JSONObject) = Delay(
                durationMs = json.optLong("durationMs", 500L)
            )
        }
    }

    data class Swipe(
        val startX: Int,
        val startY: Int,
        val endX: Int,
        val endY: Int,
        val durationMs: Int = 300
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Swipe ($startX, $startY) -> ($endX, $endY)"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("startX", startX)
            put("startY", startY)
            put("endX", endX)
            put("endY", endY)
            put("durationMs", durationMs)
        }

        companion object {
            const val TYPE = "SWIPE"
            fun fromJson(json: JSONObject) = Swipe(
                startX = json.optInt("startX", 0),
                startY = json.optInt("startY", 0),
                endX = json.optInt("endX", 0),
                endY = json.optInt("endY", 0),
                durationMs = json.optInt("durationMs", 300)
            )
        }
    }

    data class ShellCommand(
        val command: String
    ) : WorkflowStep {
        override val stepType: String = TYPE
        override val displaySummary: String = "Shell: $command"

        override fun toJson(): JSONObject = JSONObject().apply {
            put("type", TYPE)
            put("command", command)
        }

        companion object {
            const val TYPE = "SHELL_COMMAND"
            fun fromJson(json: JSONObject) = ShellCommand(
                command = json.optString("command", "")
            )
        }
    }

    companion object {
        fun parse(json: JSONObject): WorkflowStep? {
            return when (json.optString("type")) {
                LaunchApp.TYPE -> LaunchApp.fromJson(json)
                TapCoordinate.TYPE -> TapCoordinate.fromJson(json)
                SmartClickText.TYPE -> SmartClickText.fromJson(json)
                WaitForText.TYPE -> WaitForText.fromJson(json)
                TypeText.TYPE -> TypeText.fromJson(json)
                PressKey.TYPE -> PressKey.fromJson(json)
                BankShield.TYPE -> BankShield.fromJson(json)
                SwitchDataSim.TYPE -> SwitchDataSim.fromJson(json)
                AppFreeze.TYPE -> AppFreeze.fromJson(json)
                NetCutToggle.TYPE -> NetCutToggle.fromJson(json)
                Delay.TYPE -> Delay.fromJson(json)
                Swipe.TYPE -> Swipe.fromJson(json)
                ShellCommand.TYPE -> ShellCommand.fromJson(json)
                else -> null
            }
        }
    }
}
