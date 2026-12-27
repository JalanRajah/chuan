package app.chuan

import android.app.Activity
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.WebChromeClient.FileChooserParams
import android.webkit.WebChromeClient.FileChooserParams.*
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class WebMediaPickerTest {
    private val host = Robolectric.buildActivity(ComponentActivity::class.java)
    private val messages = mutableListOf<String>()
    private val replies = mutableListOf<List<Uri>?>()
    private lateinit var picker: WebMediaPicker
    private val photo = Uri.parse("content://test.media/picture.jpg")
    private val movie = Uri.parse("content://test.media/video.mp4")

    @Before fun start() {
        Robolectric.setupContentProvider(Files::class.java, "test.media")
        host.create()
        picker = WebMediaPicker(host.get()) { messages += it }
        host.start().resume()
    }

    @After fun stop() {
        picker.cancel()
        host.pause().stop().destroy()
    }

    private fun open(types: String, mode: Int = MODE_OPEN) {
        picker.open(object : FileChooserParams() {
            override fun getMode() = mode
            override fun getAcceptTypes() = arrayOf(types)
            override fun isCaptureEnabled() = false
            override fun getTitle(): CharSequence? = null
            override fun getFilenameHint(): String? = null
            override fun createIntent(): Intent = error("The browser controls the picker intent")
        }) { replies.add(it?.toList()) }
    }

    private fun started(): Intent = shadowOf(host.get()).nextStartedActivityForResult.intent

    private fun deliver(started: Intent, data: Intent?, code: Int = Activity.RESULT_OK) {
        shadowOf(host.get()).receiveResult(started, code, data)
    }

    private fun awaitReply(count: Int) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (replies.size < count && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertEquals(count, replies.size)
    }

    @Test fun imageAndVideoReturnThroughTheSystemPickerEvenBeforeResume() {
        for ((index, pair) in listOf("image/*" to photo, "video/*" to movie).withIndex()) {
            val (type, uri) = pair
            open(type)
            val intent = started()
            assertEquals(MediaStore.ACTION_PICK_IMAGES, intent.action)
            assertEquals(type, intent.type)
            host.pause()
            deliver(intent, Intent().setData(uri))
            awaitReply(index + 1)
            host.resume()
            assertEquals(listOf(uri), replies.last())
        }
        assertTrue(messages.isEmpty())
    }

    @Test fun mixedSelectionPreservesOrderWithoutDuplicates() {
        open("image/jpeg, image/png, video/mp4,video/quicktime", MODE_OPEN_MULTIPLE)
        val intent = started()
        assertTrue(intent.getIntExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, 0) > 1)
        val selection = ClipData.newRawUri("video", movie).apply { addItem(ClipData.Item(photo)) }
        deliver(intent, Intent().apply { data = movie; clipData = selection })
        awaitReply(1)
        assertEquals(listOf(movie, photo), replies.single())
    }

    @Test fun dismissAndLateResultCannotReachAnotherTab() {
        open("image/*")
        deliver(started(), Intent().setData(photo), Activity.RESULT_CANCELED)
        assertNull(replies.single())
        assertTrue(messages.isEmpty())
        open("image/*")
        val old = started()
        picker.cancel()
        picker.cancel()
        open("video/*")
        assertEquals(listOf(null, null, null), replies)
        deliver(old, Intent().setData(photo))
        open("video/*")
        deliver(started(), Intent().setData(movie))
        awaitReply(4)
        assertEquals(listOf(null, null, null, listOf(movie)), replies)
    }

    @Test fun rejectsUnexpectedUriTypeUnreadableFileOrExtraItems() {
        val invalid = listOf(
            movie, Uri.parse("file:///local/picture.jpg"), Uri.parse("https://example.org/picture.jpg"),
            Uri.parse("content://test.media/missing.jpg"), Uri.parse("content://test.media/document.txt")
        )
        for ((index, uri) in invalid.withIndex()) {
            open("image/jpeg")
            deliver(started(), Intent().setData(uri))
            awaitReply(index + 1)
        }
        open("*/*")
        deliver(started(), Intent().apply { data = photo; clipData = ClipData.newRawUri("extra", movie) })
        awaitReply(invalid.size + 1)
        assertTrue(replies.all { it == null })
        assertEquals(replies.size, messages.size)
    }

    @Test fun invalidBatchIsRejectedAsAWholeAndCancellationWinsDuringValidation() {
        open("image/*", MODE_OPEN_MULTIPLE)
        val selection = ClipData.newRawUri("image", photo).apply { addItem(ClipData.Item(movie)) }
        deliver(started(), Intent().apply { clipData = selection })
        awaitReply(1)
        assertNull(replies.single())
        open("video/mp4")
        deliver(started(), Intent().setData(movie))
        picker.cancel()
        open("image/jpeg")
        deliver(started(), Intent().setData(photo))
        awaitReply(3)
        assertEquals(listOf(null, null, listOf(photo)), replies)
    }

    @Test fun unsupportedInputsDoNotOpenFilesOrAskForPermissions() {
        open("application/pdf, text/plain")
        open("image/*", MODE_SAVE)
        assertEquals(listOf(null, null), replies)
        assertNull(shadowOf(host.get()).peekNextStartedActivityForResult())
    }

    @Test fun documentFallbackRestrictsGenericAndSpecificInputsToVisualMedia() {
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("mp4", "video/mp4")
        val generic = MediaFilter.from(MODE_OPEN, emptyArray())!!.documents()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, generic.action)
        assertTrue(generic.hasCategory(Intent.CATEGORY_OPENABLE))
        assertFalse(generic.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, true))
        assertEquals(setOf("image/*", "video/*"), generic.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toSet())
        val mixed = MediaFilter.from(MODE_OPEN_MULTIPLE, arrayOf(" IMAGE/JPG, .mp4", "audio/*"))!!.documents()
        assertTrue(mixed.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        assertEquals(setOf("image/jpeg", "video/mp4"), mixed.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toSet())
    }

    /** Serve short-lived read-only descriptors without any external storage permission. */
    class Files : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri) = when (uri.lastPathSegment) {
            "picture.jpg", "missing.jpg" -> "image/jpeg"
            "video.mp4" -> "video/mp4"
            else -> "text/plain"
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (uri.lastPathSegment == "missing.jpg") throw FileNotFoundException()
            check(mode == "r")
            val fixture = File(requireNotNull(context).cacheDir, "picker-sample")
            fixture.writeBytes(byteArrayOf(1, 2, 3))
            return ParcelFileDescriptor.open(fixture, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                           selectionArgs: Array<out String>?, sortOrder: String?) = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
