package com.autoroid.app.feature.workflow.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autoroid.app.feature.workflow.model.Workflow
import com.autoroid.app.feature.workflow.model.WorkflowStep
import com.autoroid.app.feature.workflow.model.WorkflowTrigger
import com.autoroid.app.ui.theme.CardBorder
import com.autoroid.app.ui.theme.CardSurface
import com.autoroid.app.ui.theme.CyberCyan
import com.autoroid.app.ui.theme.DarkSurface
import com.autoroid.app.ui.theme.DeepBackground
import com.autoroid.app.ui.theme.NeonGreen
import com.autoroid.app.ui.theme.NeonRed
import com.autoroid.app.ui.theme.TextPrimary
import com.autoroid.app.ui.theme.TextSecondary
import java.util.UUID

private enum class AppPickerPurpose {
    LAUNCH_APP,
    FREEZE_APP,
    UNFREEZE_APP,
    NETCUT_BLOCK,
    NETCUT_ALLOW
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkflowEditorDialog(
    initialWorkflow: Workflow? = null,
    onDismiss: () -> Unit,
    onSave: (Workflow) -> Unit
) {
    var name by remember { mutableStateOf(initialWorkflow?.name ?: "") }
    var description by remember { mutableStateOf(initialWorkflow?.description ?: "") }
    val steps = remember {
        mutableStateListOf<WorkflowStep>().apply {
            initialWorkflow?.steps?.let { addAll(it) }
        }
    }
    val triggers = remember {
        mutableStateListOf<WorkflowTrigger>().apply {
            initialWorkflow?.triggers?.let { addAll(it) }
        }
    }

    var appPickerPurpose by remember { mutableStateOf<AppPickerPurpose?>(null) }
    var showStepTypeMenu by remember { mutableStateOf(false) }

    // Dialog state for adding specific step
    var addingStepType by remember { mutableStateOf<String?>(null) }
    var inputParam1 by remember { mutableStateOf("") }
    var inputParam2 by remember { mutableStateOf("") }
    var boolParam by remember { mutableStateOf(true) }
    var intParam by remember { mutableIntStateOf(5) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = if (initialWorkflow == null) "Create Workflow" else "Edit Workflow",
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Workflow Name") },
                    placeholder = { Text("e.g. Safe Banking Launch") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = customTextFieldColors(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    placeholder = { Text("e.g. Enable Bank Shield + open banking app") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = customTextFieldColors(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "STEPS (${steps.size})",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        color = CyberCyan
                    )

                    Box {
                        OutlinedButton(
                            onClick = { showStepTypeMenu = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyberCyan)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Step", color = CyberCyan, fontSize = 12.sp)
                        }

                        DropdownMenu(
                            expanded = showStepTypeMenu,
                            onDismissRequest = { showStepTypeMenu = false },
                            modifier = Modifier
                                .background(DarkSurface)
                                .heightIn(max = 380.dp)
                        ) {
                            // Native Autoroid System Actions
                            DropdownMenuItem(
                                text = { Text("Bank Shield (Enable / Restore)", color = NeonGreen, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showStepTypeMenu = false
                                    boolParam = true
                                    intParam = 5
                                    addingStepType = "BANK_SHIELD"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Switch Mobile Data SIM", color = NeonGreen, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showStepTypeMenu = false
                                    intParam = -1
                                    addingStepType = "SWITCH_SIM"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Freeze App (Deep Sleep)", color = NeonGreen, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showStepTypeMenu = false
                                    appPickerPurpose = AppPickerPurpose.FREEZE_APP
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Unfreeze App", color = NeonGreen, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showStepTypeMenu = false
                                    appPickerPurpose = AppPickerPurpose.UNFREEZE_APP
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("NetCut: Block App Internet", color = NeonGreen, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showStepTypeMenu = false
                                    appPickerPurpose = AppPickerPurpose.NETCUT_BLOCK
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("NetCut: Allow App Internet", color = NeonGreen, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showStepTypeMenu = false
                                    appPickerPurpose = AppPickerPurpose.NETCUT_ALLOW
                                }
                            )
                            HorizontalDivider(color = CardBorder, modifier = Modifier.padding(vertical = 4.dp))
                            // UI & App Automation Actions
                            DropdownMenuItem(
                                text = { Text("Launch App", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    appPickerPurpose = AppPickerPurpose.LAUNCH_APP
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Wait for Text (Smart Poll)", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = ""
                                    inputParam2 = "6"
                                    boolParam = true
                                    addingStepType = "WAIT_FOR_TEXT"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Smart Click (By Text)", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = ""
                                    addingStepType = "SMART_CLICK"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Type Text", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = ""
                                    addingStepType = "TYPE_TEXT"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Press System Key", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = "BACK"
                                    addingStepType = "PRESS_KEY"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Tap Coordinate (X, Y)", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = ""
                                    inputParam2 = ""
                                    addingStepType = "TAP_COORD"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Wait Delay (ms)", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = "800"
                                    addingStepType = "DELAY"
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Raw Shell Command", color = TextPrimary) },
                                onClick = {
                                    showStepTypeMenu = false
                                    inputParam1 = ""
                                    addingStepType = "SHELL"
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                    itemsIndexed(steps) { index, step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DeepBackground)
                                .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${index + 1}.",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    modifier = Modifier.width(20.dp)
                                )
                                Text(
                                    text = step.displaySummary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextPrimary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (index > 0) {
                                    IconButton(
                                        onClick = {
                                            val item = steps.removeAt(index)
                                            steps.add(index - 1, item)
                                        },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", tint = TextSecondary, modifier = Modifier.size(14.dp))
                                    }
                                }
                                if (index < steps.lastIndex) {
                                    IconButton(
                                        onClick = {
                                            val item = steps.removeAt(index)
                                            steps.add(index + 1, item)
                                        },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", tint = TextSecondary, modifier = Modifier.size(14.dp))
                                    }
                                }
                                IconButton(
                                    onClick = { steps.removeAt(index) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = NeonRed, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Triggers Section
                var showTriggerMenu by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EVENT TRIGGERS (${triggers.size})",
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NeonGreen
                    )

                    Box {
                        OutlinedButton(
                            onClick = { showTriggerMenu = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = NeonGreen)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Trigger", color = NeonGreen, fontSize = 12.sp)
                        }

                        DropdownMenu(
                            expanded = showTriggerMenu,
                            onDismissRequest = { showTriggerMenu = false },
                            modifier = Modifier.background(DarkSurface)
                        ) {
                            DropdownMenuItem(
                                text = { Text("⚡ Charger Connected", color = TextPrimary) },
                                onClick = {
                                    showTriggerMenu = false
                                    if (!triggers.any { it is WorkflowTrigger.PowerConnected }) {
                                        triggers.add(WorkflowTrigger.PowerConnected)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🔌 Charger Unplugged", color = TextPrimary) },
                                onClick = {
                                    showTriggerMenu = false
                                    if (!triggers.any { it is WorkflowTrigger.PowerDisconnected }) {
                                        triggers.add(WorkflowTrigger.PowerDisconnected)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🔓 Screen Unlocked", color = TextPrimary) },
                                onClick = {
                                    showTriggerMenu = false
                                    if (!triggers.any { it is WorkflowTrigger.ScreenUnlocked }) {
                                        triggers.add(WorkflowTrigger.ScreenUnlocked)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🔒 Screen Turned Off", color = TextPrimary) },
                                onClick = {
                                    showTriggerMenu = false
                                    if (!triggers.any { it is WorkflowTrigger.ScreenOff }) {
                                        triggers.add(WorkflowTrigger.ScreenOff)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🪫 Battery <= 20%", color = TextPrimary) },
                                onClick = {
                                    showTriggerMenu = false
                                    if (!triggers.any { it is WorkflowTrigger.BatteryLow }) {
                                        triggers.add(WorkflowTrigger.BatteryLow(20))
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🛜 Any Wi-Fi Connected", color = TextPrimary) },
                                onClick = {
                                    showTriggerMenu = false
                                    if (!triggers.any { it is WorkflowTrigger.WifiConnected }) {
                                        triggers.add(WorkflowTrigger.WifiConnected())
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (triggers.isEmpty()) {
                    Text(
                        text = "No automatic triggers attached. Runs on demand.",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        triggers.forEachIndexed { index, trigger ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DeepBackground)
                                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = trigger.displaySummary,
                                    fontSize = 11.sp,
                                    color = NeonGreen,
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(
                                    onClick = { triggers.removeAt(index) },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = NeonRed, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val workflow = Workflow(
                            id = initialWorkflow?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            description = description.trim(),
                            steps = steps.toList(),
                            triggers = triggers.toList(),
                            createdAt = initialWorkflow?.createdAt ?: System.currentTimeMillis()
                        )
                        onSave(workflow)
                    }
                },
                enabled = name.isNotBlank() && steps.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color.Black),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save Workflow", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )

    // Sub-dialog: App Picker (shared for Launch, Freeze, Unfreeze, NetCut)
    appPickerPurpose?.let { purpose ->
        AppPickerDialog(
            onDismiss = { appPickerPurpose = null },
            onAppSelected = { pkg, label ->
                when (purpose) {
                    AppPickerPurpose.LAUNCH_APP -> steps.add(WorkflowStep.LaunchApp(packageName = pkg, appLabel = label))
                    AppPickerPurpose.FREEZE_APP -> steps.add(WorkflowStep.AppFreeze(packageName = pkg, appLabel = label, freeze = true))
                    AppPickerPurpose.UNFREEZE_APP -> steps.add(WorkflowStep.AppFreeze(packageName = pkg, appLabel = label, freeze = false))
                    AppPickerPurpose.NETCUT_BLOCK -> steps.add(WorkflowStep.NetCutToggle(packageName = pkg, appLabel = label, block = true))
                    AppPickerPurpose.NETCUT_ALLOW -> steps.add(WorkflowStep.NetCutToggle(packageName = pkg, appLabel = label, block = false))
                }
                appPickerPurpose = null
            }
        )
    }

    // Sub-dialog: Input Prompts for configurable steps
    if (addingStepType != null) {
        AlertDialog(
            onDismissRequest = { addingStepType = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = when (addingStepType) {
                        "BANK_SHIELD" -> "Bank Shield Step"
                        "SWITCH_SIM" -> "Switch Mobile Data SIM"
                        "WAIT_FOR_TEXT" -> "Wait for Text on Screen"
                        "SMART_CLICK" -> "Smart Click by Text"
                        "TYPE_TEXT" -> "Type Text"
                        "PRESS_KEY" -> "Press System Key"
                        "TAP_COORD" -> "Tap Coordinate"
                        "DELAY" -> "Wait Delay"
                        "SHELL" -> "Custom Shell Command"
                        else -> "Configure Step"
                    },
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column {
                    when (addingStepType) {
                        "BANK_SHIELD" -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (boolParam) "Engage Bank Shield" else "Restore Accessibility",
                                    fontSize = 13.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                                Switch(
                                    checked = boolParam,
                                    onCheckedChange = { boolParam = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonGreen)
                                )
                            }
                            if (boolParam) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("Auto-disable timer:", fontSize = 12.sp, color = TextSecondary)
                                Spacer(modifier = Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(2, 5, 10, 15, 30, 0).forEach { mins ->
                                        val selected = intParam == mins
                                        Surface(
                                            color = if (selected) NeonGreen.copy(alpha = 0.18f) else DeepBackground,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, if (selected) NeonGreen else CardBorder),
                                            modifier = Modifier.clickable { intParam = mins }
                                        ) {
                                            Text(
                                                text = if (mins == 0) "Manual" else "${mins}m",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) NeonGreen else TextSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        "SWITCH_SIM" -> {
                            Text("Select target mobile data line:", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(-1 to "Toggle Alternate SIM", 0 to "SIM Slot 1 (Physical)", 1 to "SIM Slot 2 (eSIM / SIM 2)").forEach { (slot, label) ->
                                    val selected = intParam == slot
                                    Surface(
                                        color = if (selected) CyberCyan.copy(alpha = 0.16f) else DeepBackground,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (selected) CyberCyan else CardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { intParam = slot }
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (selected) CyberCyan else TextPrimary,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }
                        "WAIT_FOR_TEXT" -> {
                            Text("Polls the screen until matching text appears:", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = inputParam1,
                                onValueChange = { inputParam1 = it },
                                label = { Text("Target Text") },
                                placeholder = { Text("e.g. Confirm or Start") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = customTextFieldColors(),
                                singleLine = true
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = inputParam2,
                                onValueChange = { inputParam2 = it },
                                label = { Text("Timeout (seconds)") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = customTextFieldColors(),
                                singleLine = true
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Tap immediately when found", fontSize = 12.sp, color = TextPrimary)
                                Switch(
                                    checked = boolParam,
                                    onCheckedChange = { boolParam = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = CyberCyan)
                                )
                            }
                        }
                        "SMART_CLICK" -> {
                            Text("Enter button text to find on screen (retries automatically):", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = inputParam1,
                                onValueChange = { inputParam1 = it },
                                placeholder = { Text("Button Text") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = customTextFieldColors(),
                                singleLine = true
                            )
                        }
                        "TYPE_TEXT" -> {
                            Text("Enter text to inject into the focused input field:", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = inputParam1,
                                onValueChange = { inputParam1 = it },
                                placeholder = { Text("Text to type") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = customTextFieldColors(),
                                singleLine = true
                            )
                        }
                        "PRESS_KEY" -> {
                            Text("Choose Android system key:", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                WorkflowStep.PressKey.SUPPORTED_KEYS.forEach { key ->
                                    val selected = inputParam1 == key
                                    Surface(
                                        color = if (selected) CyberCyan.copy(alpha = 0.16f) else DeepBackground,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (selected) CyberCyan else CardBorder),
                                        modifier = Modifier.clickable { inputParam1 = key }
                                    ) {
                                        Text(
                                            text = key,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (selected) CyberCyan else TextSecondary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                        "TAP_COORD" -> {
                            Text("Screen Coordinates (use Pointer Location toggle if needed):", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row {
                                OutlinedTextField(
                                    value = inputParam1,
                                    onValueChange = { inputParam1 = it },
                                    label = { Text("X") },
                                    modifier = Modifier.weight(1f),
                                    colors = customTextFieldColors(),
                                    singleLine = true
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedTextField(
                                    value = inputParam2,
                                    onValueChange = { inputParam2 = it },
                                    label = { Text("Y") },
                                    modifier = Modifier.weight(1f),
                                    colors = customTextFieldColors(),
                                    singleLine = true
                                )
                            }
                        }
                        "DELAY" -> {
                            Text("Wait duration in milliseconds (1000ms = 1s):", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = inputParam1,
                                onValueChange = { inputParam1 = it },
                                placeholder = { Text("800") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = customTextFieldColors(),
                                singleLine = true
                            )
                        }
                        "SHELL" -> {
                            Text("Elevated command (runs with Root / Shizuku / Wireless ADB):", fontSize = 12.sp, color = TextSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = inputParam1,
                                onValueChange = { inputParam1 = it },
                                placeholder = { Text("e.g. am force-stop com.example.app") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = customTextFieldColors()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (addingStepType) {
                            "BANK_SHIELD" -> steps.add(WorkflowStep.BankShield(enable = boolParam, durationMinutes = intParam))
                            "SWITCH_SIM" -> steps.add(WorkflowStep.SwitchDataSim(targetSlotIndex = intParam))
                            "WAIT_FOR_TEXT" -> {
                                if (inputParam1.isNotBlank()) {
                                    val sec = (inputParam2.toLongOrNull() ?: 6L).coerceIn(1L, 60L)
                                    steps.add(WorkflowStep.WaitForText(inputParam1.trim(), sec * 1000L, boolParam))
                                }
                            }
                            "SMART_CLICK" -> if (inputParam1.isNotBlank()) steps.add(WorkflowStep.SmartClickText(inputParam1.trim()))
                            "TYPE_TEXT" -> if (inputParam1.isNotEmpty()) steps.add(WorkflowStep.TypeText(inputParam1))
                            "PRESS_KEY" -> if (inputParam1.isNotBlank()) steps.add(WorkflowStep.PressKey(inputParam1))
                            "TAP_COORD" -> {
                                val x = inputParam1.toIntOrNull()
                                val y = inputParam2.toIntOrNull()
                                if (x != null && y != null) steps.add(WorkflowStep.TapCoordinate(x, y))
                            }
                            "DELAY" -> {
                                val ms = inputParam1.toLongOrNull() ?: 800L
                                steps.add(WorkflowStep.Delay(ms))
                            }
                            "SHELL" -> if (inputParam1.isNotBlank()) steps.add(WorkflowStep.ShellCommand(inputParam1.trim()))
                        }
                        addingStepType = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { addingStepType = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun customTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CyberCyan,
    unfocusedBorderColor = CardBorder,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = CyberCyan,
    unfocusedLabelColor = TextSecondary
)
