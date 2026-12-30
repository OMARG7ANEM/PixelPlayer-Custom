package com.pixel.player.data.database

import android.os.Build
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AlbumArtThemeEntity::class,
        SearchHistoryEntity::class,
        SongEntity::class,
        SongSearchFtsEntity::class,
        AlbumEntity::class,
        ArtistEntity::class,
        TransitionRuleEntity::class,
        SongArtistCrossRef::class,
        SongEngagementEntity::class,
        FavoritesEntity::class,
        LyricsEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        NavidromeSongEntity::class,
        NavidromePlaylistEntity::class,
        JellyfinSongEntity::class,
        JellyfinPlaylistEntity::class,
        ListenBrainzPendingListenEntity::class,
        AudioBookmarkEntity::class,
        OfflineTrackEntity::class,
        PlaybackEventEntity::class,
        RemovedSongEntity::class,
        HiddenArtistEntity::class,
        SongIdMoveEntity::class,
        ExcludedFolderEntity::class,
        LyricsLookupEntity::class,
        TelegramChannelEntity::class,
        TelegramSongEntity::class,
        GDriveFolderEntity::class,
        GDriveSongEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class PixelPlayerDatabase : RoomDatabase() {
    abstract fun albumArtThemeDao(): AlbumArtThemeDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun musicDao(): MusicDao
    abstract fun transitionDao(): TransitionDao
    abstract fun engagementDao(): EngagementDao
    abstract fun favoritesDao(): FavoritesDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun localPlaylistDao(): LocalPlaylistDao
    abstract fun navidromeDao(): NavidromeDao
    abstract fun jellyfinDao(): JellyfinDao
    abstract fun telegramDao(): TelegramDao
    abstract fun gDriveDao(): GDriveDao
    abstract fun listenBrainzDao(): ListenBrainzDao
    abstract fun audioBookmarkDao(): AudioBookmarkDao
    abstract fun offlineTrackDao(): OfflineTrackDao
    abstract fun playbackEventDao(): PlaybackEventDao
    abstract fun localSongDao(): LocalSongDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `telegram_channels` (
                        `chat_id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `username` TEXT,
                        `song_count` INTEGER NOT NULL,
                        `last_sync_time` INTEGER NOT NULL,
                        `photo_path` TEXT,
                        PRIMARY KEY(`chat_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `telegram_songs` (
                        `id` TEXT NOT NULL,
                        `chat_id` INTEGER NOT NULL,
                        `message_id` INTEGER NOT NULL,
                        `file_id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `duration` INTEGER NOT NULL,
                        `file_size` INTEGER NOT NULL,
                        `mime_type` TEXT,
                        `date_added` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_telegram_songs_chat_id` ON `telegram_songs` (`chat_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_telegram_songs_file_id` ON `telegram_songs` (`file_id`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `gdrive_folders` (
                        `folder_id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `song_count` INTEGER NOT NULL,
                        `last_sync_time` INTEGER NOT NULL,
                        PRIMARY KEY(`folder_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `gdrive_songs` (
                        `id` TEXT NOT NULL,
                        `drive_file_id` TEXT NOT NULL,
                        `folder_id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `duration` INTEGER NOT NULL,
                        `album_art_url` TEXT,
                        `mime_type` TEXT,
                        `file_size` INTEGER NOT NULL,
                        `date_added` INTEGER NOT NULL,
                        `content_override_uri` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gdrive_songs_folder_id` ON `gdrive_songs` (`folder_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gdrive_songs_drive_file_id` ON `gdrive_songs` (`drive_file_id`)")
            }
        }
        fun installFavoriteSyncTriggers(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TRIGGER IF EXISTS trg_favorites_insert_sync_song")
            db.execSQL("DROP TRIGGER IF EXISTS trg_favorites_update_sync_song")
            db.execSQL("DROP TRIGGER IF EXISTS trg_favorites_delete_sync_song")

            db.execSQL(
                """
                    CREATE TRIGGER IF NOT EXISTS trg_favorites_insert_sync_song
                    AFTER INSERT ON favorites
                    BEGIN
                        UPDATE songs
                        SET is_favorite = NEW.isFavorite
                        WHERE id = NEW.songId AND is_favorite != NEW.isFavorite;
                    END
                """.trimIndent()
            )

            db.execSQL(
                """
                    CREATE TRIGGER IF NOT EXISTS trg_favorites_update_sync_song
                    AFTER UPDATE ON favorites
                    WHEN OLD.isFavorite IS NOT NEW.isFavorite
                    BEGIN
                        UPDATE songs
                        SET is_favorite = NEW.isFavorite
                        WHERE id = NEW.songId AND is_favorite != NEW.isFavorite;
                    END
                """.trimIndent()
            )

            db.execSQL(
                """
                    CREATE TRIGGER IF NOT EXISTS trg_favorites_delete_sync_song
                    AFTER DELETE ON favorites
                    BEGIN
                        UPDATE songs
                        SET is_favorite = 0
                        WHERE id = OLD.songId AND is_favorite != 0;
                    END
                """.trimIndent()
            )
        }

        private fun createSongsSearchVirtualTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                    CREATE VIRTUAL TABLE IF NOT EXISTS songs_fts
                    USING fts4(
                        title,
                        artist_name,
                        tokenize=unicode61
                    )
                """.trimIndent()
            )
        }

        fun installSongsSearchSyncTriggers(db: SupportSQLiteDatabase) {
            createSongsSearchVirtualTable(db)

            db.execSQL("DROP TRIGGER IF EXISTS trg_songs_fts_insert")
            db.execSQL("DROP TRIGGER IF EXISTS trg_songs_fts_update")
            db.execSQL("DROP TRIGGER IF EXISTS trg_songs_fts_delete")

            db.execSQL(
                """
                    CREATE TRIGGER IF NOT EXISTS trg_songs_fts_insert
                    AFTER INSERT ON songs
                    BEGIN
                        INSERT INTO songs_fts(rowid, title, artist_name)
                        VALUES (NEW.id, NEW.title_folded, NEW.artist_name_folded);
                    END
                """.trimIndent()
            )

            db.execSQL(
                """
                    CREATE TRIGGER IF NOT EXISTS trg_songs_fts_update
                    AFTER UPDATE OF title_folded, artist_name_folded ON songs
                    WHEN OLD.title_folded IS NOT NEW.title_folded
                        OR OLD.artist_name_folded IS NOT NEW.artist_name_folded
                    BEGIN
                        DELETE FROM songs_fts WHERE rowid = OLD.id;
                        INSERT INTO songs_fts(rowid, title, artist_name)
                        VALUES (NEW.id, NEW.title_folded, NEW.artist_name_folded);
                    END
                """.trimIndent()
            )

            db.execSQL(
                """
                    CREATE TRIGGER IF NOT EXISTS trg_songs_fts_delete
                    AFTER DELETE ON songs
                    BEGIN
                        DELETE FROM songs_fts WHERE rowid = OLD.id;
                    END
                """.trimIndent()
            )
        }

        fun createRuntimeArtifactsCallback(): RoomDatabase.Callback {
            return object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    installFavoriteSyncTriggers(db)
                    installSongsSearchSyncTriggers(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    // Tune SQLite for WAL throughput, mmap zero-copy reads, and low fsync stalls.
                    // Using query() rather than execSQL() keeps compatibility with Android SQLite
                    // wrappers that reject row-returning PRAGMAs in execSQL(); a cursor runs its
                    // statement only once it is read, hence moveToFirst(). These reach the
                    // connections that are open now, the writer above all; readers opened later
                    // for parallel queries keep SQLite's defaults.
                    runCatching { db.query("PRAGMA synchronous = NORMAL").use { it.moveToFirst() } }
                    runCatching { db.query("PRAGMA temp_store = MEMORY").use { it.moveToFirst() } }
                    runCatching { db.query("PRAGMA cache_size = -8000").use { it.moveToFirst() } }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        // Runs on every connection, also those opened later. Before Android 13 a
                        // statement that returns a row makes opening those connections fail.
                        runCatching { db.execPerConnectionSQL("PRAGMA mmap_size = 33554432", null) }
                    } else {
                        runCatching { db.query("PRAGMA mmap_size = 33554432").use { it.moveToFirst() } }
                    }
                    runCatching { db.query("PRAGMA busy_timeout = 5000").use { it.moveToFirst() } }
                }
            }
        }
    }
}
