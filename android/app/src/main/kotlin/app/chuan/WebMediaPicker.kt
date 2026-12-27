package app.chuan

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The website owns the composer. Only its image/video file input reaches Android. */
internal class MediaFilter private constructor(val types: Set<String>, val multiple: Boolean) {
    companion object {
        fun from(mode: Int, accept: Array<String>): MediaFilter? {
            if (mode != FileChooserParams.MODE_OPEN && mode != FileChooserParams.MODE_OPEN_MULTIPLE) return null
            val tokens = accept.flatMap { it.split(',') }
                .map { it.substringBefore(';').trim().lowercase() }.filter { it.isNotEmpty() }
            val types = if (tokens.isEmpty() || "*/*" in tokens || "*" in tokens) {
                setOf("image/*", "video/*")
            } else {
                tokens.mapNotNull {
                    if (it.startsWith('.')) MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1)) else it
                }.map { canonical(it) }.filter { it.startsWith("image/") || it.startsWith("video/") }.toSet()
            }
            if (types.isEmpty()) return null
            return MediaFilter(types, mode == FileChooserParams.MODE_OPEN_MULTIPLE)
        }

        private fun canonical(type: String) = when (type) {
            "image/jpg", "image/pjpeg" -> "image/jpeg"
            "video/mov" -> "video/quicktime"
            else -> type
        }
    }

    fun intent(context: Context): Intent {
        // AndroidX uses the system photo picker when available, including supported backports.
        val type = when {
            types.size == 1 && !types.first().endsWith("/*") -> PickVisualMedia.SingleMimeType(types.first())
            types.all { it.startsWith("image/") } -> PickVisualMedia.ImageOnly
            types.all { it.startsWith("video/") } -> PickVisualMedia.VideoOnly
            else -> PickVisualMedia.ImageAndVideo
        }
        val request = PickVisualMediaRequest.Builder().setMediaType(type).setOrderedSelection(multiple).build()
        val intent = if (multiple) PickMultipleVisualMedia().createIntent(context, request)
            else PickVisualMedia().createIntent(context, request)
        return if (intent.action == Intent.ACTION_OPEN_DOCUMENT) documents() else intent
    }

    fun documents() = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = types.singleOrNull() ?: "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
    }

    // A picker may ignore MIME hints. Validate the complete selection before returning any URI.
    fun readable(resolver: ContentResolver, uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) return false
        return try {
            val type = canonical(resolver.getType(uri)?.lowercase() ?: return false)
            if (type !in types && type.substringBefore('/') + "/*" !in types) return false
            resolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false // A temporary permission can expire or the document can disappear.
        }
    }
}

/** One activity result at a time. A picker pauses the activity and can return before onResume. */
internal class WebMediaPicker(
    private val activity: ComponentActivity,
    private val message: (String) -> Unit
) {
    private class Request(val filter: MediaFilter, val callback: ValueCallback<Array<Uri>>)
    private var pending: Request? = null
    private var waitingForResult = false
    private val launcher = activity.registerForActivityResult(StartActivityForResult(), ::receive)

    fun open(params: FileChooserParams, callback: ValueCallback<Array<Uri>>) {
        val filter = MediaFilter.from(params.mode, params.acceptTypes)
        if (filter == null || waitingForResult || pending != null) {
            message(if (filter == null) "目前仅支持选择图片和视频" else "请先完成上一次选择")
            callback.onReceiveValue(null)
            return
        }
        pending = Request(filter, callback)
        waitingForResult = true
        try {
            val intent = filter.intent(activity)
            try {
                launcher.launch(intent)
            } catch (missing: ActivityNotFoundException) {
                if (intent.action == Intent.ACTION_OPEN_DOCUMENT) throw missing
                launcher.launch(filter.documents())
            }
        } catch (_: RuntimeException) {
            waitingForResult = false
            cancel()
            message("无法打开系统选择器，请检查相册或文件应用")
        }
    }

    private fun receive(result: ActivityResult) {
        waitingForResult = false
        val request = pending ?: return
        // The contract handles both Intent.data and ClipData, preserving order and removing duplicates.
        val uris = GetMultipleContents().parseResult(result.resultCode, result.data)
        if (uris.isEmpty()) return cancel()
        activity.lifecycleScope.launch {
            val valid = (request.filter.multiple || uris.size == 1) && withContext(Dispatchers.IO) {
                uris.all { request.filter.readable(activity.contentResolver, it) }
            }
            if (pending !== request) return@launch
            pending = null
            if (!valid) message("无法读取所选文件，或格式不符合网页要求，请重新选择")
            request.callback.onReceiveValue(if (valid) uris.toTypedArray() else null)
        }
    }

    fun cancel() {
        val request = pending ?: return
        pending = null
        // Keep the launcher reserved until any old system result is drained.
        request.callback.onReceiveValue(null)
    }
}
