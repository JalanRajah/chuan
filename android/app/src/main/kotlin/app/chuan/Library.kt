package app.chuan

import android.content.Context
import androidx.room.*

@Entity(tableName = "saved_links")
data class Bookmark(
    @PrimaryKey val key: String,
    val title: String,
    val note: String,
    val tags: String,
    val savedAt: Long
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM saved_links ORDER BY savedAt DESC")
    suspend fun all(): List<Bookmark>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(record: Bookmark)
    @Query("DELETE FROM saved_links WHERE `key` = :key")
    suspend fun remove(key: String)
    @Query("DELETE FROM saved_links")
    suspend fun clear()
}

@Database(entities = [Bookmark::class], version = 1)
abstract class Library : RoomDatabase() {
    abstract fun records(): LibraryDao
    companion object {
        @Volatile private var instance: Library? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, Library::class.java, "library.db")
                .build().also { instance = it }
        }
    }
}

internal class RoomBookmarks(private val records: LibraryDao) : BookmarkStore {
    override suspend fun load(): List<SavedLink> = records.all().mapNotNull { item ->
        val post = PostLink.parse(item.key)?.takeIf { it.url == item.key } ?: return@mapNotNull null
        SavedLink(post, item.title, item.tags, item.note)
    }

    override suspend fun put(record: SavedLink) {
        records.save(Bookmark(record.link.url, record.title, record.note, record.tags, System.currentTimeMillis()))
    }

    override suspend fun remove(link: PostLink) = records.remove(link.url)
}
