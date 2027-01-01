package com.pixel.player.data.telegram

import android.net.Uri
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Token-authenticated local Ktor CIO proxy for progressive `telegram://chatId/messageId` streaming.
 * Supports HTTP Range seeking while TDLib streams audio chunks progressively on demand.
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

    suspend fun resolveTelegramUri(uriString: String): String? {
        val server = running.value ?: return null
        val (fileId, knownSize) = telegramRepository.get().resolveTelegramUri(uriString) ?: return null
        if (!CloudStreamSecurity.validateTelegramFileId(fileId)) return null
        val safeSize = knownSize.coerceIn(0L, CloudStreamSecurity.MAX_STREAM_CONTENT_LENGTH_BYTES)
        return "http://127.0.0.1:${server.port}/telegram/$fileId?size=$safeSize&t=${server.token}"
    }

    fun resolveReadyTelegramUri(uriString: String): String? = null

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
                get("/telegram/{fileId}") {
                    if (!isAuthorized(call.request.queryParameters["t"], token)) {
                        call.respond(HttpStatusCode.NotFound, "Not found")
                        return@get
                    }
                    val fileId = call.parameters["fileId"]?.toIntOrNull()
                    if (fileId == null || !CloudStreamSecurity.validateTelegramFileId(fileId)) {
                        call.respond(HttpStatusCode.BadRequest, "Invalid File ID")
                        return@get
                    }
                    val rangeValidation = CloudStreamSecurity.validateRangeHeader(call.request.headers["Range"])
                    if (!rangeValidation.isValid) {
                        call.respond(HttpStatusCode(416, "Range Not Satisfiable"), "Invalid range")
                        return@get
                    }

                    val repo = telegramRepository.get()
                    repo.acquireSessionLease()
                    try {
                    if (!repo.isReady() && !repo.awaitReady(12_000L)) {
                        call.respond(HttpStatusCode.ServiceUnavailable, "Telegram client not ready")
                        return@get
                    }

                    val requestedStart = rangeValidation.startInclusive ?: 0L
                    var fileInfo = repo.downloadFile(fileId, priority = 32, offset = requestedStart)
                    var pathWaits = 0
                    while (fileInfo?.local?.path.isNullOrEmpty() && pathWaits < 60) {
                        delay(50L)
                        fileInfo = repo.getFile(fileId)
                        pathWaits++
                    }

                    val path = fileInfo?.local?.path
                    if (path.isNullOrEmpty()) {
                        call.respond(HttpStatusCode.BadGateway, "Telegram file unavailable")
                        return@get
                    }

                    val knownSize = call.request.queryParameters["size"]?.toLongOrNull()
                        ?.takeIf { it in 1L..CloudStreamSecurity.MAX_STREAM_CONTENT_LENGTH_BYTES } ?: 0L
                    val totalSize = maxOf(fileInfo?.expectedSize ?: 0L, fileInfo?.size ?: 0L, knownSize)
                    val file = File(path)

                    var existWaits = 0
                    while (!file.exists() && existWaits < 160) {
                        delay(50L)
                        existWaits++
                    }
                    if (!file.exists()) {
                        call.respond(HttpStatusCode.GatewayTimeout, "Telegram download timeout")
                        return@get
                    }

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
                    try {
                        call.respondBytesWriter(
                            contentType = ContentType.Audio.Any,
                            status = status,
                            contentLength = contentLength
                        ) {
                            withContext(Dispatchers.IO) {
                                RandomAccessFile(file, "r").use { raf ->
                                    val buffer = ByteArray(64 * 1024)
                                    var currentPos = requestedStart
                                    var idleTicks = 0
                                    var downloadCompleted = false

                                    while (currentPos <= endInclusive) {
                                        val availableEnd = if (downloadCompleted) {
                                            file.length()
                                        } else {
                                            val latest = repo.getFile(fileId)
                                            val local = latest?.local
                                            if (local?.isDownloadingCompleted == true) {
                                                downloadCompleted = true
                                                file.length()
                                            } else {
                                                val dlOffset = local?.downloadOffset ?: 0L
                                                val dlPrefix = local?.downloadedPrefixSize ?: 0L
                                                if (currentPos >= dlOffset) dlOffset + dlPrefix else 0L
                                            }
                                        }

                                        if (availableEnd <= currentPos) {
                                            if (downloadCompleted) break
                                            idleTicks++
                                            if (idleTicks % 20 == 0) {
                                                repo.downloadFile(fileId, priority = 32, offset = currentPos)
                                            }
                                            if (idleTicks > 300) break
                                            delay(50L)
                                            continue
                                        }

                                        idleTicks = 0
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
                                            delay(20L)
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
                        Timber.w(e, "TelegramStreamProxy stream error for fileId=%d", fileId)
                    }
                    } finally {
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
        return buildString(32) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append(hex[v ushr 4]).append(hex[v and 0x0F])
            }
        }
    }

    private fun isAuthorized(provided: String?, expected: String): Boolean =
        provided != null && MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
}
