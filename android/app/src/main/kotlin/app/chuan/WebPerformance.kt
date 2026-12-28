package app.chuan

import android.content.Context
import android.webkit.WebView
import androidx.tracing.Trace
import androidx.tracing.trace
import java.util.concurrent.atomic.AtomicInteger

/** No URLs, account identifiers or site content in Perfetto. */
internal inline fun <T> webTrace(section: String, block: () -> T): T =
    trace({ "Chuan." + section }, block)

/** A finite set of public site pairs. Do not build a label on the normal, untraced path. */
internal inline fun <T> traceSelection(from: Network?, to: Network, block: () -> T): T =
    trace({ "Chuan.select." + (from?.id ?: "none") + "." + to.id }, block)

/** Trace cookies are process-local and never derived from an account or document. */
internal class WebSpan(section: String) {
    private val name = "Chuan." + section
    private val cookie = next.incrementAndGet()
    private var pending = Trace.isEnabled()

    init {
        if (pending) Trace.beginAsyncSection(name, cookie)
    }

    fun end() {
        if (pending) Trace.endAsyncSection(name, cookie)
        pending = false
    }

    private companion object {
        val next = AtomicInteger()
    }
}

internal data class WebExperiments(
    val limitLowRam: Boolean = BuildConfig.LIMIT_LOW_RAM,
    val recoverRenderer: Boolean = BuildConfig.RECOVER_RENDERER,
    val disableScriptPause: Set<String> = if (BuildConfig.DISABLE_SCRIPT_PAUSE.isEmpty()) emptySet()
        else BuildConfig.DISABLE_SCRIPT_PAUSE.split(',').toSet()
)

internal interface WebKitOptions {
    fun prepare(context: Context) = Unit
    fun observe(view: WebView): (() -> Unit)? = null
}
