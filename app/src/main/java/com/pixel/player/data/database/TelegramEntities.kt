package com.pixel.player.data.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "telegram_channels")
data class TelegramChannelEntity(
    @PrimaryKey @ColumnInfo(name = "chat_id") val chatId: Long,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "username") val username: String? = null,
    @ColumnInfo(name = "song_count") val songCount: Int = 0,
    @ColumnInfo(name = "last_sync_time") val lastSyncTime: Long = 0L,
    @ColumnInfo(name = "photo_path") val photoPath: String? = null
)

@Entity(
    tableName = "telegram_songs",
    indices = [
        Index(value = ["chat_id"]),
        Index(value = ["file_id"])
    ]
)
data class TelegramSongEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "chat_id") val chatId: Long,
    @ColumnInfo(name = "message_id") val messageId: Long,
    @ColumnInfo(name = "file_id") val fileId: Int,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "duration") val duration: Long,
    @ColumnInfo(name = "file_size") val fileSize: Long = 0L,
    @ColumnInfo(name = "mime_type") val mimeType: String? = null,
    @ColumnInfo(name = "date_added") val dateAdded: Long = 0L
)

@Dao
interface TelegramDao {
    @Query("SELECT * FROM telegram_channels ORDER BY last_sync_time DESC, title ASC")
    fun getAllChannels(): Flow<List<TelegramChannelEntity>>

    @Query("SELECT * FROM telegram_channels ORDER BY last_sync_time DESC, title ASC")
    suspend fun getAllChannelsList(): List<TelegramChannelEntity>

    @Query("SELECT COUNT(*) FROM telegram_channels")
    fun getChannelCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannel(channel: TelegramChannelEntity)

    @Query("DELETE FROM telegram_channels WHERE chat_id = :chatId")
    suspend fun deleteChannel(chatId: Long)

    @Query("SELECT * FROM telegram_songs ORDER BY date_added DESC")
    fun getAllSongs(): Flow<List<TelegramSongEntity>>

    @Query("SELECT * FROM telegram_songs ORDER BY date_added DESC")
    suspend fun getAllSongsList(): List<TelegramSongEntity>

    @Query("SELECT COUNT(*) FROM telegram_songs")
    fun getSongCount(): Flow<Int>

    @Query("SELECT * FROM telegram_songs WHERE chat_id = :chatId AND message_id = :messageId LIMIT 1")
    suspend fun getSongByMessage(chatId: Long, messageId: Long): TelegramSongEntity?

    @Query("SELECT * FROM telegram_songs WHERE file_id = :fileId LIMIT 1")
    suspend fun getSongByFileId(fileId: Int): TelegramSongEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<TelegramSongEntity>)

    @Query("UPDATE telegram_songs SET file_id = :newFileId WHERE chat_id = :chatId AND message_id = :messageId")
    suspend fun updateFileId(chatId: Long, messageId: Long, newFileId: Int)

    @Query("DELETE FROM telegram_songs WHERE chat_id = :chatId")
    suspend fun deleteSongsByChannel(chatId: Long)

    @Query("DELETE FROM telegram_songs")
    suspend fun clearAllSongs()

    @Query("DELETE FROM telegram_channels")
    suspend fun clearAllChannels()
}
