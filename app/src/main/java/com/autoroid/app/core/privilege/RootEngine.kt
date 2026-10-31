package com.autoroid.app.core.privilege

import com.autoroid.app.core.native.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class RootEngine : PrivilegeEngine {

    override val level: PrivilegeLevel = PrivilegeLevel.ROOT

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            if (!NativeEngine.isDirectRootAvailable()) {
                return@withContext false
            }
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            exitCode == 0 && output.contains("uid=0")
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun execute(command: String): CommandResult = withContext(Dispatchers.IO) {
        try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))

            // Read stdout and stderr concurrently to prevent pipe buffer deadlocks
            val stdoutDeferred = async(Dispatchers.IO) {
                try {
                    process.inputStream.bufferedReader().use { it.readText() }.trim()
                } catch (e: Exception) { "" }
            }
            val stderrDeferred = async(Dispatchers.IO) {
                try {
                    process.errorStream.bufferedReader().use { it.readText() }.trim()
                } catch (e: Exception) { "" }
            }

            val exitCode = withTimeoutOrNull(30_000L) {
                process.waitFor()
            } ?: run {
                process.destroy()
                return@withContext CommandResult(-1, "", "Command timed out after 30 seconds: $command")
            }

            val stdout = stdoutDeferred.await()
            val stderr = stderrDeferred.await()

            CommandResult(exitCode, stdout, stderr)
        } catch (e: Exception) {
            CommandResult(-1, "", e.localizedMessage ?: "Unknown Root execution failure")
        }
    }
}
