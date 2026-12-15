package com.magnata.zapguard.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,          // com.whatsapp ou com.whatsapp.w4b
    val contact: String,      // nome do contato (título da notificação)
    val body: String,         // texto capturado
    val postedAt: Long,       // quando chegou
    val deleted: Boolean = false,
    val matchKey: String      // chave pra casar possível apagamento
)

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(m: MessageEntity): Long

    @Query("SELECT * FROM messages ORDER BY postedAt DESC LIMIT 2000")
    fun recent(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE contact LIKE '%' || :q || '%' ORDER BY postedAt DESC LIMIT 2000")
    fun search(q: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE matchKey = :k AND deleted = 0 ORDER BY postedAt DESC LIMIT 1")
    suspend fun lastLive(k: String): MessageEntity?

    @Query("UPDATE messages SET deleted = 1 WHERE id = :id")
    suspend fun markDeleted(id: Long)

    @Query("DELETE FROM messages WHERE postedAt < :cutoff")
    suspend fun purgeOld(cutoff: Long)
}

@Database(entities = [MessageEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile private var inst: AppDatabase? = null
        fun get(c: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(
                c.applicationContext, AppDatabase::class.java, "zapguard.db"
            ).fallbackToDestructiveMigration().build().also { inst = it }
        }
    }
}
