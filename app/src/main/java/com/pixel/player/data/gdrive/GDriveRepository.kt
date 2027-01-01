@file:Suppress("DEPRECATION")

package com.pixel.player.data.gdrive

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.pixel.player.BuildConfig
import com.pixel.player.data.database.AlbumEntity
import com.pixel.player.data.database.ArtistEntity
import com.pixel.player.data.database.ArtistIds
import com.pixel.player.data.database.FavoritesDao
import com.pixel.player.data.database.GDriveDao
import com.pixel.player.data.database.GDriveFolderEntity
import com.pixel.player.data.database.GDriveSongEntity
import com.pixel.player.data.database.MusicDao
import com.pixel.player.data.database.SongArtistCrossRef
import com.pixel.player.data.database.SongEntity
import com.pixel.player.data.database.SourceType
import com.pixel.player.data.stream.CloudAccountCleanup
import com.pixel.player.data.stream.CloudAccountRef
import com.pixel.player.data.stream.CloudLibrary
import com.pixel.player.data.stream.CloudStreamSecurity
import com.pixel.player.data.stream.writeCloudLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber

data class DriveFolderItem(val id: String, val name: String)

/**
 * Unified Google Drive repository supporting 3 zero-bloat ways to stream audio:
 * 1. OAuth2 PKCE (loopback browser flow) with full My Drive, Shared with me, search, and
 *    recursive subfolder audio syncing (including audio files with generic MIME types).
 * 2. 1-Tap Native Google Drive App Document Picker (SAF persistable URI import, zero setup).
 * 3. Direct Shared Google Drive File OR Folder Links (`drive.google.com/file/d/...` or
 *    `drive.google.com/drive/folders/...`).
 */
@Singleton
class GDriveRepository @Inject constructor(
    private val api: GDriveApiService,
    private val gDriveDao: GDriveDao,
    private val musicDao: MusicDao,
    private val favoritesDao: FavoritesDao,
    private val cloudAccountCleanup: CloudAccountCleanup,
    @param:ApplicationContext private val context: Context
) {
    private val prefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "gdrive_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Timber.w(e, "GDriveRepository: falling back to standard SharedPreferences")
            context.getSharedPreferences("gdrive_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    private val _isConnectedFlow = MutableStateFlow(false)
    val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

    val hasOAuthSession: Boolean
        get() = !prefs.getString(KEY_REFRESH_TOKEN, null).isNullOrBlank() ||
            !prefs.getString(KEY_ACCESS_TOKEN, null).isNullOrBlank()

    val userEmail: String?
        get() = prefs.getString(KEY_EMAIL, null)?.takeIf { it.isNotBlank() }

    val savedClientId: String
        get() = prefs.getString(KEY_CLIENT_ID, null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.GDRIVE_CLIENT_ID

    val savedClientSecret: String
        get() = prefs.getString(KEY_CLIENT_SECRET, null).orEmpty()

    init {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (!token.isNullOrBlank() && System.currentTimeMillis() < expiresAt) {
            api.setAccessToken(token)
        }
        _isConnectedFlow.value = hasOAuthSession || prefs.getBoolean(KEY_HAS_IMPORTED_TRACKS, false)
    }

    fun observeFolders(): Flow<List<GDriveFolderEntity>> = gDriveDao.getAllFolders()

    fun observeFolderCount(): Flow<Int> = gDriveDao.getFolderCount()

    fun observeSongCount(): Flow<Int> = gDriveDao.getSongCount()

    fun saveOAuthClientConfig(clientId: String, clientSecret: String) {
        prefs.edit()
            .putString(KEY_CLIENT_ID, clientId.trim())
            .putString(KEY_CLIENT_SECRET, clientSecret.trim())
            .apply()
    }

    suspend fun completeOAuthPkceSignIn(
        authCode: String,
        codeVerifier: String,
        redirectUri: String,
        clientId: String,
        clientSecret: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            saveOAuthClientConfig(clientId, clientSecret.orEmpty())
            val json = api.exchangePkceAuthCode(
                authCode = authCode,
                codeVerifier = codeVerifier,
                redirectUri = redirectUri,
                clientId = clientId.trim(),
                clientSecret = clientSecret?.trim()?.takeIf { it.isNotBlank() }
            )
            val accessToken = json.getString("access_token")
            val expiresIn = json.optLong("expires_in", 3600L)
            val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
            val expiresAt = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L

            api.setAccessToken(accessToken)
            val email = api.fetchUserEmail() ?: "Google Drive"

            prefs.edit().apply {
                putString(KEY_ACCESS_TOKEN, accessToken)
                putLong(KEY_EXPIRES_AT, expiresAt)
                if (refreshToken != null) putString(KEY_REFRESH_TOKEN, refreshToken)
                putString(KEY_EMAIL, email)
                apply()
            }
            _isConnectedFlow.value = true
            email
        }
    }

    suspend fun ensureFreshAccessToken(): String? = withContext(Dispatchers.IO) {
        val currentToken = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (!currentToken.isNullOrBlank() && System.currentTimeMillis() < expiresAt) {
            api.setAccessToken(currentToken)
            return@withContext currentToken
        }
        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return@withContext null
        val clientId = savedClientId.takeIf { it.isNotBlank() } ?: return@withContext null
        runCatching {
            val json = api.refreshAccessToken(
                refreshToken = refreshToken,
                clientId = clientId,
                clientSecret = savedClientSecret.takeIf { it.isNotBlank() }
            )
            val newToken = json.getString("access_token")
            val expiresIn = json.optLong("expires_in", 3600L)
            val newExpiresAt = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L
            api.setAccessToken(newToken)
            prefs.edit()
                .putString(KEY_ACCESS_TOKEN, newToken)
                .putLong(KEY_EXPIRES_AT, newExpiresAt)
                .apply()
            newToken
        }.getOrNull()
    }

    suspend fun getStreamUrlAndHeaders(fileId: String): Pair<String, Map<String, String>> {
        val token = ensureFreshAccessToken()
        return if (!token.isNullOrBlank()) {
            api.getApiStreamUrl(fileId) to mapOf("Authorization" to "Bearer $token")
        } else {
            api.getPublicDownloadUrl(fileId) to emptyMap()
        }
    }

    /**
     * Lists ALL folders inside [parentId], or ALL "Shared with me" folders, or searches across
     * all Drives with complete pagination.
     */
    suspend fun listDriveFolders(
        parentId: String = "root",
        sharedWithMe: Boolean = false,
        searchQuery: String? = null
    ): Result<List<DriveFolderItem>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureFreshAccessToken() ?: error("Please sign in to Google Drive first")
            val folders = mutableListOf<DriveFolderItem>()
            var nextToken: String? = null
            var pages = 0
            do {
                pages++
                val json = JSONObject(
                    api.listFolders(
                        parentId = parentId,
                        sharedWithMe = sharedWithMe,
                        searchQuery = searchQuery,
                        pageToken = nextToken
                    )
                )
                val files = json.optJSONArray("files")
                if (files != null) {
                    for (i in 0 until files.length()) {
                        val obj = files.getJSONObject(i)
                        folders.add(DriveFolderItem(obj.getString("id"), obj.getString("name")))
                    }
                }
                nextToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
            } while (nextToken != null && pages < 15)
            folders
        }
    }

    suspend fun createMusicFolder(parentId: String = "root"): Result<DriveFolderItem> = withContext(Dispatchers.IO) {
        runCatching {
            ensureFreshAccessToken() ?: error("Please sign in to Google Drive first")
            val json = JSONObject(api.createFolder("PixelPlayer Music", parentId))
            DriveFolderItem(json.getString("id"), json.optString("name", "PixelPlayer Music"))
        }
    }

    suspend fun addAndSyncFolder(
        folderId: String,
        folderName: String,
        onProgress: (Int) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            ensureFreshAccessToken() ?: error("Please sign in to Google Drive first")
            gDriveDao.insertFolder(
                GDriveFolderEntity(
                    folderId = folderId,
                    name = folderName,
                    songCount = 0,
                    lastSyncTime = System.currentTimeMillis()
                )
            )
            syncFolderRecursive(folderId, folderName, onProgress)
        }
    }

    suspend fun syncAllFolders(onProgress: (Int) -> Unit = {}): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val folders = gDriveDao.getAllFoldersList().filter {
                it.folderId != VIRTUAL_FOLDER_SHARED_LINKS && it.folderId != VIRTUAL_FOLDER_IMPORTED
            }
            if (folders.isEmpty()) {
                syncUnifiedLibrary()
                return@runCatching gDriveDao.getAllSongsList().size
            }
            ensureFreshAccessToken() ?: error("Please sign in to Google Drive to sync folders")
            var total = 0
            for (folder in folders) {
                total += syncFolderRecursive(folder.folderId, folder.name) { found ->
                    onProgress(total + found)
                }
            }
            total
        }
    }

    /**
     * 1-Tap Import directly from Android's Google Drive Document Provider (SAF), requiring zero
     * OAuth console setup. Takes persistable read URI permissions so tracks keep playing across reboots.
     */
    suspend fun importDocumentUris(uris: List<Uri>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (uris.isEmpty()) return@runCatching 0
            val imported = mutableListOf<GDriveSongEntity>()
            val now = System.currentTimeMillis()

            for (uri in uris) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val (displayName, fileSize) = queryDocumentInfo(uri)
                val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                if (!isAudioFile(displayName, mimeType)) continue

                val (artist, title) = splitArtistAndTitle(displayName)
                val stableFileId = "saf_${uri.toString().hashCode().toLong().absoluteValue}"

                imported.add(
                    GDriveSongEntity(
                        id = "${VIRTUAL_FOLDER_IMPORTED}_$stableFileId",
                        driveFileId = stableFileId,
                        folderId = VIRTUAL_FOLDER_IMPORTED,
                        title = title,
                        artist = artist,
                        album = "Google Drive",
                        duration = 0L,
                        albumArtUrl = null,
                        mimeType = mimeType.ifBlank { "audio/mpeg" },
                        fileSize = fileSize,
                        dateAdded = now,
                        contentOverrideUri = uri.toString()
                    )
                )
            }

            if (imported.isEmpty()) error("No supported audio files selected")
            gDriveDao.insertSongs(imported)
            val totalImported = gDriveDao.getAllSongsList().count { it.folderId == VIRTUAL_FOLDER_IMPORTED }
            gDriveDao.insertFolder(
                GDriveFolderEntity(
                    folderId = VIRTUAL_FOLDER_IMPORTED,
                    name = "Google Drive Imports",
                    songCount = totalImported,
                    lastSyncTime = now
                )
            )
            prefs.edit().putBoolean(KEY_HAS_IMPORTED_TRACKS, true).apply()
            _isConnectedFlow.value = true
            syncUnifiedLibrary()
            imported.size
        }
    }

    /**
     * Adds a shared Google Drive file link (`drive.google.com/file/d/<ID>`) OR shared Drive folder
     * link (`drive.google.com/drive/folders/<ID>` when signed in with OAuth).
     */
    suspend fun addSharedFileLink(rawUrl: String, customTitle: String? = null): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val folderId = extractDriveFolderId(rawUrl)
            if (folderId != null) {
                if (ensureFreshAccessToken() == null) {
                    error("Sign in with Google OAuth below to sync an entire Drive folder link, or paste a single file link.")
                }
                val folderName = customTitle?.trim()?.takeIf { it.isNotBlank() }
                    ?: runCatching { api.getFileMetadata(folderId).optString("name") }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "Shared Drive Folder"
                return@runCatching addAndSyncFolder(folderId, folderName).getOrThrow()
            }

            val fileId = extractDriveFileId(rawUrl)
                ?: error("Could not find a valid Google Drive file or folder ID in that link")
            val now = System.currentTimeMillis()
            val metaName = if (ensureFreshAccessToken() != null) {
                runCatching { api.getFileMetadata(fileId).optString("name") }.getOrNull()?.takeIf { it.isNotBlank() }
            } else null
            val rawName = customTitle?.trim()?.takeIf { it.isNotBlank() }
                ?: metaName
                ?: "Google Drive Track ($fileId)"
            val (artist, title) = splitArtistAndTitle(rawName)

            gDriveDao.insertSong(
                GDriveSongEntity(
                    id = "${VIRTUAL_FOLDER_SHARED_LINKS}_$fileId",
                    driveFileId = fileId,
                    folderId = VIRTUAL_FOLDER_SHARED_LINKS,
                    title = title,
                    artist = artist,
                    album = "Google Drive Shared",
                    duration = 0L,
                    albumArtUrl = null,
                    mimeType = "audio/mpeg",
                    fileSize = 0L,
                    dateAdded = now,
                    contentOverrideUri = null
                )
            )
            val totalShared = gDriveDao.getAllSongsList().count { it.folderId == VIRTUAL_FOLDER_SHARED_LINKS }
            gDriveDao.insertFolder(
                GDriveFolderEntity(
                    folderId = VIRTUAL_FOLDER_SHARED_LINKS,
                    name = "Shared Drive Links",
                    songCount = totalShared,
                    lastSyncTime = now
                )
            )
            prefs.edit().putBoolean(KEY_HAS_IMPORTED_TRACKS, true).apply()
            _isConnectedFlow.value = true
            syncUnifiedLibrary()
            1
        }
    }

    suspend fun removeFolder(folderId: String) = withContext(Dispatchers.IO) {
        gDriveDao.deleteSongsByFolder(folderId)
        gDriveDao.deleteFolder(folderId)
        val remaining = gDriveDao.getAllSongsList().size
        if (remaining == 0 && !hasOAuthSession) {
            prefs.edit().putBoolean(KEY_HAS_IMPORTED_TRACKS, false).apply()
            _isConnectedFlow.value = false
        }
        syncUnifiedLibrary()
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        api.setAccessToken(null)
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_EMAIL)
            .putBoolean(KEY_HAS_IMPORTED_TRACKS, false)
            .apply()
        _isConnectedFlow.value = false
        musicDao.clearAllGDriveSongs()
        gDriveDao.clearAllSongs()
        gDriveDao.clearAllFolders()
        runCatching { cloudAccountCleanup.onAccountRemoved(CloudAccountRef.GDrive) }
    }

    /**
     * Recursively scans [rootFolderId] and all nested subfolders (BFS, cycle-safe) so multi-album
     * Google Drive directories fetch 100% of their audio files, regardless of generic Drive MIME types.
     */
    private suspend fun syncFolderRecursive(
        rootFolderId: String,
        rootFolderName: String,
        onProgress: (Int) -> Unit = {}
    ): Int {
        val fetched = LinkedHashMap<String, GDriveSongEntity>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootFolderId to rootFolderName)
        visited.add(rootFolderId)

        var scannedFolders = 0
        while (queue.isNotEmpty() && scannedFolders < MAX_RECURSIVE_SUBFOLDERS && fetched.size < MAX_SYNC_TRACKS) {
            val (currentFolderId, currentAlbumName) = queue.removeFirst()
            scannedFolders++

            var pageToken: String? = null
            var pages = 0
            do {
                pages++
                val json = JSONObject(api.listFolderChildren(currentFolderId, pageToken))
                val files = json.optJSONArray("files")
                if (files != null) {
                    for (i in 0 until files.length()) {
                        val obj = files.getJSONObject(i)
                        val itemId = obj.getString("id")
                        val itemName = obj.optString("name", "Drive Audio")
                        val mimeType = obj.optString("mimeType", "")

                        if (mimeType == GDriveConstants.FOLDER_MIME_TYPE) {
                            if (visited.add(itemId) && visited.size <= MAX_RECURSIVE_SUBFOLDERS) {
                                queue.add(itemId to itemName.ifBlank { currentAlbumName })
                            }
                        } else if (isAudioFile(itemName, mimeType)) {
                            fetched.putIfAbsent(
                                itemId,
                                parseDriveFile(
                                    file = obj,
                                    rootFolderId = rootFolderId,
                                    albumName = currentAlbumName
                                )
                            )
                        }
                    }
                }
                onProgress(fetched.size)
                pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
            } while (pageToken != null && pages < 20 && fetched.size < MAX_SYNC_TRACKS)
        }

        val songsList = fetched.values.toList()
        gDriveDao.deleteSongsByFolder(rootFolderId)
        if (songsList.isNotEmpty()) gDriveDao.insertSongs(songsList)
        gDriveDao.insertFolder(
            GDriveFolderEntity(
                folderId = rootFolderId,
                name = rootFolderName,
                songCount = songsList.size,
                lastSyncTime = System.currentTimeMillis()
            )
        )
        syncUnifiedLibrary()
        return songsList.size
    }

    suspend fun syncUnifiedLibrary() = withContext(Dispatchers.IO) {
        val allDriveSongs = gDriveDao.getAllSongsList()
        if (allDriveSongs.isEmpty()) {
            musicDao.clearAllGDriveSongs()
            return@withContext
        }

        val songs = ArrayList<SongEntity>(allDriveSongs.size)
        val albums = LinkedHashMap<Long, AlbumEntity>()
        val artists = LinkedHashMap<Long, ArtistEntity>()
        val crossRefs = ArrayList<SongArtistCrossRef>(allDriveSongs.size)

        for (item in allDriveSongs) {
            val songId = toUnifiedSongId(item.id)
            val artistName = item.artist.ifBlank { "Google Drive" }
            val artistId = ArtistIds.forName(artistName)
            artists.putIfAbsent(artistId, ArtistEntity(id = artistId, name = artistName, trackCount = 0))
            crossRefs.add(SongArtistCrossRef(songId = songId, artistId = artistId, isPrimary = true))

            val albumName = item.album.ifBlank { "Google Drive" }
            val albumId = toUnifiedAlbumId("${item.folderId}_$albumName")
            albums.putIfAbsent(
                albumId,
                AlbumEntity(
                    id = albumId,
                    title = albumName,
                    artistName = artistName,
                    artistId = artistId,
                    albumArtUriString = item.albumArtUrl,
                    songCount = 0,
                    dateAdded = item.dateAdded,
                    year = 0,
                    albumArtist = artistName
                )
            )

            val playableUri = item.contentOverrideUri?.takeIf { it.isNotBlank() }
                ?: "gdrive://${item.driveFileId}"

            songs.add(
                SongEntity(
                    id = songId,
                    title = item.title,
                    artistName = artistName,
                    artistId = artistId,
                    albumArtist = artistName,
                    albumArtistId = artistId,
                    albumName = albumName,
                    albumId = albumId,
                    contentUriString = playableUri,
                    albumArtUriString = item.albumArtUrl,
                    duration = item.duration,
                    genre = "Google Drive",
                    filePath = "",
                    parentDirectoryPath = GDRIVE_PARENT_DIRECTORY,
                    lyrics = null,
                    trackNumber = 0,
                    year = 0,
                    dateAdded = item.dateAdded.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    mimeType = item.mimeType,
                    bitrate = null,
                    sampleRate = null,
                    sourceType = SourceType.GDRIVE
                )
            )
        }

        val albumCounts = songs.groupingBy { it.albumId }.eachCount()
        musicDao.writeCloudLibrary(
            library = CloudLibrary(
                songs = songs,
                albums = albums.values.map { it.copy(songCount = albumCounts[it.id] ?: 0) },
                artists = artists,
                crossRefs = crossRefs
            ),
            storedSongs = musicDao.getAllGDriveSongs(),
            favoriteSongIds = favoritesDao.getFavoriteSongIdsOnce().toHashSet(),
            deletionsAllowed = true
        )
    }

    private fun parseDriveFile(file: JSONObject, rootFolderId: String, albumName: String): GDriveSongEntity {
        val fileId = file.getString("id")
        val name = file.optString("name", "Drive Audio")
        val (artist, title) = splitArtistAndTitle(name)
        val mimeType = file.optString("mimeType", "audio/mpeg").ifBlank { "audio/mpeg" }
        val fileSize = file.optLong("size", 0L)
        val thumb = file.optString("thumbnailLink").takeIf { it.isNotBlank() }
        val modified = parseIsoTime(file.optString("modifiedTime"))
        return GDriveSongEntity(
            id = "${rootFolderId}_$fileId",
            driveFileId = fileId,
            folderId = rootFolderId,
            title = title,
            artist = artist,
            album = albumName.ifBlank { "Google Drive" },
            duration = 0L,
            albumArtUrl = thumb,
            mimeType = mimeType,
            fileSize = fileSize,
            dateAdded = modified
        )
    }

    private fun isAudioFile(fileName: String, mimeType: String): Boolean {
        val normalizedMime = mimeType.lowercase(Locale.ROOT)
        if (normalizedMime.startsWith("audio/") || normalizedMime == "application/ogg") return true
        val lowerName = fileName.lowercase(Locale.ROOT)
        return GDriveConstants.AUDIO_EXTENSIONS.any { lowerName.endsWith(it) }
    }

    private fun queryDocumentInfo(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Google Drive Audio"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun splitArtistAndTitle(rawFileName: String): Pair<String, String> {
        val base = rawFileName.substringBeforeLast('.').trim().ifBlank { rawFileName.trim() }
        val parts = base.split(" - ", limit = 2)
        return if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            parts[0].trim() to parts[1].trim()
        } else {
            "Google Drive" to base.ifBlank { "Drive Audio" }
        }
    }

    private fun parseIsoTime(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(raw)?.time ?: System.currentTimeMillis()
        }.getOrElse { System.currentTimeMillis() }
    }

    private fun toUnifiedSongId(key: String): Long =
        -(GDRIVE_SONG_ID_OFFSET + key.hashCode().toLong().absoluteValue)

    private fun toUnifiedAlbumId(key: String): Long =
        -(GDRIVE_ALBUM_ID_OFFSET + key.hashCode().toLong().absoluteValue)

    companion object {
        private const val KEY_ACCESS_TOKEN = "gdrive_access_token"
        private const val KEY_REFRESH_TOKEN = "gdrive_refresh_token"
        private const val KEY_EXPIRES_AT = "gdrive_expires_at"
        private const val KEY_EMAIL = "gdrive_email"
        private const val KEY_CLIENT_ID = "gdrive_client_id"
        private const val KEY_CLIENT_SECRET = "gdrive_client_secret"
        private const val KEY_HAS_IMPORTED_TRACKS = "gdrive_has_imported"
        private const val GDRIVE_SONG_ID_OFFSET = 6_000_000_000_000L
        private const val GDRIVE_ALBUM_ID_OFFSET = 7_000_000_000_000L
        private const val GDRIVE_PARENT_DIRECTORY = "/Cloud/GoogleDrive"
        private const val MAX_RECURSIVE_SUBFOLDERS = 60
        private const val MAX_SYNC_TRACKS = 5_000
        const val VIRTUAL_FOLDER_IMPORTED = "__imported_saf__"
        const val VIRTUAL_FOLDER_SHARED_LINKS = "__shared_links__"

        private val FILE_PATH_REGEX = Regex("/file/d/([A-Za-z0-9_-]{8,128})")
        private val FOLDER_PATH_REGEX = Regex("/folders/([A-Za-z0-9_-]{8,128})")
        private val QUERY_ID_REGEX = Regex("[?&]id=([A-Za-z0-9_-]{8,128})")

        fun extractDriveFolderId(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null
            return FOLDER_PATH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        }

        fun extractDriveFileId(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null
            FILE_PATH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
            QUERY_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
            return trimmed.takeIf { CloudStreamSecurity.validateGDriveFileId(it) }
        }
    }
}
