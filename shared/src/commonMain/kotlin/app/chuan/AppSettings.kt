package app.chuan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Reader preferences belong to the app, independent of the selected site and WebView profile. */
class AppSettings(
    startPage: Network? = null,
    private val persistStartPage: (Network) -> Unit = {},
    dockOrder: List<String>? = null,
    private val persistDockOrder: (List<String>) -> Unit = {}
) {
    // No explicit preference means follow the first enabled platform.
    var startPage by mutableStateOf(startPage)
        private set

    fun chooseStartPage(network: Network) {
        if (startPage == network) return
        persistStartPage(network)
        startPage = network
    }

    // Null follows the defaults. An empty list means the user removed every shortcut.
    var dockOrder by mutableStateOf(dockOrder?.distinct())
        private set

    fun updateDockOrder(ids: List<String>) {
        val next = ids.distinct()
        if (next == dockOrder) return
        persistDockOrder(next)
        dockOrder = next
    }
}
