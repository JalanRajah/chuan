package app.chuan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network as AndroidNetwork
import android.os.Handler
import android.os.Looper

/** Default route only. A connected Wi-Fi interface can be secondary to mobile data. */
internal interface PreloadNetwork {
    fun watch(changed: (Boolean) -> Unit)
    fun allowed(): Boolean
    fun close()
}

internal fun NetworkCapabilities.allowsVideoPreload(): Boolean =
    hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
        !hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)

internal class WifiPreloadNetwork(context: Context) : PreloadNetwork {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    override fun watch(changed: (Boolean) -> Unit) {
        val service = manager ?: return
        if (callback != null) return
        val listener = object : ConnectivityManager.NetworkCallback() {
            private var route: AndroidNetwork? = null
            override fun onAvailable(network: AndroidNetwork) {
                if (this !== callback) return
                route = network
                changed(false) // Wait for the capabilities of the new route.
            }
            override fun onCapabilitiesChanged(network: AndroidNetwork, caps: NetworkCapabilities) {
                if (this === callback && network == route) changed(caps.allowsVideoPreload())
            }
            override fun onLost(network: AndroidNetwork) {
                if (this !== callback || network != route) return
                route = null
                changed(false)
            }
        }
        callback = listener
        try {
            service.registerDefaultNetworkCallback(listener, Handler(Looper.getMainLooper()))
        } catch (_: RuntimeException) {
            callback = null // Network status unavailable. Ordinary tab navigation still works.
        }
    }

    // Recheck synchronously at the deferred load, never inside the network callback.
    override fun allowed(): Boolean = try {
        manager?.getNetworkCapabilities(manager.activeNetwork)?.allowsVideoPreload() == true
    } catch (_: RuntimeException) {
        false
    }

    override fun close() {
        val old = callback ?: return
        callback = null
        runCatching { manager?.unregisterNetworkCallback(old) }
    }
}
