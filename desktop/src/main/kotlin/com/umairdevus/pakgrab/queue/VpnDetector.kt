package com.umairdevus.pakgrab.queue

import java.net.NetworkInterface

fun interface VpnStateProvider {
    fun isVpnActive(): Boolean
}

/** Recognises common VPN virtual-adapter names on Windows, macOS and Linux. */
object VpnInterfaces {
    private val prefixes = listOf(
        "tun", "tap", "wg", "utun", "ppp", "ipsec", "zt",
        "tailscale", "nordlynx", "proton", "warp", "cloudflarewarp",
        "mullvad", "openvpn", "ovpn", "wireguard", "zerotier",
    )

    fun isVpnInterfaceName(name: String): Boolean {
        val lower = name.trim().lowercase()
        if (lower.isEmpty()) return false
        return prefixes.any { prefix ->
            lower.startsWith(prefix) || (prefix.length >= 4 && lower.contains(prefix))
        }
    }
}

/** Checks for an up, non-loopback interface that looks like a VPN adapter. */
class InterfaceVpnStateProvider : VpnStateProvider {
    override fun isVpnActive(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().any { iface ->
            iface.isUp && !iface.isLoopback && VpnInterfaces.isVpnInterfaceName(iface.name)
        }
    }.getOrDefault(false)
}
