package com.umairdevus.pakgrab.queue

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnDetectorTest {

    @Test
    fun recognisesCommonVpnAdapterNames() {
        assertTrue(VpnInterfaces.isVpnInterfaceName("tun0"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("utun3"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("wg0"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("tailscale0"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("Tailscale"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("NordLynx"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("WireGuard"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("OpenVPN Data Channel Offload"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("TAP-Windows Adapter V9"))
        assertTrue(VpnInterfaces.isVpnInterfaceName("CloudflareWARP"))
    }

    @Test
    fun ignoresOrdinaryNetworkAdapters() {
        assertFalse(VpnInterfaces.isVpnInterfaceName(""))
        assertFalse(VpnInterfaces.isVpnInterfaceName("Ethernet"))
        assertFalse(VpnInterfaces.isVpnInterfaceName("Wi-Fi"))
        assertFalse(VpnInterfaces.isVpnInterfaceName("en0"))
        assertFalse(VpnInterfaces.isVpnInterfaceName("eth0"))
        assertFalse(VpnInterfaces.isVpnInterfaceName("docker0"))
        assertFalse(VpnInterfaces.isVpnInterfaceName("vEthernet (WSL)"))
        assertFalse(VpnInterfaces.isVpnInterfaceName("br-123456"))
    }
}
