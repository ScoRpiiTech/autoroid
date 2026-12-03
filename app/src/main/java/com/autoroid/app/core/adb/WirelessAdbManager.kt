package com.autoroid.app.core.adb

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.autoroid.app.core.adb.bridge.AdbBinderBridge
import com.autoroid.app.core.privilege.CommandResult
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Manages Autoroid's built-in Android 11+ Wireless ADB (TLS 1.3 + SPAKE2) client
 * and its UID-2000 [AutoroidShellServer] Binder bridge — eliminating any external
 * dependency on the Shizuku app.
 */
class WirelessAdbManager(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val connectionMutex = Mutex()
    private val manager: AutoroidAdbConnectionManager by lazy {
        AutoroidAdbConnectionManager.getInstance(context)
    }

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    val isBinderBridgeAlive: StateFlow<Boolean> = AdbBinderBridge.isBridgeAlive

    private val _isPaired = MutableStateFlow(prefs.getBoolean(KEY_IS_PAIRED, false))
    val isPaired: StateFlow<Boolean> = _isPaired.asStateFlow()

    private val _connectPort = MutableStateFlow<Int?>(null)
    val connectPort: StateFlow<Int?> = _connectPort.asStateFlow()

    private val _pairingPort = MutableStateFlow<Int?>(null)
    val pairingPort: StateFlow<Int?> = _pairingPort.asStateFlow()

    private val _discoveredHost = MutableStateFlow<String>("127.0.0.1")
    val discoveredHost: StateFlow<String> = _discoveredHost.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastStatus = MutableStateFlow<String?>(null)
    val lastStatus: StateFlow<String?> = _lastStatus.asStateFlow()

    private var connectMdns: LocalAdbMdns? = null
    private var pairingMdns: LocalAdbMdns? = null

    fun startDiscovery() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (connectMdns == null) {
            connectMdns = LocalAdbMdns(context, LocalAdbMdns.TYPE_CONNECT) { host, port ->
                _connectPort.value = port
                if (!host.isNullOrBlank()) _discoveredHost.value = host
            }
        }
        connectMdns?.start()

        if (pairingMdns == null) {
            pairingMdns = LocalAdbMdns(context, LocalAdbMdns.TYPE_PAIRING) { host, port ->
                _pairingPort.value = port
                if (!host.isNullOrBlank()) _discoveredHost.value = host
            }
        }
        pairingMdns?.start()
    }

    fun stopDiscovery() {
        connectMdns?.stop()
        pairingMdns?.stop()
    }

    fun isConnectedAndReady(): Boolean {
        val connected = runCatching { manager.isConnected }.getOrDefault(false)
        _isConnected.value = connected
        return connected
    }

    /**
     * Pairs with the local Wireless Debugging daemon using the 6-digit pairing code,
     * then immediately connects over TLS and starts the UID-2000 Binder bridge.
     */
    suspend fun pairAndConnect(
        pairingCode: String,
        pairingPortOverride: Int? = null,
        connectPortOverride: Int? = null,
        host: String = _discoveredHost.value
    ): Result<String> = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            _isBusy.value = true
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    return@withContext Result.failure(
                        IllegalStateException("Wireless Debugging TLS requires Android 11 (API 30) or higher.")
                    )
                }

                val cleanCode = pairingCode.trim()
                if (cleanCode.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Pairing code cannot be empty."))
                }

                startDiscovery()
                val targetPairPort = pairingPortOverride ?: waitForPort(_pairingPort, 3000L)
                    ?: return@withContext Result.failure(
                        IllegalStateException(
                            "Pairing port not found. Use Notification Pairing so the Wireless Debugging pairing popup stays open while entering the code."
                        )
                    )

                val primaryHost = host.ifBlank { "127.0.0.1" }
                val candidateHosts = listOf(primaryHost, "127.0.0.1").distinct()
                var paired = false
                var lastPairError: Throwable? = null

                for (candidate in candidateHosts) {
                    try {
                        Log.i(TAG, "Pairing with $candidate:$targetPairPort")
                        _lastStatus.value = "Pairing on $candidate:$targetPairPort..."
                        if (manager.pair(candidate, targetPairPort, cleanCode)) {
                            paired = true
                            break
                        }
                    } catch (e: IOException) {
                        lastPairError = e
                        Log.w(TAG, "Pairing attempt on $candidate:$targetPairPort failed: ${e.message}")
                    }
                }

                if (!paired) {
                    val detail = lastPairError?.message?.let { " ($it)" }.orEmpty()
                    return@withContext Result.failure(
                        Exception("Pairing failed on port $targetPairPort$detail. Check the 6-digit code & ensure the pairing popup stayed open.")
                    )
                }

                prefs.edit().putBoolean(KEY_IS_PAIRED, true).apply()
                _isPaired.value = true

                // Allow adbd a brief moment to register the newly paired key before TLS connect
                delay(400)

                val connected = connectInternal(primaryHost, connectPortOverride)
                if (connected) {
                    val msg = "Paired & connected via Wireless ADB (UID 2000)"
                    _lastStatus.value = msg
                    Result.success(msg)
                } else {
                    val msg = "Paired successfully, but TLS connect failed. Ensure Wireless Debugging is enabled."
                    _lastStatus.value = msg
                    Result.failure(Exception(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Wireless ADB pairing error: ${t.message ?: t.javaClass.simpleName}"
                Log.e(TAG, msg, t)
                _lastStatus.value = msg
                Result.failure(Exception(msg, t))
            } finally {
                _isBusy.value = false
            }
        }
    }

    /**
     * Connects to an already-paired Wireless Debugging daemon over TLS 1.3 and
     * bootstraps the UID-2000 Binder bridge.
     */
    suspend fun connect(
        portOverride: Int? = null,
        host: String = _discoveredHost.value
    ): Result<String> = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            _isBusy.value = true
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    return@withContext Result.failure(
                        IllegalStateException("Wireless Debugging TLS requires Android 11 (API 30) or higher.")
                    )
                }
                startDiscovery()
                val ok = connectInternal(host.ifBlank { "127.0.0.1" }, portOverride)
                if (ok) {
                    val bridgeNote = if (AdbBinderBridge.isAlive()) " + Binder Bridge" else ""
                    val msg = "Wireless ADB connected$bridgeNote"
                    _lastStatus.value = msg
                    Result.success(msg)
                } else {
                    val msg = _lastStatus.value ?: "Could not connect to Wireless Debugging. Pair first or verify port."
                    Result.failure(Exception(msg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = when (t) {
                    is AdbPairingRequiredException -> "Device not paired yet. Tap 'Pair Code' and enter the 6-digit Wireless Debugging code."
                    else -> "Wireless ADB connect error: ${t.message ?: t.javaClass.simpleName}"
                }
                Log.w(TAG, msg, t)
                _lastStatus.value = msg
                Result.failure(Exception(msg, t))
            } finally {
                _isBusy.value = false
            }
        }
    }

    /**
     * Quietly attempts auto-connect at startup when the device was previously paired.
     */
    suspend fun tryAutoConnect(): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext false
        if (!prefs.getBoolean(KEY_IS_PAIRED, false)) return@withContext false
        if (isConnectedAndReady() && AdbBinderBridge.isAlive()) return@withContext true

        connectionMutex.withLock {
            runCatching {
                startDiscovery()
                connectInternal(_discoveredHost.value.ifBlank { "127.0.0.1" }, _connectPort.value)
            }.getOrDefault(false)
        }
    }

    private suspend fun connectInternal(host: String, portOverride: Int?): Boolean {
        if (runCatching { manager.isConnected }.getOrDefault(false)) {
            _isConnected.value = true
            if (!AdbBinderBridge.isAlive()) {
                startBinderBridge()
            }
            return true
        }

        val targetPort = portOverride ?: _connectPort.value ?: waitForPort(_connectPort, 3000L)
        var connected = false
        if (targetPort != null && targetPort > 0) {
            val candidateHosts = listOf(host, "127.0.0.1").distinct()
            for (candidate in candidateHosts) {
                try {
                    Log.i(TAG, "Connecting to Wireless ADB at $candidate:$targetPort")
                    if (manager.connect(candidate, targetPort)) {
                        connected = true
                        break
                    }
                } catch (e: IOException) {
                    Log.w(TAG, "Connect attempt on $candidate:$targetPort failed: ${e.message}")
                }
            }
        }
        if (!connected) {
            Log.i(TAG, "Auto-discovering Wireless ADB via libadb mDNS fallback...")
            connected = manager.connectTls(context, 6000L)
        }

        _isConnected.value = connected && manager.isConnected
        if (_isConnected.value) {
            prefs.edit().putBoolean(KEY_IS_PAIRED, true).apply()
            _isPaired.value = true
            startBinderBridge()
        }
        return _isConnected.value
    }

    /**
     * Ensures the UID-2000 [AutoroidShellServer] Binder proxy is running for
     * privileged Instrumentation / ISub / ITelephony calls.
     */
    suspend fun ensureBinderBridge(): Boolean = withContext(Dispatchers.IO) {
        if (AdbBinderBridge.isAlive()) return@withContext true
        if (!isConnectedAndReady()) return@withContext false
        connectionMutex.withLock {
            if (AdbBinderBridge.isAlive()) return@withContext true
            startBinderBridge()
        }
    }

    private suspend fun startBinderBridge(): Boolean {
        if (AdbBinderBridge.isAlive()) return true

        val token = AdbBinderBridge.issueToken()
        val authority = "${context.packageName}.adbbridge"
        val apkPath = context.applicationInfo.sourceDir
        val launchCmd = "CLASSPATH='$apkPath' nohup app_process /system/bin " +
                "com.autoroid.app.core.adb.bridge.AutoroidShellServer '$authority' '$token' " +
                ">/dev/null 2>&1 </dev/null &"

        runCatching {
            executeShellCommand(launchCmd, timeoutMs = 5_000L)
        }.onFailure {
            Log.w(TAG, "Failed to launch AutoroidShellServer: ${it.message}")
            return false
        }

        val deadline = System.currentTimeMillis() + 4_000L
        while (System.currentTimeMillis() < deadline) {
            if (AdbBinderBridge.isAlive()) {
                Log.i(TAG, "AutoroidShellServer Binder bridge is ready")
                return true
            }
            delay(100)
        }
        Log.w(TAG, "Timed out waiting for AutoroidShellServer binder attachment")
        return false
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            runCatching { manager.disconnect() }
            AdbBinderBridge.clear()
            _isConnected.value = false
            _lastStatus.value = "Wireless ADB disconnected"
        }
    }

    /**
     * Executes a shell command over the active Wireless ADB connection and captures
     * stdout + exit code with a timeout guard.
     */
    suspend fun executeShellCommand(command: String, timeoutMs: Long = 30_000L): CommandResult =
        withContext(Dispatchers.IO) {
            if (!isConnectedAndReady()) {
                return@withContext CommandResult(-1, "", "Wireless ADB is not connected")
            }

            try {
                val escaped = command.replace("'", "'\"'\"'")
                val wrapped = "sh -c '$escaped'; printf '\\n${EXIT_MARKER}%d\\n' \$?"

                val result = withTimeoutOrNull(timeoutMs) {
                    val stream = manager.openStream("shell:$wrapped")
                    readStreamToCompletion(stream)
                }

                result ?: CommandResult(-1, "", "Wireless ADB command timed out after ${timeoutMs / 1000}s")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (!runCatching { manager.isConnected }.getOrDefault(false)) {
                    _isConnected.value = false
                }
                CommandResult(-1, "", "Wireless ADB exec error: ${t.message ?: t.javaClass.simpleName}")
            }
        }

    /**
     * Streams an APK directly into `pm install -r -d -S <bytes>` over ADB shell
     * so self-updates work silently without external Shizuku.
     */
    suspend fun installApkStream(apkFile: File): Boolean = withContext(Dispatchers.IO) {
        if (!isConnectedAndReady() || !apkFile.exists()) return@withContext false
        return@withContext try {
            val size = apkFile.length()
            val stream = manager.openStream("shell:pm install -r -d -S $size")
            stream.use { adbStream ->
                adbStream.openOutputStream().use { out ->
                    apkFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                }
                val output = readStreamText(adbStream)
                output.contains("Success", ignoreCase = true)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "installApkStream error: ${t.message}")
            false
        }
    }

    private fun readStreamToCompletion(stream: AdbStream): CommandResult {
        val raw = stream.use { readStreamText(it) }
        val markerIdx = raw.lastIndexOf(EXIT_MARKER)
        return if (markerIdx >= 0) {
            val stdout = raw.substring(0, markerIdx).trimEnd('\r', '\n')
            val codeStr = raw.substring(markerIdx + EXIT_MARKER.length).trim()
            val exitCode = codeStr.toIntOrNull() ?: 0
            CommandResult(exitCode, stdout, "")
        } else {
            CommandResult(0, raw.trimEnd('\r', '\n'), "")
        }
    }

    private fun readStreamText(stream: AdbStream): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        val input = stream.openInputStream()
        while (true) {
            val read = try {
                input.read(buffer)
            } catch (e: IOException) {
                if (stream.isClosed) -1 else throw e
            }
            if (read <= 0) break
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private suspend fun waitForPort(flow: StateFlow<Int?>, timeoutMs: Long): Int? {
        flow.value?.let { return it }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            flow.value?.let { return it }
            delay(150)
        }
        return null
    }

    companion object {
        private const val TAG = "WirelessAdbManager"
        private const val PREFS_NAME = "autoroid_wireless_adb"
        private const val KEY_IS_PAIRED = "is_paired"
        private const val EXIT_MARKER = "__AUTOROID_EXIT__:"
    }
}
