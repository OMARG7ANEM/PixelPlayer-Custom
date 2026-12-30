package com.pixel.player.data.gdrive

import android.net.Uri
import com.pixel.player.data.stream.CloudStreamProxy
import com.pixel.player.data.stream.CloudStreamSecurity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import timber.log.Timber

/**
 * Local Ktor CIO streaming proxy for `gdrive://<fileId>` URIs.
 * Extends [CloudStreamProxy] for full SSRF/DNS protection, Range seeking, and OAuth token headers.
 */
@Singleton
class GDriveStreamProxy @Inject constructor(
    private val repository: dagger.Lazy<GDriveRepository>,
    okHttpClient: OkHttpClient
) : CloudStreamProxy<String>(okHttpClient) {

    override val allowedHostSuffixes: Set<String> = setOf(
        "googleapis.com",
        "googleusercontent.com",
        "google.com"
    )

    override val cacheExpirationMs = 0L
    override val proxyTag = "GDriveStreamProxy"
    override val routePath = "/gdrive/{fileId}"
    override val routeParamName = "fileId"
    override val uriScheme = "gdrive"
    override val routePrefix = "/gdrive"

    @Volatile
    private var latestHeaders: Map<String, String> = emptyMap()

    override fun parseRouteParam(value: String): String? = value.takeIf { it.isNotBlank() }

    override fun validateId(id: String): Boolean = CloudStreamSecurity.validateGDriveFileId(id)

    override fun formatIdForUrl(id: String): String = id

    override fun extractIdFromUri(uri: Uri): String? = uri.host ?: uri.path?.removePrefix("/")

    override fun upstreamHeaders(): Map<String, String> = latestHeaders

    override suspend fun planStream(
        id: String,
        range: CloudStreamSecurity.RangeHeaderValidation
    ): StreamPlan? = try {
        val (url, headers) = repository.get().getStreamUrlAndHeaders(id)
        latestHeaders = headers
        StreamPlan.Upstream(url, range.normalizedHeader)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Timber.w(e, "GDriveStreamProxy: failed to plan stream for file %s", id)
        null
    }

    fun resolveGDriveUri(uriString: String): String? = resolveUri(uriString)
}
