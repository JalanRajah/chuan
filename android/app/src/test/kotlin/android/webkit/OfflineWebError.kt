package android.webkit

/** The framework constructor has package visibility. This fixture is only on the JVM test classpath. */
class OfflineWebError(private val code: Int) : WebResourceError() {
    override fun getErrorCode() = code
    override fun getDescription() = "Offline test"
}
