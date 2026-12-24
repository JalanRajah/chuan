package app.chuan

import android.content.Context
import androidx.room.*
import org.json.JSONObject

private val postPattern = Regex(
    """https://(?:www\.instagram\.com/(?:p|reel|tv)/[A-Za-z0-9_-]{1,80}/|x\.com/(?:[a-z0-9_]{1,15}|i/web)/status/[0-9]{1,24})"""
)
fun isPostUrl(url: String) = postPattern.matches(url)

@Entity(tableName = "saved_links")
data class Bookmark(
    @PrimaryKey val key: String,
    val title: String,
    val note: String,
    val tags: String,
    val savedAt: Long
) {
    fun json(): JSONObject = JSONObject().put("key", key).put("title", title)
        .put("note", note).put("tags", tags).put("savedAt", savedAt)

    companion object {
        fun from(json: JSONObject, demos: Boolean): Bookmark {
            val key = json.getString("key")
            require(isPostUrl(key) || (demos && key.matches(Regex("demo:(ig|x):[0-9]{1,12}"))))
            val title = json.getString("title")
            val note = json.getString("note")
            val tags = json.getString("tags")
            require(title.length <= 80 && note.length <= 1000 && tags.length <= 100)
            return Bookmark(key, title, note, tags, System.currentTimeMillis())
        }
    }
}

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
