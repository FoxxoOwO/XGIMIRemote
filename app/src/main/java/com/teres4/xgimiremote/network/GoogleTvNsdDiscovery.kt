package com.teres4.xgimiremote.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import com.teres4.xgimiremote.model.DiscoveredDevice
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Finds projectors that expose the Android TV Remote service, the same way the Google TV app
 * does: mDNS browse of `_androidtvremote2._tcp` plus a resolve to get the IPv4 address.
 */
class GoogleTvNsdDiscovery(context: Context) {

    private val nsdManager =
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    suspend fun discover(timeoutMs: Long = DISCOVERY_TIMEOUT_MS): List<DiscoveredDevice> {
        val found = ConcurrentHashMap<String, NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "mDNS start failed ($errorCode)")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                found[info.serviceName] = info
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                found.remove(info.serviceName)
            }
        }

        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "mDNS browse failed", e)
            return emptyList()
        }
        delay(timeoutMs)
        runCatching { nsdManager.stopServiceDiscovery(listener) }

        // Resolve in parallel: one stuck service must not hide the others.
        val resolved = coroutineScope {
            found.values
                .map { info -> async { withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolve(info) } } }
                .awaitAll()
                .filterNotNull()
        }

        return resolved
            .mapNotNull { info ->
                val ip = ipv4Of(info) ?: return@mapNotNull null
                DiscoveredDevice(
                    ip = ip,
                    openPorts = listOf(PAIRING_PORT, REMOTE_PORT),
                    isLikelyXgimi = true,
                    deviceName = info.serviceName.ifBlank { "Android TV ($ip)" },
                )
            }
            .distinctBy { it.ip }
    }

    /** The projector is reachable over IPv4; an IPv6 link-local answer is useless for TCP. */
    private fun ipv4Of(info: NsdServiceInfo): String? {
        val hosts = buildList {
            @Suppress("DEPRECATION")
            info.host?.let { add(it) }
            if (android.os.Build.VERSION.SDK_INT >= 34) addAll(info.hostAddresses)
        }
        return hosts.firstOrNull { it is Inet4Address }?.hostAddress
            ?: hosts.firstOrNull { !it.isLinkLocalAddress }?.hostAddress
    }

    private suspend fun resolve(info: NsdServiceInfo): NsdServiceInfo? =
        suspendCancellableCoroutine { cont ->
            try {
                nsdManager.resolveService(
                    info,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(info: NsdServiceInfo) {
                            if (cont.isActive) cont.resume(info)
                        }
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "Resolve failed for ${info.serviceName}", e)
                if (cont.isActive) cont.resume(null)
            }
        }

    companion object {
        const val TAG = "GoogleTvNsdDiscovery"
        const val SERVICE_TYPE = "_androidtvremote2._tcp."
        const val DISCOVERY_TIMEOUT_MS = 5_000L
        const val RESOLVE_TIMEOUT_MS = 3_000L
        const val PAIRING_PORT = 6467
        const val REMOTE_PORT = 6466
    }
}
