package com.pixel.player.data.telegram

import android.net.Uri
import com.pixel.player.data.stream.CloudDownloadProgressBus
import com.pixel.player.data.stream.CloudStreamSecurity
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.HttpRequestLifecycle
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.util.cio.ChannelWriteException
import io.ktor.utils.io.ClosedByteChannelException
import io.ktor.utils.io.writeFully
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import timber.log.Timber

/**
 * Token-authenticated local Ktor CIO proxy for progressive `telegram://chatId/messageId` streaming.
 *
 * Key reliability guarantees:
 * - Routes carry `(chatId, messageId)` directly so expired Telegram `file_reference`s or hibernated
 *   TDLib sessions refresh cleanly via `GetMessage` on the fly with zero manual retry.
 * - Waits up to 25s via `UpdateFile` events until the first audio bytes land on disk before
 *   sending HTTP headers, eliminating premature 502/504 errors during Media DC negotiation.
 * - Plays already-cached Telegram audio files instantly even while offline.
 */
@Singleton
class TelegramStreamProxy @Inject constructor(
    private val telegramRepository: dagger.Lazy<TelegramRepository>
) {
    private class RunningServer(
        val server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>,
        val port: Int,
        val token: String
    )

    private val proxyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleLock = Any()
    private var startJob: Job? = null
    private val running = MutableStateFlow<RunningServer?>(null)

    fun isReady(): Boolean = running.value != null

    fun isProxyUri(uri: Uri): Boolean {
        val server = running.value ?: return false
        val url = uri.toString()
        return url.startsWith("http://127.0.0.1:${server.port}/telegram/") && url.contains("t=${server.token}")
    }

    suspend fun ensureReady(timeoutMs: Long = 10_000L): Boolean {
        synchronized(lifecycleLock) {
            if (!isReady() && startJob?.isActive != true) {
                startJob = proxyScope.launch { startServer() }
            }
        }
        return withTimeoutOrNull(timeoutMs) { running.first { it != null } } != null
    }

    /** Synchronously maps `telegram://<chatId>/<messageId>` to the running local proxy URL. */
    fun resolveReadyTelegramUri(uriString: String): String? {
        val server = running.value ?: return null
        val uri = Uri.parse(uriString)
        if (uri.scheme != "telegram") return null
        val chatId = uri.host?.toLongOrNull() ?: return null
        val messageId = uri.pathSegments.firstOrNull()?.toLongOrNull() ?: return null
        return "http://127.0.0.1:${server.port}/telegram/$chatId/$messageId?t=${server.token}"
    }

    suspend fun resolveTelegramUri(uriString: String): String? {
        if (!isReady() && !ensureReady(10_000L)) return null
        return resolveReadyTelegramUri(uriString)
    }

    fun stop() {
        val stopped = synchronized(lifecycleLock) {
            startJob?.cancel()
            startJob = null
            running.value.also { running.value = null }
        }
        if (stopped != null) {
            proxyScope.launch {
                runCatching { stopped.server.stop(1000, 2000) }
                Timber.d("TelegramStreamProxy stopped")
            }
        }
    }

    private suspend fun startServer() {
        val token = generateSessionToken()
        val server = createServer(token)
        var published = false
        try {
            server.start(wait = false)
            val port = server.engine.resolvedConnectors().first().port
            val job = currentCoroutineContext().job
            synchronized(lifecycleLock) {
                if (startJob === job) {
                    running.value = RunningServer(server, port, token)
                    published = true
                }
            }
            if (published) Timber.d("TelegramStreamProxy started on port %d", port)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to start TelegramStreamProxy")
        } finally {
            if (!published) runCatching { server.stop(0, 0) }
        }
    }

    private fun createServer(token: String): EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration> {
        return embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            install(HttpRequestLifecycle) { cancelCallOnClose = true }
            routing {
                get("/telegram/{chatId}/{messageId}") {
                    if (!isAuthorized(call.request.queryParameters["t"], token)) {
                        call.respond(HttpStatusCode.NotFound, "Not found")
                        return@get
                    }
                    val chatId = call.parameters["chatId"]?.toLongOrNull()
                    val messageId = call.parameters["messageId"]?.toLongOrNull()
                    if (chatId == null || messageId == null || messageId <= 0L) {
                        call.respond(HttpStatusCode.BadRequest, "Invalid Telegram track ID")
                        return@get
                    }
                    val rangeValidation = CloudStreamSecurity.validateRangeHeader(call.request.headers["Range"])
                    if (!rangeValidation.isValid) {
                        call.respond(HttpStatusCode(416, "Range Not Satisfiable"), "Invalid range")
                        return@get
                    }

                    val repo = telegramRepository.get()
                    val mediaUri = "telegram://$chatId/$messageId"
                    val requestId = CloudDownloadProgressBus.nextRequestId()
                    repo.acquireSessionLease()
                    try {
                        val requestedStart = rangeValidation.startInclusive ?: 0L

                        // 1. Resolve file (instant offline cache hit OR fast DB fileId OR fresh GetMessage).
                        var resolved = repo.resolveFreshTelegramFile(chatId, messageId, forceRefresh = false)
                            ?: run {
                                call.respond(HttpStatusCode.ServiceUnavailable, "Telegram track not ready")
                                return@get
                            }
                        if (!CloudStreamSecurity.validateTelegramFileId(resolved.fileId)) {
                            call.respond(HttpStatusCode.ServiceUnavailable, "Telegram track not ready")
                            return@get
                        }

                        var activeFileId = resolved.fileId
                        var fileInfo: TdApi.File? = null
                        val isCachedCompleted = resolved.isCompleted &&
                            !resolved.localPath.isNullOrBlank() &&
                            File(resolved.localPath).exists()

                        // 2. Only publish download progress for tracks not yet cached on device.
                        if (isCachedCompleted) {
                            fileInfo = repo.getFile(activeFileId)
                        } else {
                            val initialFileSize = resolved.fileSize
                            CloudDownloadProgressBus.reportConnecting(mediaUri, requestId, initialFileSize)
                            fileInfo = repo.awaitFirstFileBytes(
                                fileId = activeFileId,
                                offset = requestedStart,
                                timeoutMs = 25_000L,
                                onProgress = { dl, tot ->
                                    CloudDownloadProgressBus.reportProgress(
                                        mediaUri = mediaUri,
                                        requestId = requestId,
                                        downloadedBytes = dl,
                                        totalBytes = maxOf(tot, initialFileSize)
                                    )
                                }
                            )
                            if (fileInfo == null) {
                                val refreshed = repo.resolveFreshTelegramFile(chatId, messageId, forceRefresh = true)
                                if (refreshed != null && CloudStreamSecurity.validateTelegramFileId(refreshed.fileId)) {
                                    resolved = refreshed
                                    activeFileId = refreshed.fileId
                                    val refreshedFileSize = refreshed.fileSize
                                    CloudDownloadProgressBus.reportConnecting(mediaUri, requestId, refreshedFileSize)
                                    fileInfo = repo.awaitFirstFileBytes(
                                        fileId = activeFileId,
                                        offset = requestedStart,
                                        timeoutMs = 25_000L,
                                        onProgress = { dl, tot ->
                                            CloudDownloadProgressBus.reportProgress(
                                                mediaUri = mediaUri,
                                                requestId = requestId,
                                                downloadedBytes = dl,
                                                totalBytes = maxOf(tot, refreshedFileSize)
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        val path = fileInfo?.local?.path?.takeIf { it.isNotBlank() } ?: resolved.localPath
                        if (path.isNullOrBlank()) {
                            call.respond(HttpStatusCode.BadGateway, "Telegram audio temporarily unavailable")
                            return@get
                        }
                        val file = File(path)
                        if (!file.exists()) {
                            call.respond(HttpStatusCode.GatewayTimeout, "Telegram download timed out")
                            return@get
                        }

                        val isAlreadyComplete = fileInfo?.local?.isDownloadingCompleted == true || isCachedCompleted
                        if (isAlreadyComplete) {
                            CloudDownloadProgressBus.clear(mediaUri, requestId)
                        }
                        val progressTotalHint = maxOf(
                            fileInfo?.size ?: 0L,
                            fileInfo?.expectedSize ?: 0L,
                            resolved.fileSize
                        )
                        // Only advertise an exact HTTP Content-Length when TDLib knows the exact
                        // file size (or download is complete on disk); using approximate expectedSize
                        // as Content-Length could cause EOF mismatch at the end of a track.
                        val exactSize = when {
                            isAlreadyComplete && file.length() > 0L -> file.length()
                            (fileInfo?.size ?: 0L) > 0L -> fileInfo!!.size
                            resolved.fileSize > 0L && isAlreadyComplete -> resolved.fileSize
                            else -> 0L
                        }
                        val totalSize = exactSize

                        val endInclusive = when {
                            totalSize > 0L -> (rangeValidation.endInclusive ?: (totalSize - 1L)).coerceAtMost(totalSize - 1L)
                            else -> Long.MAX_VALUE
                        }
                        if (totalSize > 0L && requestedStart >= totalSize) {
                            call.response.header("Content-Range", "bytes */$totalSize")
                            call.respond(HttpStatusCode(416, "Range Not Satisfiable"), "Past end")
                            return@get
                        }

                        val contentLength = if (totalSize > 0L) (endInclusive - requestedStart + 1L) else null
                        val isPartial = rangeValidation.startInclusive != null || rangeValidation.endInclusive != null
                        call.response.header("Accept-Ranges", "bytes")
                        if (isPartial && totalSize > 0L) {
                            call.response.header("Content-Range", "bytes $requestedStart-$endInclusive/$totalSize")
                        }

                        val status = if (isPartial && totalSize > 0L) HttpStatusCode.PartialContent else HttpStatusCode.OK
                        val streamStartPos = if (status == HttpStatusCode.PartialContent) requestedStart else 0L
                        try {
                            call.respondBytesWriter(
                                contentType = ContentType.Audio.Any,
                                status = status,
                                contentLength = contentLength
                            ) {
                                withContext(Dispatchers.IO) {
                                    RandomAccessFile(file, "r").use { raf ->
                                        val buffer = ByteArray(64 * 1024)
                                        var currentPos = streamStartPos
                                        var downloadCompleted = isAlreadyComplete
                                        var stallStartMs = 0L

                                        while (currentPos <= endInclusive) {
                                            val availableEnd = if (downloadCompleted) {
                                                file.length()
                                            } else {
                                                val latest = repo.getFile(activeFileId)
                                                val local = latest?.local
                                                if (local?.isDownloadingCompleted == true) {
                                                    downloadCompleted = true
                                                    CloudDownloadProgressBus.clear(mediaUri, requestId)
                                                    file.length()
                                                } else {
                                                    val dlOffset = local?.downloadOffset ?: 0L
                                                    val dlPrefix = local?.downloadedPrefixSize ?: 0L
                                                    val dlTotal = local?.downloadedSize ?: dlPrefix
                                                    val knownTotal = maxOf(
                                                        latest?.size ?: 0L,
                                                        latest?.expectedSize ?: 0L,
                                                        progressTotalHint
                                                    )
                                                    CloudDownloadProgressBus.reportProgress(
                                                        mediaUri = mediaUri,
                                                        requestId = requestId,
                                                        downloadedBytes = dlTotal,
                                                        totalBytes = knownTotal
                                                    )
                                                    val tdAvail = if (currentPos >= dlOffset) dlOffset + dlPrefix else 0L
                                                    min(tdAvail, file.length())
                                                }
                                            }

                                            if (availableEnd <= currentPos) {
                                                if (downloadCompleted) break
                                                val now = System.currentTimeMillis()
                                                if (stallStartMs == 0L) stallStartMs = now
                                                val stalledMs = now - stallStartMs
                                                if (stalledMs > 45_000L) break

                                                // Wait cleanly for TDLib's next UpdateFile event instead of tight polling.
                                                val update = withTimeoutOrNull(400L) {
                                                    repo.updates.filterIsInstance<TdApi.UpdateFile>()
                                                        .first { it.file.id == activeFileId }
                                                        .file
                                                }
                                                if (update?.local?.isDownloadingActive == false &&
                                                    update.local.isDownloadingCompleted == false
                                                ) {
                                                    repo.downloadFile(activeFileId, priority = 32, offset = currentPos)
                                                } else if (stalledMs > 2_000L && stalledMs % 2_000L < 450L) {
                                                    repo.downloadFile(activeFileId, priority = 32, offset = currentPos)
                                                }
                                                continue
                                            }

                                            stallStartMs = 0L
                                            val remainingInRange = if (endInclusive == Long.MAX_VALUE) {
                                                Long.MAX_VALUE
                                            } else {
                                                endInclusive - currentPos + 1L
                                            }
                                            val availableBytes = availableEnd - currentPos
                                            val toRead = min(buffer.size.toLong(), min(remainingInRange, availableBytes)).toInt()
                                            if (toRead <= 0) break

                                            raf.seek(currentPos)
                                            val read = raf.read(buffer, 0, toRead)
                                            if (read <= 0) {
                                                delay(25L)
                                                continue
                                            }
                                            writeFully(buffer, 0, read)
                                            flush()
                                            currentPos += read
                                        }
                                    }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: ClosedByteChannelException) {
                            // Normal disconnect when seeking or skipping tracks.
                        } catch (_: ChannelWriteException) {
                            // Normal disconnect.
                        } catch (e: Exception) {
                            Timber.w(e, "TelegramStreamProxy stream error for chat=%d msg=%d", chatId, messageId)
                        }
                    } finally {
                        CloudDownloadProgressBus.clear(mediaUri, requestId)
                        repo.releaseSessionLease()
                    }
                }
            }
        }
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val hex = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hex[v ushr 4]).append(hex[v and 0x0F])
        }
        return sb.toString()
    }

    private fun isAuthorized(provided: String?, expected: String): Boolean =
        provided != null && MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
}
