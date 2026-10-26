package com.enki.app.importing

import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/**
 * Site-local IPv4 addresses (10/8, 172.16/12, 192.168/16) of active, non-loopback
 * interfaces, sorted lexicographically. Empty when the device has no LAN address —
 * the UI refuses to start the upload server in that case.
 */
object LanAddressProvider {
    fun ipv4Addresses(): List<String> =
        (NetworkInterface.getNetworkInterfaces()?.let { Collections.list(it) } ?: emptyList())
            .asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { nic -> Collections.list(nic.inetAddresses).asSequence() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .map { it.hostAddress!! }
            .sorted()
            .toList()
}
