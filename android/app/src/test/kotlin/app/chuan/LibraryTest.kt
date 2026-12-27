package app.chuan

import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LibraryTest {
    @Test fun persistUpdateAndDeleteAcrossReopen() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val file = "test-collection.db"
        fun open() = Room.databaseBuilder(context, Library::class.java, file)
            .allowMainThreadQueries().build()

        val first = Bookmark("https://x.com/user/status/123", "第一条", "备注", "旅行", 1)
        val second = Bookmark("https://www.instagram.com/p/Example/", "第二条", "", "", 2)
        val updated = first.copy(note = "更新后的备注", savedAt = 3)
        val db = open()
        try {
            db.records().save(first)
            db.records().save(second)
            db.records().save(updated)
        } finally {
            db.close()
        }

        val reopened = open()
        try {
            val dao = reopened.records()
            assertEquals(listOf(updated, second), dao.all())
            val storage = RoomBookmarks(dao)
            val imported = storage.load()
            assertEquals(listOf(updated.key, second.key), imported.map { it.link.url })
            assertEquals(updated.title, imported.first().title)
            assertEquals(updated.tags, imported.first().tags)
            assertEquals(updated.note, imported.first().note)
            storage.put(imported.first().copy(note = "KMP 更新", tags = "新标签"))
            assertEquals(2, dao.all().size)
            assertEquals("KMP 更新", dao.all().first().note)
            assertEquals("新标签", dao.all().first().tags)
            storage.remove(imported.first().link)
            assertEquals(listOf(second), dao.all())
            dao.clear()
            assertTrue(dao.all().isEmpty())
        } finally {
            reopened.close()
            context.deleteDatabase(file)
        }
    }
}
