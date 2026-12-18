package com.autoroid.app.feature.tiles

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.autoroid.app.AutoroidApp
import com.autoroid.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BankModeTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val accessibilityController by lazy {
        AutoroidApp.instance.accessibilityController
    }

    override fun onStartListening() {
        super.onStartListening()
        serviceScope.launch {
            accessibilityController.refreshState()
            updateTileState()
        }
    }

    override fun onClick() {
        super.onClick()
        serviceScope.launch {
            accessibilityController.toggleBankMode()
            updateTileState()
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val isActive = accessibilityController.isBankModeActive.value
        val runningCount = accessibilityController.activeServicesList.value.size
        val pausedCount = accessibilityController.pausedServicesList.value.size
        val remaining = accessibilityController.getRemainingMinutesLabel()

        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_bank_mode)
        tile.subtitle = when {
            isActive && remaining != null -> "Protected • $remaining"
            isActive -> "Protected ($pausedCount Paused)"
            runningCount > 0 -> "Off • $runningCount Active"
            else -> "All Clear"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_shield)
        tile.updateTile()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        /**
         * Prompts Android 13+ users with the native dialog to pin the Bank Shield
         * toggle directly to their top Quick Settings bar.
         */
        fun requestPinToQuickSettings(context: Context, onFeedback: (String) -> Unit) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onFeedback("Pull down Quick Settings, tap Edit (pencil), and drag 'Bank Shield' to your top bar.")
                return
            }
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm == null) {
                onFeedback("Unable to open Quick Settings prompt. Add 'Bank Shield' manually via Quick Settings Edit.")
                return
            }
            try {
                sbm.requestAddTileService(
                    ComponentName(context, BankModeTileService::class.java),
                    context.getString(R.string.tile_bank_mode),
                    Icon.createWithResource(context, R.drawable.ic_shield),
                    context.mainExecutor
                ) { resultCode ->
                    val msg = when (resultCode) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            "Bank Shield tile pinned to your top Quick Settings bar!"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            "Bank Shield tile is already in your top Quick Settings bar."
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                            "Tile not added. You can pin it anytime from here."
                        else ->
                            "Quick Settings prompt finished."
                    }
                    onFeedback(msg)
                }
            } catch (e: Exception) {
                onFeedback("Could not request tile pin: ${e.message}")
            }
        }
    }
}
