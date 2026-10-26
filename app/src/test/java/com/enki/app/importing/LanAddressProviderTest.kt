package com.enki.app.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

class LanAddressProviderTest {
    @Test fun returnsOnlySortedSiteLocalIpv4Addresses() {
        val addresses = LanAddressProvider.ipv4Addresses()

        assertThat(addresses).isEqualTo(addresses.sorted())
        addresses.forEach { textual ->
            val address = InetAddress.getByName(textual) // numeric literal: no DNS lookup
            assertThat(address).isInstanceOf(Inet4Address::class.java)
            assertThat(address.isSiteLocalAddress).isTrue()
            assertThat(address.isLoopbackAddress).isFalse()
        }
    }
}
