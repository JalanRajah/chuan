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

/** The original site key is still the active profile. Never infer login from its existence. */
internal class BrowserProfiles(private val prefs: SharedPreferences) {
    // Key by picture content, not position or username. Another profile cannot
    // inherit a stale thumbnail when the website changes the signed-in user.
    private val avatars = LruCache<String, ImageBitmap>(16)
    fun clearImages() = avatars.evictAll()

    private fun loadAvatar(encoded: String?): ImageBitmap? {
        if (encoded.isNullOrEmpty() || encoded.length > 20_000) return null
        avatars.get(encoded)?.let { return it }
        return decodeAvatar(encoded)?.also { avatars.put(encoded, it) }
    }

    private fun fresh(site: Network) = "chuan-browser-" + site.id + "-" + UUID.randomUUID()
    private fun saved(site: Network) = prefs.getString("saved:" + site.id, null)
        ?.split(',')?.filter { it.isNotBlank() }?.distinct().orEmpty()

    // Include pending sign-ins. Switching away must never schedule another account for deletion.
    fun retained(site: Network) = saved(site) + listOfNotNull(
        prefs.getString(site.id, null), prefs.getString("pending:" + site.id, null)
    )

    @SuppressLint("UseKtx")
    private fun commit(change: SharedPreferences.Editor.() -> Unit) {
        if (!prefs.edit().apply(change).commit()) throw BrowserError("无法保存本机配置")
    }

    fun active(site: Network): String = prefs.getString(site.id, null)
        ?: fresh(site).also { id -> commit { putString(site.id, id) } }

    fun target(site: Network, choice: String?): String {
        val saved = saved(site)
        if (choice != null) {
            require(choice in saved)
            return choice
        }
        require(active(site) in saved)
        return prefs.getString("pending:" + site.id, null) ?: fresh(site)
    }

    fun activate(site: Network, id: String) {
        val saved = saved(site)
        val pending = "pending:" + site.id
        require(id in saved || (id.startsWith("chuan-browser-" + site.id + "-") &&
            active(site) in saved && prefs.getString(pending, id) == id))
        commit {
            putString(site.id, id)
            if (id !in saved) putString(pending, id)
        }
    }

    /** This path runs inside a long press. Never decode an image here. */
    fun list(site: Network): AccountList {
        val current = active(site)
        return AccountList(current, saved(site).map { id ->
            LocalAccount(id, prefs.getString("name:$id", null).orEmpty(),
                prefs.getString("handle:$id", null).orEmpty(),
                prefs.getInt("unread:$id", -1).takeIf { it >= 0 },
                prefs.getString("avatar:$id", null)?.let(avatars::get))
        })
    }

    /** Read-only worker step. Never create a profile or commit preferences here. */
    fun withAvatars(list: AccountList): AccountList = list.copy(saved = list.saved.map { item ->
        if (item.avatar != null) return@map item
        val image = loadAvatar(prefs.getString("avatar:" + item.id, null))
        if (image == null) item else item.copy(avatar = image)
    })

    fun save(site: Network, nickname: String) {
        require(nickname.isNotBlank() && nickname.length <= 32)
        val id = active(site)
        val ids = saved(site)
        commit {
            // A navigation snapshot can arrive while the local nickname dialog is open.
            if (id !in ids) putString("saved:" + site.id, (ids + id).joinToString(","))
            putString("name:$id", nickname)
            putBoolean("custom:$id", true)
            remove("pending:" + site.id)
        }
    }

    data class Badge(val name: String, val handle: String, val photo: String?, val count: Int)

    fun parseBadge(raw: String?): Badge? {
        if (raw == null || raw.length > 24_000) return null
        val info = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return Badge(
            info.optString("name").cleanLabel(64),
            info.optString("handle").cleanLabel(64),
            info.optString("avatar").takeIf { loadAvatar(it) != null },
            info.optInt("unread", -1).coerceIn(-1, 100)
        )
    }

    // Only an explicit long press can refresh the navigation badge. No background logins.
    fun refresh(site: Network, id: String, badge: Badge?) {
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
        commit {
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
