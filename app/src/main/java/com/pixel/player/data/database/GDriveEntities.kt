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

@Entity(tableName = "gdrive_folders")
data class GDriveFolderEntity(
    @PrimaryKey @ColumnInfo(name = "folder_id") val folderId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "song_count") val songCount: Int = 0,
    @ColumnInfo(name = "last_sync_time") val lastSyncTime: Long = 0L
)

@Entity(
    tableName = "gdrive_songs",
    indices = [
        Index(value = ["folder_id"]),
        Index(value = ["drive_file_id"])
    ]
)
data class GDriveSongEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "drive_file_id") val driveFileId: String,
    @ColumnInfo(name = "folder_id") val folderId: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "duration") val duration: Long = 0L,
    @ColumnInfo(name = "album_art_url") val albumArtUrl: String? = null,
    @ColumnInfo(name = "mime_type") val mimeType: String? = null,
    @ColumnInfo(name = "file_size") val fileSize: Long = 0L,
    @ColumnInfo(name = "date_added") val dateAdded: Long = 0L,
    @ColumnInfo(name = "content_override_uri") val contentOverrideUri: String? = null
)

@Dao
interface GDriveDao {
    @Query("SELECT * FROM gdrive_folders ORDER BY last_sync_time DESC, name ASC")
    fun getAllFolders(): Flow<List<GDriveFolderEntity>>

    @Query("SELECT * FROM gdrive_folders ORDER BY last_sync_time DESC, name ASC")
    suspend fun getAllFoldersList(): List<GDriveFolderEntity>

    @Query("SELECT COUNT(*) FROM gdrive_folders")
    fun getFolderCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: GDriveFolderEntity)

    @Query("DELETE FROM gdrive_folders WHERE folder_id = :folderId")
    suspend fun deleteFolder(folderId: String)

    @Query("SELECT * FROM gdrive_songs ORDER BY date_added DESC")
    fun getAllSongs(): Flow<List<GDriveSongEntity>>

    @Query("SELECT * FROM gdrive_songs ORDER BY date_added DESC")
    suspend fun getAllSongsList(): List<GDriveSongEntity>

    @Query("SELECT COUNT(*) FROM gdrive_songs")
    fun getSongCount(): Flow<Int>

    @Query("SELECT * FROM gdrive_songs WHERE drive_file_id = :driveFileId LIMIT 1")
    suspend fun getSongByDriveFileId(driveFileId: String): GDriveSongEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<GDriveSongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: GDriveSongEntity)

    @Query("DELETE FROM gdrive_songs WHERE folder_id = :folderId")
    suspend fun deleteSongsByFolder(folderId: String)

    @Query("DELETE FROM gdrive_songs WHERE id = :id")
    suspend fun deleteSongById(id: String)

    @Query("DELETE FROM gdrive_songs")
    suspend fun clearAllSongs()

    @Query("DELETE FROM gdrive_folders")
    suspend fun clearAllFolders()
}
