package com.pixel.player.data.image

import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.pixel.player.data.telegram.TelegramRepository
import javax.inject.Inject
import okio.FileSystem
import okio.Path.Companion.toPath
import org.drinkless.tdlib.TdApi

/**
 * Lazy Coil fetcher for `telegram_art://chatId/messageId` artwork URIs.
 * Never loads TDLib unless an actual `telegram_art://` URI is requested.
 */
class TelegramCoilFetcher(
    private val uri: Uri,
    private val telegramRepository: TelegramRepository
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val chatId = uri.host?.toLongOrNull() ?: return null
        val messageId = uri.pathSegments.firstOrNull()?.toLongOrNull() ?: return null
        val message = telegramRepository.getMessage(chatId, messageId) ?: return null

        val thumbFileId = when (val content = message.content) {
            is TdApi.MessageAudio -> {
                val thumb = content.audio.albumCoverThumbnail
                    ?: content.audio.externalAlbumCovers?.maxByOrNull { it.width * it.height }
                thumb?.file?.id
            }
            is TdApi.MessageDocument -> content.document.thumbnail?.file?.id
            else -> null
        } ?: return null

        val localPath = telegramRepository.downloadFileAwait(thumbFileId, priority = 1, timeoutMs = 8_000L)
            ?: return null

        return SourceResult(
            source = ImageSource(file = localPath.toPath(), fileSystem = FileSystem.SYSTEM),
            mimeType = "image/jpeg",
            dataSource = DataSource.NETWORK
        )
    }

    class Factory @Inject constructor(
        private val telegramRepositoryProvider: dagger.Lazy<TelegramRepository>
    ) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != "telegram_art") return null
            return TelegramCoilFetcher(data, telegramRepositoryProvider.get())
        }
    }
}
