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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import timber.log.Timber

enum class TelegramChatKind {
    CHANNEL,
    GROUP,
    SAVED_MESSAGES,
    PRIVATE
}

data class TelegramChatSummary(
    val chatId: Long,
    val title: String,
    val username: String? = null,
    val kind: TelegramChatKind = TelegramChatKind.PRIVATE,
    val isArchived: Boolean = false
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

    fun acquireSessionLease() = clientManager.acquireLease()

    fun releaseSessionLease() = clientManager.releaseLease()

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
        clientManager.acquireLease()
        try {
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
        } finally {
            clientManager.releaseLease()
        }
    }

    /**
     * Loads the user's FULL Telegram chat & channel list from servers (Main + Archived + Saved Messages).
     * Calls `TdApi.LoadChats` in a loop until TDLib reaches the end (404) so channels further down
     * the list or inside Archived are never omitted.
     */
    suspend fun loadAvailableChats(maxMain: Int = 2000, maxArchive: Int = 1000): List<TelegramChatSummary> =
        withContext(Dispatchers.IO) {
            clientManager.acquireLease()
            try {
                if (!awaitReady(18_000L)) return@withContext emptyList()
                val myUserId = runCatching {
                    clientManager.sendRequest<TdApi.User>(TdApi.GetMe()).id
                }.getOrNull()

                // Page through server chat lists so TDLib populates ALL chats (not just top ~20 cached).
                // Stops immediately on 404 when every chat in the list has been fetched.
                loadAllPagesForChatList(TdApi.ChatListMain(), maxBatches = 40, batchSize = 100)
                loadAllPagesForChatList(TdApi.ChatListArchive(), maxBatches = 15, batchSize = 100)

                val mainIds = runCatching {
                    clientManager.sendRequest<TdApi.Chats>(TdApi.GetChats(TdApi.ChatListMain(), maxMain)).chatIds
                }.getOrElse { LongArray(0) }

                val archiveIds = runCatching {
                    clientManager.sendRequest<TdApi.Chats>(TdApi.GetChats(TdApi.ChatListArchive(), maxArchive)).chatIds
                }.getOrElse { LongArray(0) }

                val savedChatId = myUserId?.let { uid ->
                    runCatching {
                        clientManager.sendRequest<TdApi.Chat>(TdApi.CreatePrivateChat(uid, false)).id
                    }.getOrNull()
                }

                // Deduplicate preserving order: Saved Messages -> Main -> Archive.
                val orderedEntries = LinkedHashMap<Long, Boolean>()
                if (savedChatId != null) orderedEntries[savedChatId] = false
                for (id in mainIds) orderedEntries.putIfAbsent(id, false)
                for (id in archiveIds) orderedEntries.putIfAbsent(id, true)

                resolveChatSummaries(orderedEntries.entries.toList(), myUserId)
            } catch (e: Exception) {
                Timber.w(e, "TelegramRepository: Failed to load full chat list")
                emptyList()
            } finally {
                clientManager.releaseLease()
            }
        }

    private suspend fun loadAllPagesForChatList(
        chatList: TdApi.ChatList,
        maxBatches: Int,
        batchSize: Int
    ) {
        repeat(maxBatches) {
            try {
                clientManager.sendRequest<TdApi.Ok>(TdApi.LoadChats(chatList, batchSize))
            } catch (e: TdlibRequestException) {
                // 404 is TDLib's normal "all chats in this list have been loaded" signal.
                if (e.code == 404) return
                Timber.d("LoadChats stopped with code %d: %s", e.code, e.message)
                return
            } catch (_: Exception) {
                return
            }
        }
    }

    /**
     * Searches ALL Telegram chats — local cache, joined private/public channels on Telegram's
     * servers (`SearchChatsOnServer`), and global public channels (`SearchPublicChats` + exact `@username`).
     */
    suspend fun searchAllChats(rawQuery: String): List<TelegramChatSummary> = withContext(Dispatchers.IO) {
        val trimmed = rawQuery.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        clientManager.acquireLease()
        try {
            if (!awaitReady(15_000L)) return@withContext emptyList()
            val myUserId = runCatching {
                clientManager.sendRequest<TdApi.User>(TdApi.GetMe()).id
            }.getOrNull()

            val cleanHandle = extractUsernameOrNull(trimmed)
            val ids = LinkedHashMap<Long, Boolean>()

            coroutineScope {
                val localSearch = async {
                    runCatching {
                        clientManager.sendRequest<TdApi.Chats>(TdApi.SearchChats(trimmed, 100)).chatIds
                    }.getOrElse { LongArray(0) }
                }
                val serverSearch = async {
                    runCatching {
                        clientManager.sendRequest<TdApi.Chats>(TdApi.SearchChatsOnServer(trimmed, 100)).chatIds
                    }.getOrElse { LongArray(0) }
                }
                val publicSearch = async {
                    runCatching {
                        clientManager.sendRequest<TdApi.Chats>(TdApi.SearchPublicChats(cleanHandle ?: trimmed)).chatIds
                    }.getOrElse { LongArray(0) }
                }
                val exactPublic = async {
                    cleanHandle?.let { handle ->
                        runCatching {
                            clientManager.sendRequest<TdApi.Chat>(TdApi.SearchPublicChat(handle)).id
                        }.getOrNull()
                    }
                }

                exactPublic.await()?.let { ids[it] = false }
                for (id in localSearch.await()) ids.putIfAbsent(id, false)
                for (id in serverSearch.await()) ids.putIfAbsent(id, false)
                for (id in publicSearch.await()) ids.putIfAbsent(id, false)
            }

            resolveChatSummaries(ids.entries.toList(), myUserId)
        } finally {
            clientManager.releaseLease()
        }
    }

    private suspend fun resolveChatSummaries(
        entries: List<Map.Entry<Long, Boolean>>,
        myUserId: Long?
    ): List<TelegramChatSummary> = coroutineScope {
        val gate = Semaphore(16)
        entries.map { (chatId, isArchived) ->
            async {
                gate.withPermit {
                    runCatching {
                        val chat = clientManager.sendRequest<TdApi.Chat>(TdApi.GetChat(chatId))
                        var kind = TelegramChatKind.PRIVATE
                        var username: String? = null
                        when (val type = chat.type) {
                            is TdApi.ChatTypeSupergroup -> {
                                kind = if (type.isChannel) TelegramChatKind.CHANNEL else TelegramChatKind.GROUP
                                username = runCatching {
                                    clientManager.sendRequest<TdApi.Supergroup>(
                                        TdApi.GetSupergroup(type.supergroupId)
                                    ).usernames?.activeUsernames?.firstOrNull()
                                }.getOrNull()
                            }
                            is TdApi.ChatTypeBasicGroup -> {
                                kind = TelegramChatKind.GROUP
                            }
                            is TdApi.ChatTypePrivate -> {
                                kind = if (myUserId != null && type.userId == myUserId) {
                                    TelegramChatKind.SAVED_MESSAGES
                                } else {
                                    TelegramChatKind.PRIVATE
                                }
                            }
                            else -> Unit
                        }
                        val title = when {
                            kind == TelegramChatKind.SAVED_MESSAGES -> "Saved Messages"
                            chat.title.isNotBlank() -> chat.title
                            username != null -> "@$username"
                            else -> "Chat $chatId"
                        }
                        TelegramChatSummary(
                            chatId = chat.id,
                            title = title,
                            username = username,
                            kind = kind,
                            isArchived = isArchived
                        )
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun extractUsernameOrNull(raw: String): String? {
        val candidate = raw.trim()
            .removePrefix("https://t.me/")
            .removePrefix("http://t.me/")
            .removePrefix("t.me/")
            .removePrefix("@")
            .substringBefore('/')
            .substringBefore('?')
            .trim()
        return candidate.takeIf { it.length >= 3 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' } }
    }

    suspend fun addAndSyncChannel(
        chat: TelegramChatSummary,
        onProgress: (Int) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        clientManager.acquireLease()
        try {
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
                syncChannelInternal(chat.chatId, chat.title, chat.username, onProgress)
            }
        } finally {
            clientManager.releaseLease()
        }
    }

    suspend fun syncChannel(
        chatId: Long,
        onProgress: (Int) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        clientManager.acquireLease()
        try {
            runCatching {
                if (!awaitReady(15_000L)) error("Telegram is not connected")
                val existing = telegramDao.getAllChannelsList().firstOrNull { it.chatId == chatId }
                val title = existing?.title ?: runCatching {
                    clientManager.sendRequest<TdApi.Chat>(TdApi.GetChat(chatId)).title
                }.getOrDefault("Telegram Channel")
                syncChannelInternal(chatId, title, existing?.username, onProgress)
            }
        } finally {
            clientManager.releaseLease()
        }
    }

    suspend fun syncAllChannels(onProgress: (Int) -> Unit = {}): Result<Int> = withContext(Dispatchers.IO) {
        clientManager.acquireLease()
        try {
            runCatching {
                if (!awaitReady(15_000L)) error("Telegram is not connected")
                val channels = telegramDao.getAllChannelsList()
                var total = 0
                for (ch in channels) {
                    total += syncChannelInternal(ch.chatId, ch.title, ch.username) { found ->
                        onProgress(total + found)
                    }
                }
                total
            }
        } finally {
            clientManager.releaseLease()
        }
    }

    suspend fun removeChannel(chatId: Long) = withContext(Dispatchers.IO) {
        telegramDao.deleteSongsByChannel(chatId)
        telegramDao.deleteChannel(chatId)
        uriResolutionCache.clear()
        syncUnifiedLibrary()
    }

    /**
     * Scans standard Audio messages, audio Documents (`.mp3`, `.flac`, `.m4a`, `.opus`, etc.), AND
     * Voice Notes so channels posting recitations/lectures as files or voice messages sync completely.
     */
    private suspend fun syncChannelInternal(
        chatId: Long,
        title: String,
        username: String?,
        onProgress: (Int) -> Unit = {}
    ): Int {
        runCatching { clientManager.sendRequest<TdApi.Ok>(TdApi.OpenChat(chatId)) }
        val byMessageId = LinkedHashMap<Long, TelegramSongEntity>()

        val filters = listOf<TdApi.SearchMessagesFilter>(
            TdApi.SearchMessagesFilterAudio(),
            TdApi.SearchMessagesFilterDocument(),
            TdApi.SearchMessagesFilterVoiceNote()
        )

        for (filter in filters) {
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
                    this.filter = filter
                }
                val response = runCatching {
                    clientManager.sendRequest<TdApi.FoundChatMessages>(request)
                }.getOrNull() ?: break
                if (response.messages.isEmpty()) break

                for (msg in response.messages) {
                    if (msg.id !in byMessageId) {
                        mapMessageToEntity(msg, channelTitle = title)?.let { entity ->
                            byMessageId[msg.id] = entity
                        }
                    }
                }
                onProgress(byMessageId.size)
                nextFromMessageId = response.nextFromMessageId
                if (nextFromMessageId == 0L) break
            }
        }

        val fetched = byMessageId.values.toList()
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
                val captionLine = content.caption?.text?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
                val title = audio.title.takeIf { it.isNotBlank() }
                    ?: audio.fileName.substringBeforeLast('.').takeIf { it.isNotBlank() }
                    ?: captionLine?.take(90)
                    ?: "Telegram Audio"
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
            is TdApi.MessageVoiceNote -> {
                val vn = content.voiceNote
                val captionLine = content.caption?.text?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
                val title = captionLine?.take(90) ?: "$channelTitle · Voice ${message.id % 10000}"
                TelegramSongEntity(
                    id = "${message.chatId}_${message.id}",
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = vn.voice.id,
                    title = title,
                    artist = channelTitle.ifBlank { "Telegram" },
                    album = channelTitle.ifBlank { "Telegram Cloud" },
                    duration = vn.duration * 1000L,
                    fileSize = vn.voice.size,
                    mimeType = vn.mimeType.takeIf { it.isNotBlank() } ?: "audio/ogg",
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

        clientManager.acquireLease()
        try {
            if (!awaitReady(15_000L)) return@withContext null
            val message = getMessage(chatId, messageId)
            val resolved = when (val content = message?.content) {
                is TdApi.MessageAudio -> content.audio.audio.id to content.audio.audio.size
                is TdApi.MessageDocument -> content.document.document.id to content.document.document.size
                is TdApi.MessageVoiceNote -> content.voiceNote.voice.id to content.voiceNote.voice.size
                else -> telegramDao.getSongByMessage(chatId, messageId)?.let { it.fileId to it.fileSize }
            }
            if (resolved != null && resolved.first > 0) {
                uriResolutionCache[uriString] = resolved
                telegramDao.updateFileId(chatId, messageId, resolved.first)
            }
            resolved
        } finally {
            clientManager.releaseLease()
        }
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
        clientManager.acquireLease()
        try {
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
        } finally {
            clientManager.releaseLease()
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
        const val MAX_SYNC_PAGES = 80
        const val TELEGRAM_SONG_ID_OFFSET = 4_000_000_000_000L
        const val TELEGRAM_ALBUM_ID_OFFSET = 5_000_000_000_000L
        const val TELEGRAM_PARENT_DIRECTORY = "/Cloud/Telegram"
        val AUDIO_EXTENSIONS = listOf(
            ".mp3", ".flac", ".wav", ".m4a", ".ogg", ".oga", ".opus",
            ".aac", ".alac", ".aiff", ".wma", ".amr", ".mka", ".weba"
        )
    }
}
