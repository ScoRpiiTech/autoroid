package com.autoroid.app.core.adb.bridge

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

/**
 * Receives the UID-2000 [AutoroidShellServer] binder via ContentProvider.call()
 * and validates both caller UID (shell/root) and the per-launch secret token.
 */
class AutoroidAdbBridgeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != AdbBinderBridge.METHOD_ATTACH_BINDER) {
            return null
        }

        val callingUid = Binder.getCallingUid()
        if (callingUid != Process.SHELL_UID && callingUid != Process.ROOT_UID) {
            throw SecurityException("Unauthorized bridge caller UID: $callingUid")
        }

        val token = arg ?: return null
        val serverBinder = extras?.getBinder(AdbBinderBridge.EXTRA_SERVER_BINDER) ?: return null
        val accepted = AdbBinderBridge.attach(token, serverBinder)

        return Bundle().apply {
            putBoolean("accepted", accepted)
            if (accepted) {
                putBinder(AdbBinderBridge.EXTRA_CLIENT_BINDER, AdbBinderBridge.clientKeepAliveBinder)
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
