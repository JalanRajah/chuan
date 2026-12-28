package app.chuan

import android.os.Handler
import android.os.SystemClock
import android.view.View
import android.webkit.WebView
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import androidx.tracing.Trace

/**
 * One foreground clock per navigation attempt. A visual callback only means the DOM can
 * be drawn. It never holds up showing the page, proves video playback or causes a reload.
 */
internal class PageObservation(
    private val pane: View,
    private val view: WebView,
    private val document: DocumentLoad,
    private val handler: Handler,
    private val probe: (((Boolean?) -> Unit) -> Unit)?,
    private val onDisplay: (String) -> Unit,
    private val publish: () -> Unit
) {
    private var attempt = 0L
    private var generation = 0L
    private var foreground = false
    private var since = 0L
    private var elapsed = 0L
    private var checked = false
    private var ready = false
    private var visualRequested = false
    private var visualDraw = false
    private var displayed = false
    private var preDraw: OneShotPreDrawListener? = null
    private var span: WebSpan? = null
    var slow = false
        private set

    private val check = Runnable {
        checked = true
        if (!document.waitingForContent) checkContent()
    }
    private val warn = Runnable {
        if (ready || !foreground) return@Runnable
        slow = true
        publish()
        if (!document.waitingForContent) checkContent()
    }

    fun update(active: Boolean) {
        if (attempt != document.attempt) {
            deactivate()
            attempt = document.attempt
            elapsed = 0L
            displayed = false
            ready = false
            checked = false
            slow = false
        }
        if (!active || attempt == 0L || document.error.isNotEmpty()) {
            deactivate()
            if (document.error.isNotEmpty()) slow = false
            return
        }
        if (!foreground) {
            foreground = true
            since = SystemClock.uptimeMillis()
            if (!ready) {
                if (!checked) handler.postDelayed(check, (4_000L - elapsed).coerceAtLeast(0L))
                if (!slow) handler.postDelayed(warn, (12_000L - elapsed).coerceAtLeast(0L))
            }
        }
        if (document.waitingForContent) return
        if (probe == null || !document.inspectContent) markReady()
        // A previously observed hot page needs no extra provider round trip outside a trace.
        if (!visualRequested && (!displayed || Trace.isEnabled())) {
            visualRequested = true
            val ticket = generation
            if (measurable()) observeVisual(ticket)
            else preDraw = pane.doOnPreDraw {
                if (valid(ticket) && measurable()) observeVisual(ticket)
            }
        }
    }

    /** A delayed finish or SPA transition can supply evidence after a previously empty commit. */
    fun checkLateContent() {
        if (foreground && checked && !ready && !document.waitingForContent) checkContent()
    }

    private fun measurable() = view.isAttachedToWindow && view.isShown && view.width > 0 && view.height > 0
    private fun valid(ticket: Long) = foreground && generation == ticket && attempt == document.attempt &&
        document.error.isEmpty() && !document.waitingForContent

    private fun observeVisual(ticket: Long) {
        span = WebSpan("visualState")
        val callback = object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (requestId != ticket || !valid(ticket)) return
                span?.end()
                span = null
                preDraw = pane.doOnPreDraw {
                    if (valid(ticket) && measurable()) {
                        webTrace("visualPreDraw") { visualDraw = true }
                        report()
                    }
                }
                pane.invalidate()
                if (!ready) checkContent()
            }
        }
        try {
            view.postVisualStateCallback(ticket, callback)
        } catch (_: RuntimeException) {
            // Readiness is advisory. Keep the page and the foreground timeout usable.
            span?.end()
            span = null
        }
    }

    private fun checkContent() {
        val ticket = generation
        if (!valid(ticket) || ready || !document.inspectContent) return
        try {
            probe?.invoke { present ->
                if (valid(ticket) && !ready && present == true) {
                    val clearWarning = slow
                    markReady()
                    if (clearWarning) publish()
                }
            }
        } catch (_: RuntimeException) {
            // A provider may reject JS while exiting. This probe never decides navigation.
        }
    }

    private fun markReady() {
        if (ready) return
        ready = true
        slow = false
        cancelClock()
        report()
    }

    private fun report() {
        if (!displayed && visualDraw && ready) {
            displayed = true
            onDisplay(if (document.inspectContent) "readerCandidate" else "signIn")
        }
    }

    private fun cancelClock() {
        handler.removeCallbacks(check)
        handler.removeCallbacks(warn)
    }

    // Only the host pane is touched here. This also runs after renderer death.
    fun deactivate() {
        if (!foreground) return
        elapsed += SystemClock.uptimeMillis() - since
        foreground = false
        generation++
        cancelClock()
        preDraw?.removeListener()
        preDraw = null
        visualRequested = false
        visualDraw = false
        span?.end()
        span = null
    }
}
