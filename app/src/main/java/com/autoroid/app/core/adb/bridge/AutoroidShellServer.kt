package com.autoroid.app.core.adb.bridge

import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.ServiceManager
import android.system.Os
import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.system.exitProcess

/**
 * Lightweight UID-2000 Binder proxy daemon launched via `app_process` over
 * Autoroid's built-in Wireless ADB connection. Allows Autoroid to invoke
 * shell-privileged system Binder APIs (e.g. startInstrumentation,
 * startDelegateShellPermissionIdentity, ISub, ITelephony) without Shizuku.
 */
class AutoroidShellServer : Binder() {

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        return when (code) {
            AdbBinderBridge.TRANSACTION_PING -> {
                data.enforceInterface(AdbBinderBridge.DESCRIPTOR)
                reply?.writeNoException()
                true
            }

            AdbBinderBridge.TRANSACTION_TRANSACT -> {
                data.enforceInterface(AdbBinderBridge.DESCRIPTOR)
                val target = data.readStrongBinder()
                val targetCode = data.readInt()
                val targetFlags = data.readInt()
                val forwardData = Parcel.obtain()
                try {
                    val headerEnd = data.dataPosition()
                    val remaining = data.dataSize() - headerEnd
                    if (remaining > 0) {
                        forwardData.appendFrom(data, headerEnd, remaining)
                    }
                    forwardData.setDataPosition(0)
                    target.transact(targetCode, forwardData, reply, targetFlags)
                } finally {
                    forwardData.recycle()
                }
            }

            else -> super.onTransact(code, data, reply, flags)
        }
    }

    companion object {
        private const val TAG = "AutoroidShellServer"

        @JvmStatic
        fun main(args: Array<String>) {
            if (args.size < 2) {
                Log.e(TAG, "Usage: AutoroidShellServer <authority> <token>")
                exitProcess(1)
            }
            val authority = args[0]
            val token = args[1]

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { HiddenApiBypass.addHiddenApiExemptions("") }
            }

            @Suppress("DEPRECATION")
            Looper.prepareMainLooper()

            val server = AutoroidShellServer()
            val attached = deliverBinderToApp(authority, token, server)
            if (!attached) {
                Log.e(TAG, "Failed to attach shell binder to $authority")
                exitProcess(2)
            }

            Log.i(TAG, "UID ${Os.getuid()} shell binder server active")
            Looper.loop()
        }

        private fun deliverBinderToApp(authority: String, token: String, server: IBinder): Boolean {
            return try {
                val amBinder = ServiceManager.getService("activity") ?: return false
                val amStub = Class.forName("android.app.IActivityManager\$Stub")
                val am = amStub.getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)
                    ?: return false

                val providerToken = Binder()
                val getProvider = am.javaClass.getMethod(
                    "getContentProviderExternal",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    IBinder::class.java,
                    String::class.java
                )
                val holder = getProvider.invoke(am, authority, 0, providerToken, "*autoroid*")
                    ?: return false
                val provider = holder.javaClass.getField("provider").get(holder) ?: return false

                val extras = Bundle().apply {
                    putBinder(AdbBinderBridge.EXTRA_SERVER_BINDER, server)
                }

                val replyBundle = invokeProviderCall(provider, authority, token, extras)

                runCatching {
                    am.javaClass.getMethod(
                        "removeContentProviderExternal",
                        String::class.java,
                        IBinder::class.java
                    ).invoke(am, authority, providerToken)
                }

                val accepted = replyBundle?.getBoolean("accepted", false) == true
                if (!accepted) return false

                val clientKeepAlive = replyBundle?.getBinder(AdbBinderBridge.EXTRA_CLIENT_BINDER)
                clientKeepAlive?.linkToDeath(
                    {
                        Log.i(TAG, "Client process died, shutting down shell server")
                        exitProcess(0)
                    },
                    0
                )
                true
            } catch (t: Throwable) {
                Log.e(TAG, "deliverBinderToApp failed", t)
                false
            }
        }

        private fun invokeProviderCall(
            provider: Any,
            authority: String,
            token: String,
            extras: Bundle
        ): Bundle? {
            val callMethods = provider.javaClass.methods.filter { it.name == "call" }

            // Android 12+ (API 31+): call(AttributionSource, String authority, String method, String arg, Bundle extras)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val attrMethod = callMethods.firstOrNull { method ->
                    val params = method.parameterTypes
                    params.size == 5 && params[0].name == "android.content.AttributionSource"
                }
                if (attrMethod != null) {
                    val attrSource = buildShellAttributionSource()
                    if (attrSource != null) {
                        return attrMethod.invoke(
                            provider,
                            attrSource,
                            authority,
                            AdbBinderBridge.METHOD_ATTACH_BINDER,
                            token,
                            extras
                        ) as? Bundle
                    }
                }
            }

            // Android 11 (API 30): call(String callingPkg, String featureId, String authority, String method, String arg, Bundle extras)
            val api30Method = callMethods.firstOrNull { method ->
                val params = method.parameterTypes
                params.size == 6 && params[0] == String::class.java && params[4] == String::class.java
            }
            if (api30Method != null) {
                return api30Method.invoke(
                    provider,
                    "com.android.shell",
                    null,
                    authority,
                    AdbBinderBridge.METHOD_ATTACH_BINDER,
                    token,
                    extras
                ) as? Bundle
            }

            // Android 10 (API 29): call(String callingPkg, String authority, String method, String arg, Bundle extras)
            val api29Method = callMethods.firstOrNull { method ->
                val params = method.parameterTypes
                params.size == 5 && params[0] == String::class.java
            }
            if (api29Method != null) {
                return api29Method.invoke(
                    provider,
                    "com.android.shell",
                    authority,
                    AdbBinderBridge.METHOD_ATTACH_BINDER,
                    token,
                    extras
                ) as? Bundle
            }

            return null
        }

        private fun buildShellAttributionSource(): Any? {
            return runCatching {
                val builderCls = Class.forName("android.content.AttributionSource\$Builder")
                val builder = builderCls.getConstructor(Int::class.javaPrimitiveType)
                    .newInstance(Os.getuid())
                builderCls.getMethod("setPackageName", String::class.java)
                    .invoke(builder, "com.android.shell")
                builderCls.getMethod("build").invoke(builder)
            }.getOrNull()
        }
    }
}
