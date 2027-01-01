package org.rafee_m.dnshub.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
