package com.autoroid.app.core.privilege

import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

class ShizukuEngine : PrivilegeEngine {

    override val level: PrivilegeLevel = PrivilegeLevel.SHIZUKU

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            if (!Shizuku.pingBinder()) {
                return@withContext false
            }
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) {
            false
        }
    }

    override suspend fun execute(command: String): CommandResult = withContext(Dispatchers.IO) {
        try {
            if (!Shizuku.pingBinder()) {
                return@withContext CommandResult(-1, "", "Shizuku service is not running or binder dead")
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                return@withContext CommandResult(-2, "", "Shizuku permission not granted")
            }

            val binder = Shizuku.getBinder()
                ?: return@withContext CommandResult(-1, "", "Shizuku binder is null")
            val service = IShizukuService.Stub.asInterface(binder)
                ?: return@withContext CommandResult(-1, "", "Unable to obtain IShizukuService interface")

            val remoteProcess = service.newProcess(
                arrayOf("sh", "-c", command),
                null,
                null
            )

            // Read stdout and stderr concurrently to prevent pipe buffer deadlocks
            val stdoutDeferred = async(Dispatchers.IO) {
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(remoteProcess.inputStream).bufferedReader().use { it.readText() }.trim()
                } catch (e: Exception) { "" }
            }
            val stderrDeferred = async(Dispatchers.IO) {
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(remoteProcess.errorStream).bufferedReader().use { it.readText() }.trim()
                } catch (e: Exception) { "" }
            }

            // Cap execution wait at 30 seconds to prevent indefinite UI hangs
            val exitCode = withTimeoutOrNull(30_000L) {
                remoteProcess.waitFor()
            } ?: run {
                remoteProcess.destroy()
                return@withContext CommandResult(-1, "", "Command timed out after 30 seconds: $command")
            }

            val stdout = stdoutDeferred.await()
            val stderr = stderrDeferred.await()

            CommandResult(exitCode, stdout, stderr)
        } catch (e: Throwable) {
            CommandResult(-1, "", e.localizedMessage ?: "Unknown Shizuku execution failure")
        }
    }
}

