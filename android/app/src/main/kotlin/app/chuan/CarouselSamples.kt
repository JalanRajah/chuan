package app.chuan

import android.content.res.AssetManager
import androidx.compose.ui.graphics.Color
import org.json.JSONArray

/** Read only on opening Platform Management in a debug build. The browser never sees sample sites. */
internal fun AssetManager.carouselSamples() = lazy {
    if (BuildConfig.BUILD_TYPE != "debug") return@lazy emptyList<CarouselSample>()
    val icons = JSONArray(open("examples.json").bufferedReader().use { it.readText() })
    List(icons.length()) { i ->
        val icon = icons.getJSONObject(i)
        CarouselSample(
            icon.getString("label"), Color(android.graphics.Color.parseColor(icon.getString("tile"))),
            icon.getString("path"), icon.getDouble("scale").toFloat()
        )
    }
}
