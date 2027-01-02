package app.chuan

import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.ViewTreeObserver
import android.view.Window
import androidx.core.graphics.Insets
import androidx.core.graphics.createBitmap
import androidx.core.view.WindowCompat

// Only sample the background behind the system icons. Neither pixels nor colors leave the window.
// A photo can scroll under the clock without the active platform changing.
internal class PreviewStatusBar(private val window: Window) : ViewTreeObserver.OnDrawListener, Runnable {
    var insets: Insets = Insets.NONE
    private val view = window.decorView
    private val icons = WindowCompat.getInsetsController(window, view)
    private val handler = Handler(Looper.getMainLooper())
    private val sample = createBitmap(32, 3)
    private val pixels = IntArray(sample.width * sample.height)
    private var active = false
    private var scheduled = false
    private var copying = false
    private var nextSample = 0L

    fun start() {
        active = true
        view.viewTreeObserver.addOnDrawListener(this)
        onDraw()
    }

    fun stop() {
        active = false
        view.viewTreeObserver.removeOnDrawListener(this)
        view.removeCallbacks(this)
        scheduled = false
    }

    override fun onDraw() {
        // Coalesce redraws during scrolling/video. A still page schedules no further work.
        if (!active || scheduled || insets.top == 0) return
        scheduled = true
        view.postOnAnimationDelayed(this, (nextSample - SystemClock.uptimeMillis()).coerceAtLeast(0))
    }

    override fun run() {
        scheduled = false
        if (!active || !view.isAttachedToWindow || !view.isShown) return
        if (copying) return onDraw()
        val bounds = Rect(insets.left, insets.top / 4, view.width - insets.right, insets.top * 3 / 4)
        if (bounds.isEmpty) return
        nextSample = SystemClock.uptimeMillis() + 200
        copying = true
        try {
            PixelCopy.request(window, bounds, sample, { result ->
                copying = false
                if (active && result == PixelCopy.SUCCESS) {
                    sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
                    val previous = icons.isAppearanceLightStatusBars
                    val dark = darkStatusIcons(pixels, sample.width, previous)
                    if (previous != dark) icons.isAppearanceLightStatusBars = dark
                }
            }, handler)
        } catch (_: IllegalArgumentException) {
            // The window can lose its surface during rotation. Try again on its next draw.
            copying = false
        }
    }
}

internal fun darkStatusIcons(pixels: IntArray, width: Int, previous: Boolean): Boolean {
    var total = 0.0
    var count = 0
    for (i in pixels.indices) {
        // Only the outer quarters sit behind the clock and indicators. Ignore the cutout.
        val x = i % width
        if (x in width / 4 until width * 3 / 4) continue
        total += Color.luminance(pixels[i])
        count++
    }
    // Black and white have equal contrast at ~0.18 relative luminance.
    // Keep the previous color near that boundary to avoid flicker in motion.
    val brightness = total / count
    return if (previous) brightness >= 0.14 else brightness > 0.22
}
