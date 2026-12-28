package com.umairdevus.pakgrab.queue

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.NetworkInterface

fun interface NetworkStateProvider {
    fun isOnline(): Boolean
}

/** Checks for an up, non-loopback network interface. */
class InterfaceNetworkStateProvider : NetworkStateProvider {
    override fun isOnline(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().any { iface ->
            iface.isUp && !iface.isLoopback &&
                iface.inetAddresses.toList().any { address ->
                    !address.isLoopbackAddress && !address.isLinkLocalAddress
                }
        }
    }.getOrDefault(false)
}

/**
 * Polls network state and calls [onOnline] once when connectivity returns
 * after being offline. Polling avoids platform-specific native callbacks.
 */
class NetworkWatcher(
    private val scope: CoroutineScope,
    private val intervalMs: Long = 3_000L,
    private val provider: NetworkStateProvider = InterfaceNetworkStateProvider(),
    private val onOnline: () -> Unit,
) {
    private var job: Job? = null
    private var wasOnline: Boolean = provider.isOnline()

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                val online = provider.isOnline()
                if (!wasOnline && online) {
                    onOnline()
                }
                wasOnline = online
                delay(intervalMs.coerceAtLeast(1L))
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
