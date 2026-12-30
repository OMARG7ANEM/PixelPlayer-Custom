package com.pixel.player.data.telegram

import android.net.Uri
import com.pixel.player.data.database.AlbumEntity
import com.pixel.player.data.database.ArtistEntity
import com.pixel.player.data.database.ArtistIds
import com.pixel.player.data.database.FavoritesDao
import com.pixel.player.data.database.MusicDao
import com.pixel.player.data.database.SongArtistCrossRef
import com.pixel.player.data.database.SongEntity
import com.pixel.player.data.database.SourceType
import com.pixel.player.data.database.TelegramChannelEntity
import com.pixel.player.data.database.TelegramDao
import com.pixel.player.data.database.TelegramSongEntity
import com.pixel.player.data.stream.CloudAccountCleanup
import com.pixel.player.data.stream.CloudAccountRef
import com.pixel.player.data.stream.CloudLibrary
import com.pixel.player.data.stream.writeCloudLibrary
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import timber.log.Timber

data class TelegramChatSummary(
    val chatId: Long,
    val title: String,
    val username: String? = null
)

@Singleton
class TelegramRepository @Inject constructor(
    private val clientManager: TelegramClientManager,
    private val telegramDao: TelegramDao,
    private val musicDao: MusicDao,
    private val favoritesDao: FavoritesDao,
    private val cloudAccountCleanup: CloudAccountCleanup
) {
    val authorizationState: StateFlow<TdApi.AuthorizationState?> = clientManager.authorizationState
    val isLoggedInFlow: StateFlow<Boolean> = clientManager.isLoggedInFlow
    val authErrors: SharedFlow<TdApi.Error> = clientManager.errors
    val updates = clientManager.updates

    val accountLabel: String?
        get() = clientManager.savedAccountLabel

    private val uriResolutionCache = ConcurrentHashMap<String, Pair<Int, Long>>()

    fun ensureClientStarted(): Boolean = clientManager.ensureInitialized()

    fun isReady(): Boolean = clientManager.isReady()

    suspend fun awaitReady(timeoutMs: Long = 20_000L): Boolean = clientManager.awaitReady(timeoutMs)

    fun observeChannels(): Flow<List<TelegramChannelEntity>> = telegramDao.getAllChannels()

    fun observeChannelCount(): Flow<Int> = telegramDao.getChannelCount()

    fun observeSongCount(): Flow<Int> = telegramDao.getSongCount()

    suspend fun sendPhoneNumberAwait(phoneNumber: String): Result<Unit> = runAuthRequest {
        clientManager.sendRequest<TdApi.Ok>(
            TdApi.SetAuthenticationPhoneNumber(phoneNumber.trim(), TdApi.PhoneNumberAuthenticationSettings())
        )
    }

    suspend fun checkAuthenticationCodeAwait(code: String): Result<Unit> = runAuthRequest {
        clientManager.sendRequest<TdApi.Ok>(TdApi.CheckAuthenticationCode(code.trim()))
    }

    suspend fun checkAuthenticationPasswordAwait(password: String): Result<Unit> = runAuthRequest {
        clientManager.sendRequest<TdApi.Ok>(TdApi.CheckAuthenticationPassword(password))
    }

    private suspend fun runAuthRequest(block: suspend () -> TdApi.Object): Result<Unit> = try {
        withTimeout(AUTH_REQUEST_TIMEOUT_MS) { block() }
        Result.success(Unit)
    } catch (timeout: TimeoutCancellationException) {
        Result.failure(IllegalStateException("Telegram did not respond in time.", timeout))
    } catch (error: Throwable) {
        Result.failure(error)
    }

    suspend fun refreshAccountProfile(): String? = withContext(Dispatchers.IO) {
        if (!awaitReady(12_000L)) return@withContext accountLabel
        runCatching {
            val me = clientManager.sendRequest<TdApi.User>(TdApi.GetMe())
            val fullName = listOf(me.firstName, me.lastName).filter { it.isNotBlank() }.joinToString(" ")
            val handle = me.usernames?.activeUsernames?.firstOrNull()?.let { "@$it" }
            val label = when {
                fullName.isNotBlank() && handle != null -> "$fullName ($handle)"
                fullName.isNotBlank() -> fullName
                handle != null -> handle
                me.phoneNumber.isNotBlank() -> "+${me.phoneNumber}"
                else -> "Telegram"
            }
            clientManager.saveAccountLabel(label)
            label
        }.getOrNull() ?: accountLabel
    }

    suspend fun loadAvailableChats(limit: Int = 60): List<TelegramChatSummary> = withContext(Dispatchers.IO) {
        if (!awaitReady(15_000L)) return@withContext emptyList()
        runCatching {
            val chats = clientManager.sendRequest<TdApi.Chats>(TdApi.GetChats(TdApi.ChatListMain(), limit))
            buildList(chats.chatIds.size) {
                for (id in chats.chatIds) {
                    runCatching {
                        val chat = clientManager.sendRequest<TdApi.Chat>(TdApi.GetChat(id))
                        TelegramChatSummary(chatId = chat.id, title = chat.title.ifBlank { "Chat $id" })
                    }.getOrNull()?.let(::add)
                }
            }
        }.getOrElse {
            Timber.w(it, "TelegramRepository: Failed to load chats")
            emptyList()
        }
    }

    suspend fun searchPublicChat(rawUsername: String): TelegramChatSummary? = withContext(Dispatchers.IO) {
        val clean = rawUsername.trim().removePrefix("@")
            .removePrefix("https://t.me/")
            .removePrefix("http://t.me/")
            .removePrefix("t.me/")
            .substringBefore('/')
            .trim()
        if (clean.isBlank() || !awaitReady(15_000L)) return@withContext null
        runCatching {
            val chat = clientManager.sendRequest<TdApi.Chat>(TdApi.SearchPublicChat(clean))
            TelegramChatSummary(chatId = chat.id, title = chat.title.ifBlank { "@$clean" }, username = clean)
        }.getOrNull()
    }

    suspend fun addAndSyncChannel(chat: TelegramChatSummary): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!awaitReady(15_000L)) error("Telegram is not connected")
            telegramDao.insertChannel(
                TelegramChannelEntity(
                    chatId = chat.chatId,
                    title = chat.title,
                    username = chat.username,
                    songCount = 0,
                    lastSyncTime = System.currentTimeMillis()
                )
            )
            syncChannelInternal(chat.chatId, chat.title, chat.username)
        }
    }

    suspend fun syncChannel(chatId: Long): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!awaitReady(15_000L)) error("Telegram is not connected")
            val existing = telegramDao.getAllChannelsList().firstOrNull { it.chatId == chatId }
            val title = existing?.title ?: runCatching {
                clientManager.sendRequest<TdApi.Chat>(TdApi.GetChat(chatId)).title
            }.getOrDefault("Telegram Channel")
            syncChannelInternal(chatId, title, existing?.username)
        }
    }

    suspend fun syncAllChannels(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!awaitReady(15_000L)) error("Telegram is not connected")
            val channels = telegramDao.getAllChannelsList()
            var total = 0
            for (ch in channels) {
                total += syncChannelInternal(ch.chatId, ch.title, ch.username)
            }
            total
        }
    }

    suspend fun removeChannel(chatId: Long) = withContext(Dispatchers.IO) {
        telegramDao.deleteSongsByChannel(chatId)
        telegramDao.deleteChannel(chatId)
        uriResolutionCache.clear()
        syncUnifiedLibrary()
    }

    private suspend fun syncChannelInternal(chatId: Long, title: String, username: String?): Int {
        runCatching { clientManager.sendRequest<TdApi.Ok>(TdApi.OpenChat(chatId)) }
        val fetched = mutableListOf<TelegramSongEntity>()
        var nextFromMessageId = 0L
        var pages = 0

        while (pages < MAX_SYNC_PAGES) {
            pages++
            val request = TdApi.SearchChatMessages().apply {
                this.chatId = chatId
                this.query = ""
                this.senderId = null
                this.fromMessageId = nextFromMessageId
                this.offset = 0
                this.limit = 100
                this.filter = TdApi.SearchMessagesFilterAudio()
            }
            val response = clientManager.sendRequest<TdApi.FoundChatMessages>(request)
            if (response.messages.isEmpty()) break

            response.messages.forEach { msg ->
                mapMessageToEntity(msg, channelTitle = title)?.let { fetched.add(it) }
            }
            nextFromMessageId = response.nextFromMessageId
            if (nextFromMessageId == 0L) break
        }

        telegramDao.deleteSongsByChannel(chatId)
        if (fetched.isNotEmpty()) {
            telegramDao.insertSongs(fetched)
        }
        telegramDao.insertChannel(
            TelegramChannelEntity(
                chatId = chatId,
                title = title,
                username = username,
                songCount = fetched.size,
                lastSyncTime = System.currentTimeMillis()
            )
        )
        syncUnifiedLibrary()
        return fetched.size
    }

    private fun mapMessageToEntity(message: TdApi.Message, channelTitle: String): TelegramSongEntity? {
        return when (val content = message.content) {
            is TdApi.MessageAudio -> {
                val audio = content.audio
                val title = audio.title.takeIf { it.isNotBlank() }
                    ?: audio.fileName.substringBeforeLast('.').ifBlank { "Telegram Audio" }
                val artist = audio.performer.takeIf { it.isNotBlank() } ?: channelTitle.ifBlank { "Telegram" }
                TelegramSongEntity(
                    id = "${message.chatId}_${message.id}",
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = audio.audio.id,
                    title = title,
                    artist = artist,
                    album = channelTitle.ifBlank { "Telegram Cloud" },
                    duration = audio.duration * 1000L,
                    fileSize = audio.audio.size,
                    mimeType = audio.mimeType.takeIf { it.isNotBlank() } ?: "audio/mpeg",
                    dateAdded = message.date * 1000L
                )
            }
            is TdApi.MessageDocument -> {
                val doc = content.document
                val lower = doc.fileName.lowercase()
                val isAudio = doc.mimeType.startsWith("audio/") ||
                    doc.mimeType == "application/ogg" ||
                    AUDIO_EXTENSIONS.any { lower.endsWith(it) }
                if (!isAudio) return null
                TelegramSongEntity(
                    id = "${message.chatId}_${message.id}",
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = doc.document.id,
                    title = doc.fileName.substringBeforeLast('.').ifBlank { "Telegram Track" },
                    artist = channelTitle.ifBlank { "Telegram" },
                    album = channelTitle.ifBlank { "Telegram Cloud" },
                    duration = 0L,
                    fileSize = doc.document.size,
                    mimeType = doc.mimeType.takeIf { it.isNotBlank() } ?: "audio/mpeg",
                    dateAdded = message.date * 1000L
                )
            }
            else -> null
        }
    }

    suspend fun syncUnifiedLibrary() = withContext(Dispatchers.IO) {
        val allTelegramSongs = telegramDao.getAllSongsList()
        if (allTelegramSongs.isEmpty()) {
            musicDao.clearAllTelegramSongs()
            return@withContext
        }

        val songs = ArrayList<SongEntity>(allTelegramSongs.size)
        val albums = LinkedHashMap<Long, AlbumEntity>()
        val artists = LinkedHashMap<Long, ArtistEntity>()
        val crossRefs = ArrayList<SongArtistCrossRef>(allTelegramSongs.size)

        for (tgSong in allTelegramSongs) {
            val songId = toUnifiedSongId(tgSong.id)
            val artistName = tgSong.artist.ifBlank { "Telegram" }
            val artistId = ArtistIds.forName(artistName)
            artists.putIfAbsent(artistId, ArtistEntity(id = artistId, name = artistName, trackCount = 0))
            crossRefs.add(SongArtistCrossRef(songId = songId, artistId = artistId, isPrimary = true))

            val albumName = tgSong.album.ifBlank { "Telegram Cloud" }
            val albumId = toUnifiedAlbumId(tgSong.chatId)
            val artUri = "telegram_art://${tgSong.chatId}/${tgSong.messageId}"
            albums.putIfAbsent(
                albumId,
                AlbumEntity(
                    id = albumId,
                    title = albumName,
                    artistName = artistName,
                    artistId = artistId,
                    albumArtUriString = artUri,
                    songCount = 0,
                    dateAdded = tgSong.dateAdded,
                    year = 0,
                    albumArtist = artistName
                )
            )

            songs.add(
                SongEntity(
                    id = songId,
                    title = tgSong.title,
                    artistName = artistName,
                    artistId = artistId,
                    albumArtist = artistName,
                    albumArtistId = artistId,
                    albumName = albumName,
                    albumId = albumId,
                    contentUriString = "telegram://${tgSong.chatId}/${tgSong.messageId}",
                    albumArtUriString = artUri,
                    duration = tgSong.duration,
                    genre = "Telegram",
                    filePath = "",
                    parentDirectoryPath = TELEGRAM_PARENT_DIRECTORY,
                    lyrics = null,
                    trackNumber = 0,
                    year = 0,
                    dateAdded = tgSong.dateAdded.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    mimeType = tgSong.mimeType,
                    bitrate = null,
                    sampleRate = null,
                    sourceType = SourceType.TELEGRAM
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
            storedSongs = musicDao.getAllTelegramSongs(),
            favoriteSongIds = favoritesDao.getFavoriteSongIdsOnce().toHashSet(),
            deletionsAllowed = true
        )
    }

    suspend fun resolveTelegramUri(uriString: String): Pair<Int, Long>? = withContext(Dispatchers.IO) {
        uriResolutionCache[uriString]?.let { return@withContext it }
        val uri = Uri.parse(uriString)
        if (uri.scheme != "telegram") return@withContext null
        val chatId = uri.host?.toLongOrNull() ?: return@withContext null
        val messageId = uri.pathSegments.firstOrNull()?.toLongOrNull() ?: return@withContext null

        if (!awaitReady(15_000L)) return@withContext null
        val message = getMessage(chatId, messageId)
        val resolved = when (val content = message?.content) {
            is TdApi.MessageAudio -> content.audio.audio.id to content.audio.audio.size
            is TdApi.MessageDocument -> content.document.document.id to content.document.document.size
            else -> telegramDao.getSongByMessage(chatId, messageId)?.let { it.fileId to it.fileSize }
        }
        if (resolved != null && resolved.first > 0) {
            uriResolutionCache[uriString] = resolved
            telegramDao.updateFileId(chatId, messageId, resolved.first)
        }
        resolved
    }

    suspend fun getMessage(chatId: Long, messageId: Long): TdApi.Message? = runCatching {
        if (!awaitReady(12_000L)) return null
        clientManager.sendRequest<TdApi.Message>(TdApi.GetMessage(chatId, messageId))
    }.getOrNull()

    suspend fun downloadFile(fileId: Int, priority: Int = 16, offset: Long = 0L): TdApi.File? = runCatching {
        clientManager.sendRequest<TdApi.File>(TdApi.DownloadFile(fileId, priority, offset, 0L, false))
    }.getOrNull()

    suspend fun getFile(fileId: Int): TdApi.File? = runCatching {
        clientManager.sendRequest<TdApi.File>(TdApi.GetFile(fileId))
    }.getOrNull()

    suspend fun downloadFileAwait(fileId: Int, priority: Int = 1, timeoutMs: Long = 12_000L): String? {
        val current = getFile(fileId)
        if (current?.local?.isDownloadingCompleted == true &&
            current.local.path.isNotBlank() &&
            File(current.local.path).exists()
        ) {
            return current.local.path
        }
        val started = downloadFile(fileId, priority)
        if (started?.local?.isDownloadingCompleted == true &&
            started.local.path.isNotBlank() &&
            File(started.local.path).exists()
        ) {
            return started.local.path
        }
        return withTimeoutOrNull(timeoutMs) {
            updates.filterIsInstance<TdApi.UpdateFile>()
                .first { it.file.id == fileId && it.file.local.isDownloadingCompleted && it.file.local.path.isNotBlank() }
                .file.local.path
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        uriResolutionCache.clear()
        musicDao.clearAllTelegramSongs()
        telegramDao.clearAllSongs()
        telegramDao.clearAllChannels()
        runCatching { cloudAccountCleanup.onAccountRemoved(CloudAccountRef.Telegram) }
        clientManager.logout()
    }

    private fun toUnifiedSongId(telegramKey: String): Long =
        -(TELEGRAM_SONG_ID_OFFSET + telegramKey.hashCode().toLong().absoluteValue)

    private fun toUnifiedAlbumId(chatId: Long): Long =
        -(TELEGRAM_ALBUM_ID_OFFSET + chatId.absoluteValue)

    private companion object {
        const val AUTH_REQUEST_TIMEOUT_MS = 20_000L
        const val MAX_SYNC_PAGES = 20
        const val TELEGRAM_SONG_ID_OFFSET = 4_000_000_000_000L
        const val TELEGRAM_ALBUM_ID_OFFSET = 5_000_000_000_000L
        const val TELEGRAM_PARENT_DIRECTORY = "/Cloud/Telegram"
        val AUDIO_EXTENSIONS = listOf(".mp3", ".flac", ".wav", ".m4a", ".ogg", ".opus", ".aac", ".alac")
    }
}
