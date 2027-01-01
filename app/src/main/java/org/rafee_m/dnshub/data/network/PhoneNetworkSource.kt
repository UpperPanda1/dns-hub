package org.rafee_m.dnshub.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import org.rafee_m.dnshub.domain.adguard.PhoneNetwork
import org.rafee_m.dnshub.domain.adguard.phoneNetwork

/** How the phone is connected right now. An interface, so that what depends on it can be tested without Android. */
fun interface PhoneNetworkSource {
    fun current(): PhoneNetwork
}

/**
 * Asks Android for the network the app's requests go through. Needs `ACCESS_NETWORK_STATE` only; the Wi-Fi's **name** would need the location
 * permission, and isn't asked for.
 *
 * A VPN is a network of its own that also names what carries it (Wi-Fi), so both are looked at.
 * https://developer.android.com/reference/android/net/NetworkCapabilities#NET_CAPABILITY_NOT_VPN
 */
class AndroidPhoneNetworkSource(context: Context) : PhoneNetworkSource {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override fun current(): PhoneNetwork {
        val network = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return PhoneNetwork.Other
        return phoneNetwork(
            wifiOrCable = network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            vpn = !network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
        )
    }
}

/**
 * Whether the phone's traffic goes through a VPN, told by Android when it changes: nothing is polled and no request is sent. Android calls back only as
 * long as somebody collects this, so collect it while the page is on screen.
 *
 * The **default** network is the one apps use when they don't choose: with a VPN that is the VPN. One that leaves this app out isn't seen here.
 * https://developer.android.com/reference/android/net/ConnectivityManager#registerDefaultNetworkCallback(android.net.ConnectivityManager.NetworkCallback)
 */
fun phoneUsesVpn(context: Context): Flow<Boolean> = callbackFlow {
    val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        // Also called when only the signal changes; `distinctUntilChanged` keeps that to itself.
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
        }

        override fun onLost(network: Network) {
            trySend(false)
        }
    }
    // Without any network Android calls nothing back, and a VPN seen before would stay on the page.
    if (connectivity.activeNetwork == null) trySend(false)
    val registered = try {
        connectivity.registerDefaultNetworkCallback(callback)
        true
    } catch (_: RuntimeException) {
        // Android allows an app 100 of these and throws above that. Then the page says nothing about a VPN, rather than the app ending.
        false
    }
    awaitClose { if (registered) connectivity.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()
