package tgx.webproxy

import android.net.NetworkCapabilities.TRANSPORT_CELLULAR
import android.net.NetworkCapabilities.TRANSPORT_ETHERNET
import android.net.NetworkCapabilities.TRANSPORT_VPN
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import org.junit.Assert.assertEquals
import org.junit.Test

@me.vkryl.annotation.MadeByLLM("gpt-5", id = "webproxy-legacy-compat")
class WebProxyTransportTest {
  @Test
  fun missingCapabilitiesUseOther() {
    val capabilities: Set<Int>? = null
    assertEquals("other", webProxyTransport { capabilities?.contains(it) == true })
  }

  @Test
  fun preserveTransportPriorityForEveryCombination() {
    val transports = intArrayOf(TRANSPORT_CELLULAR, TRANSPORT_WIFI, TRANSPORT_ETHERNET, TRANSPORT_VPN)
    for (mask in 0 until 16) {
      val active = transports.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
      // The old operator-only key was selected for cellular without a VPN.
      val expected = when {
        TRANSPORT_CELLULAR in active && TRANSPORT_VPN !in active -> "cellular"
        TRANSPORT_VPN in active -> "vpn"
        TRANSPORT_WIFI in active -> "wifi"
        TRANSPORT_ETHERNET in active -> "ethernet"
        else -> "other"
      }
      assertEquals("transports=$active", expected, webProxyTransport { it in active })
    }
  }
}
