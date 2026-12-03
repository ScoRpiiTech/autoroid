package com.autoroid.app.core.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.Executors

/**
 * Reliable mDNS discovery for local Android Wireless Debugging services
 * (`_adb-tls-pairing._tcp` and `_adb-tls-connect._tcp`) supporting both
 * Android 14+ [NsdManager.ServiceInfoCallback] and legacy serialized resolve.
 */
class LocalAdbMdns(
    context: Context,
    serviceType: String,
    private val onEndpointChanged: (host: String?, port: Int?) -> Unit
) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val fullType = "_${serviceType}._tcp"
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var running = false
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val registeredCallbacks = mutableMapOf<String, Any>()
    private var activeServiceName: String? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var isResolving = false

    fun start() {
        if (running) return
        running = true

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "Discovery started for $regType")
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Start discovery failed for $serviceType: $errorCode")
                running = false
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.d(TAG, "Discovery stopped for $serviceType")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Stop discovery failed for $serviceType: $errorCode")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!running) return
                resolveService(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                if (activeServiceName == serviceInfo.serviceName) {
                    activeServiceName = null
                    onEndpointChanged(null, null)
                }
            }
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(fullType, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "discoverServices failed: ${it.message}")
            running = false
        }
    }

    fun stop() {
        if (!running) return
        running = false
        discoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            synchronized(registeredCallbacks) {
                registeredCallbacks.values.forEach { cb ->
                    runCatching {
                        nsdManager.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback)
                    }
                }
                registeredCallbacks.clear()
            }
        }
        synchronized(resolveQueue) {
            resolveQueue.clear()
            isResolving = false
        }
        activeServiceName = null
    }

    private fun resolveService(serviceInfo: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    Log.w(TAG, "ServiceInfoCallback registration failed: $errorCode")
                }

                override fun onServiceInfoCallbackUnregistered() {}

                override fun onServiceLost() {
                    if (activeServiceName == serviceInfo.serviceName) {
                        activeServiceName = null
                        onEndpointChanged(null, null)
                    }
                }

                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    if (!running) return
                    handleResolvedInfo(updated)
                }
            }
            synchronized(registeredCallbacks) {
                if (registeredCallbacks.containsKey(serviceInfo.serviceName)) return
                registeredCallbacks[serviceInfo.serviceName] = callback
            }
            runCatching {
                nsdManager.registerServiceInfoCallback(serviceInfo, executor, callback)
            }
        } else {
            synchronized(resolveQueue) {
                resolveQueue.addLast(serviceInfo)
                if (!isResolving) {
                    drainResolveQueue()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun drainResolveQueue() {
        val next = synchronized(resolveQueue) {
            if (!running || resolveQueue.isEmpty()) {
                isResolving = false
                return
            }
            isResolving = true
            resolveQueue.removeFirst()
        }

        nsdManager.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                drainResolveQueue()
            }

            override fun onServiceResolved(resolved: NsdServiceInfo) {
                if (running) {
                    handleResolvedInfo(resolved)
                }
                drainResolveQueue()
            }
        })
    }

    private fun handleResolvedInfo(info: NsdServiceInfo) {
        val port = info.port
        if (port <= 0) return

        val addresses: List<InetAddress> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }

        val localAddrs = localInterfaceAddresses()
        val matched = addresses.firstOrNull { addr ->
            addr is Inet4Address && localAddrs.contains(addr.hostAddress)
        } ?: addresses.firstOrNull { addr ->
            localAddrs.contains(addr.hostAddress)
        }

        if (matched != null) {
            activeServiceName = info.serviceName
            val host = if (matched is Inet4Address) matched.hostAddress else "127.0.0.1"
            Log.i(TAG, "Resolved $fullType -> $host:$port (${info.serviceName})")
            onEndpointChanged(host, port)
        }
    }

    private fun localInterfaceAddresses(): Set<String> {
        val result = mutableSetOf("127.0.0.1")
        runCatching {
            for (iface in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (addr in Collections.list(iface.inetAddresses)) {
                    addr.hostAddress?.let { raw ->
                        result.add(raw.substringBefore('%'))
                    }
                }
            }
        }
        return result
    }

    companion object {
        private const val TAG = "LocalAdbMdns"
        const val TYPE_PAIRING = "adb-tls-pairing"
        const val TYPE_CONNECT = "adb-tls-connect"
    }
}
