package com.autoroid.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autoroid.app.AutoroidApp
import com.autoroid.app.core.native.NativeEngine
import com.autoroid.app.core.privilege.PrivilegeLevel
import com.autoroid.app.feature.accessibility.AccessibilityController
import com.autoroid.app.feature.telephony.SimSlotInfo
import com.autoroid.app.feature.telephony.TelephonyController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainViewModel : ViewModel() {

    private val privilegeManager = AutoroidApp.instance.privilegeManager
    private val accessibilityController = AutoroidApp.instance.accessibilityController
    private val telephonyController = AutoroidApp.instance.telephonyController
    private val workflowRepository = AutoroidApp.instance.workflowRepository
    private val workflowRunner = AutoroidApp.instance.workflowRunner
    private val pointerLocationHelper = AutoroidApp.instance.pointerLocationHelper
    private val updateManager = AutoroidApp.instance.updateManager
    private val simScheduleManager = AutoroidApp.instance.simScheduleManager
    private val imsRepository = AutoroidApp.instance.imsRepository
    private val imsController = AutoroidApp.instance.imsController

    val privilegeLevel: StateFlow<PrivilegeLevel> = privilegeManager.currentLevel
    val isBankModeActive: StateFlow<Boolean> = accessibilityController.isBankModeActive
    val activeServicesList: StateFlow<List<String>> = accessibilityController.activeServicesList
    val pausedServicesList: StateFlow<List<String>> = accessibilityController.pausedServicesList
    val bankModeTimerDurationMinutes: StateFlow<Int> = accessibilityController.timerDurationMinutes
    val bankModeTimerEndTimeMs: StateFlow<Long> = accessibilityController.timerEndTimeMs
    val simSlots: StateFlow<List<SimSlotInfo>> = telephonyController.simSlots
    val activeDataSubId: StateFlow<Int?> = telephonyController.activeDataSubId
    val simSchedule: StateFlow<com.autoroid.app.feature.telephony.schedule.model.SimSchedule> = simScheduleManager.schedule
    val imsConfigs: StateFlow<Map<Int, com.autoroid.app.feature.telephony.ims.model.ImsConfig>> = imsRepository.configs
    val isImsApplying: StateFlow<Boolean> = imsController.isApplying
    val imsLastResult: StateFlow<String?> = imsController.lastResult
    val workflows: StateFlow<List<com.autoroid.app.feature.workflow.model.Workflow>> = workflowRepository.workflows
    val executionState: StateFlow<com.autoroid.app.feature.workflow.runner.ExecutionState> = workflowRunner.executionState
    val isPointerLocationActive: StateFlow<Boolean> = pointerLocationHelper.isPointerLocationActive
    val updateStatus: StateFlow<com.autoroid.app.feature.update.model.UpdateStatus> = updateManager.updateStatus
    val currentVersion: String = updateManager.currentVersion

    private val appFreezerManager = AutoroidApp.instance.appFreezerManager
    val frozenApps: StateFlow<List<com.autoroid.app.feature.freezer.model.FrozenApp>> = appFreezerManager.installedApps
    val isFreezerBusy: StateFlow<Boolean> = appFreezerManager.isBusy

    private val netCutManager = AutoroidApp.instance.netCutManager
    val netCutApps: StateFlow<List<com.autoroid.app.feature.netcut.model.NetCutApp>> = netCutManager.apps
    val isNetCutBusy: StateFlow<Boolean> = netCutManager.isBusy

    private val shizukuStarterManager = AutoroidApp.instance.shizukuStarterManager
    val isShizukuDaemonRunning: StateFlow<Boolean> = shizukuStarterManager.isRunning
    val wirelessAdbPort: StateFlow<Int?> = shizukuStarterManager.wirelessAdbPort

    private val wirelessAdbManager = AutoroidApp.instance.wirelessAdbManager
    val isWirelessAdbConnected: StateFlow<Boolean> = wirelessAdbManager.isConnected
    val isWirelessAdbBridgeAlive: StateFlow<Boolean> = wirelessAdbManager.isBinderBridgeAlive
    val isWirelessAdbPaired: StateFlow<Boolean> = wirelessAdbManager.isPaired
    val wirelessAdbConnectPort: StateFlow<Int?> = wirelessAdbManager.connectPort
    val wirelessAdbPairingPort: StateFlow<Int?> = wirelessAdbManager.pairingPort
    val isWirelessAdbBusy: StateFlow<Boolean> = wirelessAdbManager.isBusy
    val wirelessAdbStatus: StateFlow<String?> = wirelessAdbManager.lastStatus

    private val _nativeVersion = MutableStateFlow("Initializing...")
    val nativeVersion: StateFlow<String> = _nativeVersion.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<String>>(emptyList())
    val consoleLogs: StateFlow<List<String>> = _consoleLogs.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _uiEvent = kotlinx.coroutines.flow.MutableSharedFlow<String>()
    val uiEvent: kotlinx.coroutines.flow.SharedFlow<String> = _uiEvent.asSharedFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    init {
        log("Autoroid Engine starting up...")
        loadNativeInfo()
        refreshAll()
    }

    private fun loadNativeInfo() {
        try {
            val ver = NativeEngine.getNativeCoreVersion()
            _nativeVersion.value = ver
            log("Native Bridge: $ver")
        } catch (e: Throwable) {
            _nativeVersion.value = "Native Core fallback (pure ART)"
            log("Native Bridge fallback: ${e.message}")
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _isBusy.value = true
            var level = privilegeManager.refresh()
            if (!level.hasShellAccess && wirelessAdbManager.isPaired.value) {
                if (wirelessAdbManager.tryAutoConnect()) {
                    level = privilegeManager.refresh()
                }
            }
            log("Elevated privilege status: ${level.label}")

            if (level.hasShellAccess) {
                privilegeManager.executeElevated("pm grant com.autoroid.app android.permission.READ_PHONE_STATE")
                privilegeManager.executeElevated("pm grant com.autoroid.app android.permission.WRITE_SECURE_SETTINGS")
                privilegeManager.executeElevated("pm grant com.autoroid.app android.permission.POST_NOTIFICATIONS")
            }

            accessibilityController.refreshState()
            telephonyController.refreshSimState()
            pointerLocationHelper.refreshState()
            _isBusy.value = false
        }
    }

    fun isPackageInstalled(packageName: String): Boolean {
        if (packageName.isBlank()) return true
        return try {
            AutoroidApp.instance.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun runWorkflow(workflow: com.autoroid.app.feature.workflow.model.Workflow) {
        viewModelScope.launch {
            val requiresShell = workflow.steps.any { step ->
                step !is com.autoroid.app.feature.workflow.model.WorkflowStep.BankShield &&
                    step !is com.autoroid.app.feature.workflow.model.WorkflowStep.LaunchApp &&
                    step !is com.autoroid.app.feature.workflow.model.WorkflowStep.Delay
            }
            if (requiresShell && !privilegeLevel.value.hasShellAccess) {
                _uiEvent.emit("Elevation Required: Connect Wireless ADB, Shizuku, or Root to run this workflow.")
                log("Workflow ignored: No active shell elevation.")
                return@launch
            }
            if (!requiresShell && privilegeLevel.value == PrivilegeLevel.NONE) {
                _uiEvent.emit("Elevation Required: Grant WRITE_SECURE_SETTINGS, Wireless ADB, Shizuku, or Root.")
                log("Workflow ignored: PrivilegeLevel.NONE.")
                return@launch
            }

            // Check if workflow contains an app launch for an uninstalled app
            val missingAppStep = workflow.steps.filterIsInstance<com.autoroid.app.feature.workflow.model.WorkflowStep.LaunchApp>()
                .firstOrNull { !isPackageInstalled(it.packageName) }
            if (missingAppStep != null) {
                val appName = missingAppStep.appLabel.ifBlank { missingAppStep.packageName }
                _uiEvent.emit("⚠️ Target app \"$appName\" is not installed on this device.")
                log("Workflow warning: App \"$appName\" (${missingAppStep.packageName}) is not installed.")
            } else {
                _uiEvent.emit("⚡ Running workflow: \"${workflow.name}\"...")
            }

            log("Triggering Workflow: \"${workflow.name}\" (${workflow.steps.size} steps)")
            val success = workflowRunner.executeWorkflow(workflow)
            if (success) {
                _uiEvent.emit("✅ Workflow \"${workflow.name}\" completed successfully.")
                log("Workflow \"${workflow.name}\" executed successfully.")
            } else {
                _uiEvent.emit("⚠️ Workflow \"${workflow.name}\" finished with issues.")
                log("Workflow \"${workflow.name}\" finished with issues.")
            }
        }
    }

    fun saveWorkflow(workflow: com.autoroid.app.feature.workflow.model.Workflow) {
        viewModelScope.launch {
            workflowRepository.saveWorkflow(workflow)
            _uiEvent.emit("Saved workflow: \"${workflow.name}\"")
            log("Saved workflow: \"${workflow.name}\"")
        }
    }

    fun deleteWorkflow(id: String) {
        viewModelScope.launch {
            workflowRepository.deleteWorkflow(id)
            _uiEvent.emit("Workflow deleted.")
            log("Deleted workflow.")
        }
    }

    fun togglePointerLocation() {
        viewModelScope.launch {
            if (privilegeLevel.value == PrivilegeLevel.NONE) {
                _uiEvent.emit("⚠️ Elevation Required: Connect Shizuku or grant Root to toggle touch coordinates.")
                log("Pointer Location failed: Neither Root nor Shizuku is connected.")
                return@launch
            }
            val enabled = pointerLocationHelper.toggle()
            if (enabled) {
                _uiEvent.emit("🎯 Touch Coordinates ON: Status bar now shows live (X, Y) touch positions.")
            } else {
                _uiEvent.emit("🎯 Touch Coordinates OFF.")
            }
            log("Screen Coordinate Overlay (Pointer Location): ${if (enabled) "ENABLED" else "DISABLED"}")
        }
    }

    fun toggleBankMode() {
        viewModelScope.launch {
            if (privilegeLevel.value == PrivilegeLevel.NONE) {
                _uiEvent.emit("⚠️ Elevation Required: Connect Shizuku or grant Root to use Bank Mode.")
                log("Bank Mode failed: Neither Root nor Shizuku is connected.")
                return@launch
            }
            _isBusy.value = true
            val willEnable = !isBankModeActive.value
            val servicesCount = activeServicesList.value.size
            val pausedCount = pausedServicesList.value.size

            if (willEnable && servicesCount == 0) {
                _uiEvent.emit("ℹ️ All Clear: No accessibility services are active on your device. Banking apps are already safe!")
                log("Bank Mode: 0 services active, no pausing needed.")
                _isBusy.value = false
                return@launch
            }

            log("Toggling Bank Mode -> ${if (willEnable) "ACTIVATE (Pause Accessibility)" else "RESTORE"}")
            val res = accessibilityController.toggleBankMode()
            if (res.isSuccess) {
                if (willEnable) {
                    val mins = bankModeTimerDurationMinutes.value
                    val timerNote = if (mins > 0) " Auto-restoring in ${mins}m." else " Manual restore."
                    _uiEvent.emit("Bank Shield active: $servicesCount service(s) paused.$timerNote")
                } else {
                    _uiEvent.emit("Restored $pausedCount accessibility service(s).")
                }
                log("Bank Mode updated successfully.")
            } else {
                val err = res.stderr.ifBlank { "Exit code ${res.exitCode}" }
                _uiEvent.emit("Bank Mode failed: $err")
                log("Bank Mode failed: $err")
            }
            _isBusy.value = false
        }
    }

    fun setBankModeTimerMinutes(minutes: Int) {
        accessibilityController.setTimerDurationMinutes(minutes)
        viewModelScope.launch {
            val label = if (minutes > 0) "${minutes} min auto-disable" else "Manual restore (no timer)"
            _uiEvent.emit("Bank Shield timer set to $label")
            log("Bank Shield timer preference: $label")
        }
    }

    fun extendBankModeTimer(extraMinutes: Int = 5) {
        if (accessibilityController.extendTimer(extraMinutes)) {
            viewModelScope.launch {
                _uiEvent.emit("Extended Bank Shield timer by +${extraMinutes}m")
                log("Extended Bank Shield timer by +${extraMinutes}m")
            }
        }
    }

    fun pinBankShieldTile() {
        com.autoroid.app.feature.tiles.BankModeTileService.requestPinToQuickSettings(
            AutoroidApp.instance
        ) { msg ->
            viewModelScope.launch {
                _uiEvent.emit(msg)
                log("Quick Settings Tile: $msg")
            }
        }
    }

    fun toggleAlternateSim() {
        viewModelScope.launch {
            if (!privilegeLevel.value.hasShellAccess) {
                _uiEvent.emit("⚠️ Elevation Required: Connect Wireless ADB, Shizuku, or Root to switch SIMs.")
                log("SIM switch failed: No active shell elevation.")
                return@launch
            }
            val slots = simSlots.value
            if (slots.size < 2) {
                _uiEvent.emit("ℹ️ Dual-SIM switching requires at least 2 active SIM cards (Physical SIM + eSIM).")
                log("SIM switch ignored: Only ${slots.size} SIM detected.")
                return@launch
            }
            _isBusy.value = true
            val currentSub = activeDataSubId.value
            val target = slots.firstOrNull { it.subscriptionId != currentSub } ?: slots.firstOrNull { !it.isDefaultData } ?: slots[0]
            log("Switching Mobile Data to ${target.simType} (${target.displayLabel}, SubId: ${target.subscriptionId})...")
            _uiEvent.emit("📶 Switching data to ${target.simType} (${target.displayLabel})...")

            val res = telephonyController.switchToSubId(target.subscriptionId)
            if (res.isSuccess) {
                _uiEvent.emit("📶 Active Mobile Data is now on ${target.simType} (${target.displayLabel}).")
                log("Data switch succeeded: ${target.simType} (${target.displayLabel}) is active.")
            } else {
                val err = res.stderr.ifBlank { "Exit code ${res.exitCode}" }
                _uiEvent.emit("⚠️ Data switch failed: $err")
                log("Data switch command failed: $err")
            }
            _isBusy.value = false
        }
    }

    fun switchToSubId(subId: Int) {
        viewModelScope.launch {
            if (!privilegeLevel.value.hasShellAccess) {
                _uiEvent.emit("⚠️ Elevation Required: Connect Wireless ADB, Shizuku, or Root to switch SIMs.")
                return@launch
            }
            val target = simSlots.value.firstOrNull { it.subscriptionId == subId }
            val label = target?.let { "${it.simType} (${it.displayLabel})" } ?: "SubId $subId"
            _isBusy.value = true
            log("Switching Data SIM to $label")
            _uiEvent.emit("📶 Switching data to $label...")
            val res = telephonyController.switchToSubId(subId)
            if (res.isSuccess) {
                _uiEvent.emit("📶 Mobile data switched to $label.")
                log("Switched to $label.")
            } else {
                val err = res.stderr.ifBlank { "Exit code ${res.exitCode}" }
                _uiEvent.emit("⚠️ SIM switch failed: $err")
                log("SIM switch failed: $err")
            }
            _isBusy.value = false
        }
    }

    fun updateSimSchedule(schedule: com.autoroid.app.feature.telephony.schedule.model.SimSchedule) {
        viewModelScope.launch {
            simScheduleManager.updateSchedule(schedule)
            val windowSim = simSlots.value.firstOrNull { it.subscriptionId == schedule.windowSubId }?.displayLabel ?: "SIM ${schedule.windowSubId}"
            val defaultSim = simSlots.value.firstOrNull { it.subscriptionId == schedule.defaultSubId }?.displayLabel ?: "SIM ${schedule.defaultSubId}"
            _uiEvent.emit("⏰ Schedule saved: ${schedule.formattedStartTime} - ${schedule.formattedEndTime} ($windowSim) / Other: ($defaultSim)")
            log("SIM Schedule updated: ${schedule.formattedStartTime} - ${schedule.formattedEndTime} enabled=${schedule.isEnabled}")
        }
    }

    fun toggleSimSchedule(enabled: Boolean) {
        viewModelScope.launch {
            simScheduleManager.toggleSchedule(enabled)
            if (enabled) {
                _uiEvent.emit("⏰ SIM Auto-Schedule ENABLED.")
            } else {
                _uiEvent.emit("⏰ SIM Auto-Schedule PAUSED.")
            }
            log("SIM Auto-Schedule: ${if (enabled) "ENABLED" else "PAUSED"}")
        }
    }

    fun getImsConfig(slotIndex: Int, subId: Int): com.autoroid.app.feature.telephony.ims.model.ImsConfig {
        return imsRepository.getConfig(slotIndex, subId)
    }

    fun saveImsConfig(config: com.autoroid.app.feature.telephony.ims.model.ImsConfig) {
        imsRepository.saveConfig(config)
    }

    fun applyImsConfig(slotIndex: Int, subId: Int, config: com.autoroid.app.feature.telephony.ims.model.ImsConfig) {
        viewModelScope.launch {
            _isBusy.value = true
            log("Applying IMS overrides for Slot $slotIndex (SubId $subId)...")
            val res = imsController.applyConfig(slotIndex, subId, config)
            if (res.isSuccess) {
                _uiEvent.emit("⚡ IMS overrides active on SIM ${slotIndex + 1}!")
                log(res.getOrNull() ?: "IMS overrides applied.")
            } else {
                val err = res.exceptionOrNull()?.message ?: "Unknown error"
                _uiEvent.emit("⚠️ IMS override failed: $err")
                log("[ERR] IMS override failed: $err")
            }
            _isBusy.value = false
        }
    }

    fun applyImsToAllActiveSims() {
        viewModelScope.launch {
            _isBusy.value = true
            log("Applying IMS overrides to all active SIMs...")
            val res = imsController.applyToAllActiveSims()
            if (res.isSuccess) {
                _uiEvent.emit("⚡ IMS overrides active on all SIMs!")
                log(res.getOrNull() ?: "IMS applied to all SIMs.")
            } else {
                val err = res.exceptionOrNull()?.message ?: "Unknown error"
                _uiEvent.emit("⚠️ Failed to apply to all SIMs: $err")
                log("[ERR] Failed to apply to all SIMs: $err")
            }
            _isBusy.value = false
        }
    }

    fun resetImsConfig(slotIndex: Int, subId: Int) {
        viewModelScope.launch {
            _isBusy.value = true
            log("Reverting carrier configs for SIM ${slotIndex + 1} to factory defaults...")
            val res = imsController.clearConfig(slotIndex, subId)
            if (res.isSuccess) {
                _uiEvent.emit("↺ Factory carrier configs restored for SIM ${slotIndex + 1}.")
                log(res.getOrNull() ?: "Factory configs restored.")
            } else {
                val err = res.exceptionOrNull()?.message ?: "Failed"
                _uiEvent.emit("⚠️ Reset failed: $err")
                log("[ERR] Reset failed: $err")
            }
            _isBusy.value = false
        }
    }

    fun executeCustomCommand(command: String) {
        if (command.isBlank()) return
        viewModelScope.launch {
            if (!privilegeLevel.value.hasShellAccess) {
                _uiEvent.emit("⚠️ Elevation Required: Connect Wireless ADB, Shizuku, or Root to run commands.")
                log("[ERR] Active shell elevation required to execute commands.")
                return@launch
            }
            log("> $command")
            val res = privilegeManager.executeElevated(command)
            if (res.stdout.isNotBlank()) {
                log(res.stdout)
            }
            if (res.stderr.isNotBlank()) {
                log("[ERR] ${res.stderr}")
            }
            log("Process finished (exit: ${res.exitCode})")
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            log("Checking GitHub (ScoRpiiTech/autoroid) for updates...")
            val info = updateManager.checkForUpdates()
            if (info != null && info.hasUpdate) {
                log("New version available: ${info.latestVersion}")
            } else {
                log("No new updates found.")
            }
        }
    }

    fun downloadAndInstallUpdate(info: com.autoroid.app.feature.update.model.UpdateInfo) {
        viewModelScope.launch {
            log("Downloading update from GitHub: ${info.latestVersion}...")
            updateManager.downloadAndInstall(info)
        }
    }

    // App Freezer actions
    fun freezeApp(packageName: String) {
        viewModelScope.launch {
            log("Freezing app: $packageName...")
            val success = appFreezerManager.freezeApp(packageName)
            if (success) {
                _uiEvent.emit("❄️ Suspended and stopped $packageName")
                log("App $packageName frozen successfully.")
            } else {
                _uiEvent.emit("⚠️ Failed freezing $packageName")
            }
        }
    }

    fun unfreezeApp(packageName: String) {
        viewModelScope.launch {
            log("Unfreezing app: $packageName...")
            val success = appFreezerManager.unfreezeApp(packageName)
            if (success) {
                _uiEvent.emit("🟢 Restored $packageName")
                log("App $packageName unfrozen.")
            } else {
                _uiEvent.emit("⚠️ Failed unfreezing $packageName")
            }
        }
    }

    fun setAutoFreeze(packageName: String, enabled: Boolean) {
        appFreezerManager.setAutoFreeze(packageName, enabled)
        log("Auto-freeze for $packageName: $enabled")
    }

    fun launchApp(packageName: String) {
        viewModelScope.launch {
            appFreezerManager.launchApp(packageName)
        }
    }

    fun refreshFreezerApps() {
        viewModelScope.launch {
            appFreezerManager.refreshApps()
        }
    }

    // NetCut Firewall actions
    fun setInternetBlocked(packageName: String, blocked: Boolean) {
        viewModelScope.launch {
            log("NetCut: ${if (blocked) "Cutting" else "Restoring"} internet for $packageName...")
            val success = netCutManager.setInternetBlocked(packageName, blocked)
            if (success) {
                val msg = if (blocked) "🚫 Cut internet for $packageName" else "🌐 Restored internet for $packageName"
                _uiEvent.emit(msg)
                log(msg)
            } else {
                _uiEvent.emit("⚠️ NetCut rule failed for $packageName")
            }
        }
    }

    fun refreshNetCutApps() {
        viewModelScope.launch {
            netCutManager.refreshApps()
        }
    }

    // Shizuku Auto-Starter actions
    fun startShizukuDaemon() {
        viewModelScope.launch {
            log("Starting Shizuku daemon...")
            _isBusy.value = true
            val success = shizukuStarterManager.startShizuku()
            if (success) {
                _uiEvent.emit("⚡ Shizuku daemon started successfully!")
                log("Shizuku daemon started.")
                refreshAll()
            } else {
                _uiEvent.emit("ℹ️ Launched Shizuku manager to start via Wireless ADB")
            }
            _isBusy.value = false
        }
    }

    fun openShizukuApp() {
        shizukuStarterManager.openShizukuApp()
    }

    fun isShizukuInstalled(): Boolean {
        return shizukuStarterManager.isShizukuInstalled()
    }

    // Built-in Wireless ADB actions
    fun startWirelessAdbDiscovery() {
        wirelessAdbManager.startDiscovery()
    }

    fun stopWirelessAdbDiscovery() {
        wirelessAdbManager.stopDiscovery()
    }

    fun pairWirelessAdb(pairingCode: String, pairingPort: Int? = null, connectPort: Int? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            log("Pairing built-in Wireless ADB (code=${pairingCode.trim()}, pairPort=${pairingPort ?: "auto"})...")
            val res = wirelessAdbManager.pairAndConnect(pairingCode, pairingPort, connectPort)
            if (res.isSuccess) {
                _uiEvent.emit("⚡ ${res.getOrNull()}")
                log(res.getOrNull() ?: "Wireless ADB paired & connected.")
                refreshAll()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Pairing failed"
                _uiEvent.emit("⚠️ $err")
                log("[ERR] $err")
            }
            _isBusy.value = false
        }
    }

    fun connectWirelessAdb(port: Int? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            log("Connecting built-in Wireless ADB (port=${port ?: "auto-mDNS"})...")
            val res = wirelessAdbManager.connect(port)
            if (res.isSuccess) {
                _uiEvent.emit("⚡ ${res.getOrNull()}")
                log(res.getOrNull() ?: "Wireless ADB connected.")
                refreshAll()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Connect failed"
                _uiEvent.emit("⚠️ $err")
                log("[ERR] $err")
            }
            _isBusy.value = false
        }
    }

    fun disconnectWirelessAdb() {
        viewModelScope.launch {
            wirelessAdbManager.disconnect()
            _uiEvent.emit("Wireless ADB disconnected.")
            log("Wireless ADB disconnected.")
            refreshAll()
        }
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    fun log(msg: String) {
        val timestamp = timeFormat.format(Date())
        _consoleLogs.value = listOf("[$timestamp] $msg") + _consoleLogs.value.take(49)
    }
}
