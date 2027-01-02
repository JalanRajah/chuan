package app.chuan

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray

private const val START_PAGE = "start_page_platform"
private const val DOCK_ORDER = "dock_platforms_v1"

internal fun Context.loadAppSettings(): AppSettings {
    val prefs = getSharedPreferences("chuan_appearance", Context.MODE_PRIVATE)
    val startPageId = prefs.all[START_PAGE] as? String
    val dockOrder = (prefs.all[DOCK_ORDER] as? String)?.let { encoded ->
        runCatching {
            val values = JSONArray(encoded)
            List(values.length()) { i -> values.get(i) as String }
        }.getOrNull()
    }
    return AppSettings(
        startPage = Network.entries.firstOrNull { it.id == startPageId },
        dockOrder = dockOrder,
        persistDockOrder = { ids -> prefs.edit { putString(DOCK_ORDER, JSONArray(ids).toString()) } },
        persistStartPage = { site -> prefs.edit { putString(START_PAGE, site.id) } }
    )
}
