package com.salatiai.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val isUser: Boolean,
    val text: String,
    val metaNote: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_memories")
data class UserMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val value: String,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY id ASC")
    fun observeSession(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT DISTINCT sessionId FROM chat_messages ORDER BY id DESC")
    fun observeSessionIds(): Flow<List<String>>

    @Insert
    suspend fun insert(msg: ChatMessageEntity)

    @Query("UPDATE chat_messages SET sessionId = :newName WHERE sessionId = :oldName")
    suspend fun renameSession(oldName: String, newName: String)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface UserMemoryDao {
    @Query("SELECT * FROM user_memories ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<UserMemoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: UserMemoryEntity)

    @Delete
    suspend fun delete(item: UserMemoryEntity)

    @Query("DELETE FROM user_memories")
    suspend fun clearAll()
}

@Database(entities = [ChatMessageEntity::class, UserMemoryEntity::class], version = 2, exportSchema = false)
abstract class SalatiAiDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun userMemoryDao(): UserMemoryDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `user_memories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `value` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )"""
                )
            }
        }

        @Volatile private var INSTANCE: SalatiAiDatabase? = null
        fun getInstance(context: Context): SalatiAiDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SalatiAiDatabase::class.java,
                    "salati_ai_local.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
