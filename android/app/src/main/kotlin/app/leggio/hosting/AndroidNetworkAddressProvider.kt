package app.leggio.hosting

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.ContextCompat
import app.leggio.core.model.NetworkAddress
import app.leggio.core.model.NetworkKind
import app.leggio.core.port.NetworkAddressProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

/** Wi-Fi vs hotspot by interface name, see the design notes ("Verify first 2"). */
internal fun classifyInterface(
    name: String,
    wifiClientInterface: String?,
): NetworkKind? =
    when {
        name == wifiClientInterface -> NetworkKind.WIFI
        HOTSPOT_NAMES.matches(name) -> NetworkKind.HOTSPOT
        name == "wlan0" && wifiClientInterface == null -> NetworkKind.HOTSPOT
        else -> null
    }

private val HOTSPOT_NAMES = Regex("ap\\d+|swlan\\d+|softap\\d*|wlan[1-9]\\d*")

internal fun isPrivateIpv4(address: Inet4Address): Boolean {
    val b = address.address.map { it.toInt() and 0xff }
    return b[0] == 10 || (b[0] == 172 && b[1] in 16..31) || (b[0] == 192 && b[1] == 168)
}

class AndroidNetworkAddressProvider(
    context: Context,
) : NetworkAddressProvider {
    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)

    override fun current(): List<NetworkAddress> {
        val wifi = wifiInterfaceName()
        val found = mutableListOf<NetworkAddress>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull().orEmpty()
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
            val ip =
                nif.inetAddresses
                    .toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { isPrivateIpv4(it) } ?: continue
            val kind = classifyInterface(nif.name, wifi) ?: continue
            found += NetworkAddress(ip.hostAddress.orEmpty(), kind, nif.name)
        }
        return found.sortedBy { it.kind }
    }

    @Suppress("DEPRECATION")
    private fun wifiInterfaceName(): String? =
        connectivity.allNetworks
            .firstOrNull { connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            ?.let { connectivity.getLinkProperties(it)?.interfaceName }

    /** Re-reads on every network callback and hotspot broadcast; a slow poll catches interfaces that come up late. */
    override fun changes(): Flow<List<NetworkAddress>> =
        callbackFlow {
            val refresh = { trySend(current()) }
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        refresh()
                    }

                    override fun onLost(network: Network) {
                        refresh()
                    }

                    override fun onLinkPropertiesChanged(
                        network: Network,
                        linkProperties: android.net.LinkProperties,
                    ) {
                        refresh()
                    }
                }
            connectivity.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context?,
                        intent: Intent?,
                    ) {
                        refresh()
                    }
                }
            val filter =
                IntentFilter().apply {
                    addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
                    addAction("android.net.conn.TETHER_STATE_CHANGED")
                }
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            refresh()
            launch {
                while (isActive) {
                    delay(POLL_MS)
                    refresh()
                }
            }
            awaitClose {
                connectivity.unregisterNetworkCallback(callback)
                appContext.unregisterReceiver(receiver)
            }
        }.distinctUntilChanged()

    private companion object {
        const val POLL_MS = 5_000L
    }
}
