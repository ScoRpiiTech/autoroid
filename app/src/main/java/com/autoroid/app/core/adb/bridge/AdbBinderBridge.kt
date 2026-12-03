package com.autoroid.app.core.adb.bridge

import android.os.Binder
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Holds the live UID-2000 Binder bridge received from [AutoroidShellServer].
 */
object AdbBinderBridge {

    const val DESCRIPTOR = "com.autoroid.app.IAutoroidShellService"
    const val TRANSACTION_PING = IBinder.FIRST_CALL_TRANSACTION
    const val TRANSACTION_TRANSACT = IBinder.FIRST_CALL_TRANSACTION + 1

    const val METHOD_ATTACH_BINDER = "attachBinder"
    const val EXTRA_SERVER_BINDER = "server_binder"
    const val EXTRA_CLIENT_BINDER = "client_binder"

    /**
     * Held in the app process so [AutoroidShellServer] can linkToDeath and exit
     * cleanly whenever the app process terminates.
     */
    val clientKeepAliveBinder: Binder = Binder()

    @Volatile
    private var expectedToken: String? = null

    @Volatile
    private var serverBinder: IBinder? = null

    private val _isBridgeAlive = MutableStateFlow(false)
    val isBridgeAlive: StateFlow<Boolean> = _isBridgeAlive.asStateFlow()

    fun issueToken(): String {
        val token = UUID.randomUUID().toString()
        expectedToken = token
        return token
    }

    @Synchronized
    fun attach(token: String, binder: IBinder): Boolean {
        val currentExpected = expectedToken
        if (currentExpected.isNullOrBlank() || token != currentExpected) {
            return false
        }
        serverBinder = binder
        _isBridgeAlive.value = binder.isBinderAlive && binder.pingBinder()
        runCatching {
            binder.linkToDeath(
                {
                    synchronized(this) {
                        if (serverBinder === binder) {
                            serverBinder = null
                            _isBridgeAlive.value = false
                        }
                    }
                },
                0
            )
        }
        return _isBridgeAlive.value
    }

    fun isAlive(): Boolean {
        val binder = serverBinder ?: return false
        val alive = runCatching { binder.isBinderAlive && binder.pingBinder() }.getOrDefault(false)
        if (!alive) {
            serverBinder = null
        }
        _isBridgeAlive.value = alive
        return alive
    }

    fun getServerBinder(): IBinder? = if (isAlive()) serverBinder else null

    @Synchronized
    fun clear() {
        serverBinder = null
        expectedToken = null
        _isBridgeAlive.value = false
    }
}
