package app.chuan

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import org.json.JSONObject
import java.util.UUID
import java.util.WeakHashMap

/** The original site key is still the active profile. Never infer login from its existence. */
internal class BrowserProfiles(private val prefs: SharedPreferences) {
    // Key by picture content, not position or username. Another profile cannot
    // inherit a stale thumbnail when the website changes the signed-in user.
    // Workers capture the cache before dispatch. A late decode only reaches its old generation.
    @Volatile var avatars = LruCache<String, ImageBitmap>(16)
        private set
    fun clearImages() {
        avatars = LruCache(16)
    }

    private fun loadAvatar(encoded: String?, cache: LruCache<String, ImageBitmap>): ImageBitmap? {
        if (encoded.isNullOrEmpty() || encoded.length > 20_000) return null
        cache.get(encoded)?.let { return it }
        return decodeAvatar(encoded)?.also { cache.put(encoded, it) }
    }

    private fun fresh(site: Network) = "chuan-browser-" + site.id + "-" + UUID.randomUUID()
    private fun saved(site: Network) = prefs.getString("saved:" + site.id, null)
        ?.split(',')?.filter { it.isNotBlank() }?.distinct().orEmpty()

    // Include pending sign-ins. Switching away must never schedule another account for deletion.
    fun retained(site: Network) = saved(site) + listOfNotNull(
        prefs.getString(site.id, null), prefs.getString("pending:" + site.id, null)
    )

    // Main-thread profile transactions. A failed commit can still change SharedPreferences
    // in memory. If rollback also fails, block new bindings/writes even across Activity recreation.
    private companion object {
        val blocked = WeakHashMap<SharedPreferences, MutableSet<Network>>()
        val xHandle = Regex("@[A-Za-z0-9_]{1,15}")
        val xCount = Regex("""(?:[0-9]{1,12}|[0-9]{1,3}(?:[,. ][0-9]{3}){1,3}|[0-9]{1,4}(?:[.,][0-9]{1,2})?[KkMmBb万萬亿億])\+?""")
    }

    fun checkAvailable(site: Network) {
        if (blocked[prefs]?.contains(site) == true) throw BrowserError("本机账号配置未保存，请重启应用后重试")
    }

    @SuppressLint("UseKtx")
    private fun commit(site: Network, profile: String? = null, change: SharedPreferences.Editor.() -> Unit) {
        checkAvailable(site)
        val keys = mutableListOf(site.id, "pending:" + site.id)
        if (profile != null) {
            keys.add("saved:" + site.id)
            for (field in listOf("name", "handle", "unread", "avatar", "custom")) keys.add("$field:$profile")
        }
        val before = if (profile == null) keys.associateWith { prefs.getString(it, null) }
            else prefs.all.let { all -> keys.associateWith { all[it] } }
        if (runCatching { prefs.edit().apply(change).commit() }.getOrDefault(false)) return
        val restored = runCatching {
            val rollback = prefs.edit()
            for ((key, value) in before) when (value) {
                is String -> rollback.putString(key, value)
                is Int -> rollback.putInt(key, value)
                is Boolean -> rollback.putBoolean(key, value)
                null -> rollback.remove(key)
                else -> error("Invalid profile setting")
            }
            rollback.commit() && prefs.all.let { all -> before.all { all[it.key] == it.value } }
        }.getOrDefault(false)
        if (!restored) blocked.getOrPut(prefs) { mutableSetOf() }.add(site)
        throw BrowserError("无法保存本机配置")
    }

    fun active(site: Network): String {
        checkAvailable(site)
        val id = prefs.getString(site.id, null)
            ?: fresh(site).also { id -> commit(site) { putString(site.id, id) } }
        require(id.startsWith("chuan-browser-" + site.id + "-"))
        return id
    }

    fun target(site: Network, choice: String?): String {
        checkAvailable(site)
        val saved = saved(site)
        if (choice != null) {
            require(choice in saved && choice.startsWith("chuan-browser-" + site.id + "-"))
            return choice
        }
        require(active(site) in saved)
        val id = prefs.getString("pending:" + site.id, null) ?: fresh(site)
        require(id.startsWith("chuan-browser-" + site.id + "-"))
        return id
    }

    fun activate(site: Network, id: String) {
        val saved = saved(site)
        val pending = "pending:" + site.id
        require(id.startsWith("chuan-browser-" + site.id + "-"))
        require(id in saved || (active(site) in saved && prefs.getString(pending, id) == id))
        commit(site) {
            putString(site.id, id)
            if (id !in saved) putString(pending, id)
        }
    }

    // No image decoding on the UI thread. Only use an already available thumbnail.
    private fun account(id: String) = LocalAccount(id, prefs.getString("name:$id", null).orEmpty(),
        prefs.getString("handle:$id", null).orEmpty(),
        prefs.getInt("unread:$id", -1).takeIf { it >= 0 },
        prefs.getString("avatar:$id", null)?.let(avatars::get))

    fun list(site: Network) = AccountList(active(site), saved(site).map(::account))

    /** Read-only worker step. Never create a profile or commit preferences here. */
    fun withAvatars(list: AccountList, cache: LruCache<String, ImageBitmap> = avatars) = list.copy(saved = list.saved.map { item ->
        if (item.avatar != null) return@map item
        val image = loadAvatar(prefs.getString("avatar:" + item.id, null), cache)
        if (image == null) item else item.copy(avatar = image)
    })

    fun save(site: Network, nickname: String) {
        require(nickname.isNotBlank() && nickname.length <= 32)
        val id = active(site)
        val ids = saved(site)
        commit(site, id) {
            // A navigation snapshot can arrive while the local nickname dialog is open.
            if (id !in ids) putString("saved:" + site.id, (ids + id).joinToString(","))
            putString("name:$id", nickname)
            putBoolean("custom:$id", true)
            remove("pending:" + site.id)
        }
    }

    data class Badge(val name: String, val handle: String, val photo: String?, val count: Int)

    private fun navigationSnapshot(raw: String?): JSONObject? {
        if (raw == null || raw.length > 24_000) return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun parseBadge(raw: String?, cache: LruCache<String, ImageBitmap> = avatars): Badge? {
        val info = navigationSnapshot(raw) ?: return null
        return Badge(
            info.optString("name").cleanLabel(64),
            info.optString("handle").cleanLabel(64),
            info.optString("avatar").takeIf { loadAvatar(it, cache) != null },
            info.optInt("unread", -1).coerceIn(-1, 100)
        )
    }

    /** Read-only worker step. A site can change users without changing its WebView profile. */
    fun sidebarProfile(id: String, raw: String?, cache: LruCache<String, ImageBitmap>): SidebarProfile? {
        val info = navigationSnapshot(raw) ?: return null
        val handle = info.optString("handle").takeIf(xHandle::matches)
        val avatar = loadAvatar(info.optString("avatar"), cache) ?:
            if (handle != null && handle.equals(prefs.getString("handle:$id", null), ignoreCase = true)) {
                loadAvatar(prefs.getString("avatar:$id", null), cache)
            } else null
        // Counts belong only to the live page. Never borrow them from a saved login.
        fun count(key: String) = info.optString(key).takeIf {
            handle != null && it.length <= 16 && xCount.matches(it)
        }
        val profile = SidebarProfile(avatar, count("following"), count("followers"))
        return profile.takeUnless { it.avatar == null && it.following == null && it.followers == null }
    }

    // Only explicitly opening account management refreshes the badge. No background logins.
    fun refresh(site: Network, id: String, badge: Badge?) {
        if (blocked[prefs]?.contains(site) == true) return
        if (prefs.getString(site.id, null) != id || badge == null) return
        val (name, handle, photo, count) = badge
        val saved = saved(site)
        if (name.isEmpty() && id !in saved) return
        val previous = prefs.getString("handle:$id", null).orEmpty()
        val changed = previous.isNotEmpty() && handle.isNotEmpty() && previous != handle
        if (!changed && prefs.getInt("unread:$id", -1) == count &&
            (name.isEmpty() || prefs.getBoolean("custom:$id", false) || prefs.getString("name:$id", "") == name) &&
            (handle.isEmpty() || previous == handle) &&
            (photo == null || prefs.getString("avatar:$id", null) == photo)) return
        // SharedPreferences applies the display snapshot in memory immediately. Profile
        // selection and registration use synchronous commits, unlike these optional labels.
        prefs.edit {
            if (id !in saved) {
                putString("saved:" + site.id, (saved + id).joinToString(","))
                remove("pending:" + site.id)
            }
            if (changed) remove("custom:$id").remove("avatar:$id")
            if (name.isNotEmpty() && (changed || !prefs.getBoolean("custom:$id", false))) {
                putString("name:$id", name)
            }
            if (handle.isNotEmpty()) putString("handle:$id", handle)
            if (photo != null) putString("avatar:$id", photo)
            putInt("unread:$id", count)
        }
    }

    fun forgetActive(site: Network) {
        val id = prefs.getString(site.id, null) ?: return
        val remaining = saved(site) - id
        commit(site, id) {
            remove(site.id)
            if (prefs.getString("pending:" + site.id, null) == id) remove("pending:" + site.id)
            putString("saved:" + site.id, remaining.joinToString(","))
            for (field in listOf("name", "handle", "unread", "avatar", "custom")) remove("$field:$id")
        }
    }
}

private fun String.cleanLabel(limit: Int) = filterNot { it.isISOControl() || it in '\u202a'..'\u202e' }
    .trim().take(limit)

// Accept only the small JPEG produced by the page's account thumbnail. Never fetch arbitrary URLs.
private fun decodeAvatar(encoded: String) = runCatching {
    val bytes = Base64.decode(encoded, Base64.NO_WRAP)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outMimeType != "image/jpeg" || bounds.outWidth !in 1..96 || bounds.outHeight !in 1..96) null
    else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()
