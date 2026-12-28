package app.chuan

import android.annotation.SuppressLint
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Real provider, debug application only. Synthetic same-origin documents, no site requests. */
@RunWith(AndroidJUnit4::class)
class ProfileIsolationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val views by lazy { AndroidSiteWebViews(instrumentation.targetContext) }
    private val open = mutableSetOf<WebView>()
    private val rendererFailure = CompletableFuture<String>()
    private val site = Network.X

    private fun <T> ui(action: () -> T): T {
        val task = FutureTask { action() }
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    @After fun close() = ui {
        open.forEach { it.destroy() }
        open.clear()
        views.close()
    }

    @Test fun missingProfilesAndForeignProfileNamesFailClosed() {
        ui {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                try {
                    views.create(site, "chuan-browser-ig-" + UUID.randomUUID())
                    fail("A different platform's profile must be rejected")
                } catch (_: IllegalArgumentException) {
                    // A valid profile of the wrong platform must fail before allocation.
                }
            } else {
                try {
                    views.create(site)
                    fail("WebView without isolated profiles must be rejected")
                } catch (_: BrowserError) {
                    // Expected. No navigation should be attempted.
                }
            }
        }
    }

    @Test fun sameOriginCookieLocalStorageAndIndexedDbStayWithTheirOriginalProfiles() {
        assumeTrue(ui { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) })
        val first = "chuan-browser-x-" + UUID.randomUUID()
        val second = "chuan-browser-x-" + UUID.randomUUID()
        val a = ui { create(first) }
        roundTrip(a, "empty", "A")
        val b = ui { create(second) }
        roundTrip(b, "empty", "B")
        roundTrip(a, "A", "A")
        ui {
            open.remove(a)
            a.destroy()
        }
        roundTrip(ui { create(first) }, "A", "A")
        roundTrip(b, "B", "B")
    }

    @Test fun nativeCookieJarsStaySeparateAcrossPlatformsAccountsAndRecreation() {
        assumeTrue(ui { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) })
        val origin = "https://isolated.test/"
        val first = "chuan-browser-x-" + UUID.randomUUID()
        val second = "chuan-browser-x-" + UUID.randomUUID()
        val other = "chuan-browser-ig-" + UUID.randomUUID()
        ui {
            fun jar(view: WebView) = WebViewCompat.getProfile(view).cookieManager
            val a = create(first)
            val b = create(second)
            val c = create(other, Network.INSTAGRAM)
            for ((view, marker) in listOf(a to "A", b to "B", c to "C")) {
                assertNull(jar(view).getCookie(origin))
                jar(view).setCookie(origin, "marker=$marker; Path=/; Secure; SameSite=Strict")
            }
            open.remove(a)
            a.destroy()
            assertEquals("marker=A", jar(create(first)).getCookie(origin))
            assertEquals("marker=B", jar(b).getCookie(origin))
            assertEquals("marker=C", jar(c).getCookie(origin))
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(id: String, network: Network = site): WebView =
        views.create(network, id).also { view ->
            open.add(view)
            assertEquals(id, WebViewCompat.getProfile(view).name)
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.blockNetworkLoads = true
            view.webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (open.remove(view)) view.destroy()
                    rendererFailure.completeExceptionally(
                        AssertionError("Isolation document lost its renderer. Crash = ${detail.didCrash()}")
                    )
                    return true
                }
            }
        }

    private fun roundTrip(view: WebView, before: String, after: String) {
        val result = CompletableFuture<String>()
        // Ignore late title callbacks from another document at this same origin.
        val token = UUID.randomUUID().toString()
        val html = """
            <!doctype html><meta charset="utf-8">
            <script>
              const fail = () => { document.title = "failure-$token" }
              window.onerror = fail
              const opening = indexedDB.open("isolated", 1)
              opening.onerror = fail
              opening.onupgradeneeded = () => opening.result.createObjectStore("markers")
              opening.onsuccess = () => {
                const db = opening.result
                const transaction = db.transaction("markers", "readwrite")
                const markers = transaction.objectStore("markers")
                const read = markers.get("session")
                let ok = false
                transaction.onabort = fail
                transaction.oncomplete = () => {
                  db.close()
                  document.title = ok ? "success-$token" : "failure-$token"
                }
                read.onsuccess = () => {
                  const cookie = document.cookie.split("marker=")[1] || "empty"
                  const values = [read.result || "empty", localStorage.getItem("marker") || "empty", cookie]
                  if (!values.every(value => value === "$before")) return
                  document.cookie = "marker=$after; Secure; Path=/; SameSite=Strict"
                  localStorage.setItem("marker", "$after")
                  markers.put("$after", "session")
                  ok = localStorage.getItem("marker") === "$after" && document.cookie === "marker=$after"
                }
              }
            </script>
        """.trimIndent()
        ui {
            check(view in open)
            view.webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) {
                    if (title == "success-$token" || title == "failure-$token") result.complete(title)
                }
            }
            view.loadDataWithBaseURL("https://isolated.test/", html, "text/html", "UTF-8", null)
        }
        assertEquals("success-$token", CompletableFuture.anyOf(result, rendererFailure).get(90, TimeUnit.SECONDS))
    }
}
