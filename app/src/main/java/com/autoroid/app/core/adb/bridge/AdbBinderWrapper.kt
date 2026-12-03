package com.autoroid.app.core.adb.bridge

import android.os.IBinder
import android.os.IInterface
import android.os.Parcel
import java.io.FileDescriptor

/**
 * Proxies Binder transactions on [original] through the UID-2000 [bridgeServer]
 * using [Parcel.appendFrom] so embedded Binders and FileDescriptors survive intact.
 */
class AdbBinderWrapper(
    private val original: IBinder,
    private val bridgeServer: IBinder
) : IBinder {

    override fun getInterfaceDescriptor(): String? = original.interfaceDescriptor

    override fun pingBinder(): Boolean = original.pingBinder() && bridgeServer.pingBinder()

    override fun isBinderAlive(): Boolean = original.isBinderAlive && bridgeServer.isBinderAlive

    override fun queryLocalInterface(descriptor: String): IInterface? = null

    override fun dump(fd: FileDescriptor, args: Array<out String>?) {
        original.dump(fd, args)
    }

    override fun dumpAsync(fd: FileDescriptor, args: Array<out String>?) {
        original.dumpAsync(fd, args)
    }

    override fun transact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        val wrapped = Parcel.obtain()
        return try {
            wrapped.writeInterfaceToken(AdbBinderBridge.DESCRIPTOR)
            wrapped.writeStrongBinder(original)
            wrapped.writeInt(code)
            wrapped.writeInt(flags)
            wrapped.appendFrom(data, 0, data.dataSize())
            bridgeServer.transact(AdbBinderBridge.TRANSACTION_TRANSACT, wrapped, reply, 0)
        } finally {
            wrapped.recycle()
        }
    }

    override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) {
        original.linkToDeath(recipient, flags)
    }

    override fun unlinkToDeath(recipient: IBinder.DeathRecipient, flags: Int): Boolean {
        return original.unlinkToDeath(recipient, flags)
    }
}
