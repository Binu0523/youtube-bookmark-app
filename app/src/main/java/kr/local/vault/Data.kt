package kr.local.vault

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class Video(@PrimaryKey val id:String, val link:String = url(id), val title:String = id,
    val channel:String = "", val folder:Long = 0, val note:String = "",
    val added:Long = System.currentTimeMillis(), val done:Long? = null,
    val pinned:Boolean = false, val rank:Long = added, val hasImage:Boolean = false)

@Entity
data class Folder(@PrimaryKey(autoGenerate=true) val id:Long = 0, val name:String,
    val position:Int, val remind:Boolean = true)

@Entity
data class Prefs(@PrimaryKey val key:Int = 1, val enabled:Boolean = true,
    val days:Int = 7, val minute:Int = 1200, val week:String = "1234567",
    val uncategorized:Boolean = true, val showDone:Boolean = false, val sort:Int = 0)

@Entity(foreignKeys=[ForeignKey(entity=Video::class,parentColumns=["id"],childColumns=["id"],onDelete=ForeignKey.CASCADE)])
class Thumb(@PrimaryKey val id:String, val bytes:ByteArray)

@Dao
abstract class Store {
    @Query("SELECT * FROM Video ORDER BY added DESC, id") abstract fun videos():Flow<List<Video>>
    @Query("SELECT * FROM Folder ORDER BY position,id") abstract fun folders():Flow<List<Folder>>
    @Query("SELECT * FROM Prefs LIMIT 1") abstract fun settings():Flow<Prefs?>
    @Query("SELECT * FROM Video WHERE id=:id") abstract suspend fun find(id:String):Video?
    @Query("SELECT bytes FROM Thumb WHERE id=:id") abstract suspend fun image(id:String):ByteArray?
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun insert(v:Video):Long
    @Insert abstract suspend fun create(f:Folder):Long
    @Upsert abstract suspend fun save(p:Prefs)
    @Upsert abstract suspend fun put(t:Thumb)
    @Update abstract suspend fun update(f:Folder)
    @Update abstract suspend fun update(v:Video)
    @Delete abstract suspend fun delete(v:Video)
    @Delete abstract suspend fun delete(f:Folder)
    @Query("UPDATE Video SET folder=0 WHERE folder=:id") abstract suspend fun detach(id:Long)
    @Query("UPDATE Video SET rank=:rank WHERE id=:id") abstract suspend fun rank(id:String,rank:Long)
    @Transaction open suspend fun remove(f:Folder) { detach(f.id); delete(f) }
    @Transaction open suspend fun reorder(items:List<Video>) {
        items.forEachIndexed { i,v -> rank(v.id,i.toLong()) }
    }
    @Transaction open suspend fun arrange(items:List<Folder>) {
        items.forEachIndexed { i,f -> update(f.copy(position=i)) }
    }
}
@Database(entities=[Video::class,Folder::class,Prefs::class,Thumb::class],version=1,exportSchema=true)
abstract class Vault:RoomDatabase() {
    abstract fun store():Store
    companion object {
        @Volatile private var instance:Vault?=null
        fun get(c:Context):Vault = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext,Vault::class.java,"vault.db")
                .build().also { instance=it }
        }
    }
}
