package com.pixel.player.data.gdrive

import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

object GDriveConstants {
    const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/userinfo.email"
    const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo"
    const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"

    val AUDIO_MIME_TYPES = setOf(
        "audio/mpeg", "audio/mp3", "audio/flac", "audio/wav", "audio/x-wav",
        "audio/mp4", "audio/x-m4a", "audio/aac", "audio/ogg", "audio/opus",
        "audio/x-aiff", "audio/alac", "audio/aiff", "audio/x-flac",
        "audio/vnd.wave", "audio/webm", "application/ogg"
    )
}

/**
 * Lightweight zero-Play-Services OkHttp client for Google Drive REST API v3 & OAuth2 PKCE.
 */
@Singleton
class GDriveApiService @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    @Volatile
    private var accessToken: String? = null

    fun setAccessToken(token: String?) {
        accessToken = token?.takeIf { it.isNotBlank() }
    }

    fun hasToken(): Boolean = !accessToken.isNullOrBlank()

    fun getAuthHeader(): String? = accessToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    fun getApiStreamUrl(fileId: String): String =
        "${GDriveConstants.DRIVE_API_BASE}/files/$fileId?alt=media"

    fun getPublicDownloadUrl(fileId: String): String =
        "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"

    suspend fun exchangePkceAuthCode(
        authCode: String,
        codeVerifier: String,
        redirectUri: String,
        clientId: String,
        clientSecret: String?
    ): JSONObject = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("code", authCode)
            .add("client_id", clientId)
            .add("code_verifier", codeVerifier)
            .add("redirect_uri", redirectUri)
            .add("grant_type", "authorization_code")
            .apply { if (!clientSecret.isNullOrBlank()) add("client_secret", clientSecret) }
            .build()
        val request = Request.Builder().url(GDriveConstants.TOKEN_ENDPOINT).post(form).build()
        okHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) error("Google OAuth token exchange failed (${resp.code}): $body")
            JSONObject(body)
        }
    }

    suspend fun refreshAccessToken(
        refreshToken: String,
        clientId: String,
        clientSecret: String?
    ): JSONObject = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .apply { if (!clientSecret.isNullOrBlank()) add("client_secret", clientSecret) }
            .build()
        val request = Request.Builder().url(GDriveConstants.TOKEN_ENDPOINT).post(form).build()
        okHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) error("Google OAuth token refresh failed (${resp.code}): $body")
            JSONObject(body)
        }
    }

    suspend fun fetchUserEmail(): String? = withContext(Dispatchers.IO) {
        val auth = getAuthHeader() ?: return@withContext null
        val request = Request.Builder()
            .url(GDriveConstants.USERINFO_ENDPOINT)
            .header("Authorization", auth)
            .get()
            .build()
        runCatching {
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                JSONObject(resp.body.string()).optString("email").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    suspend fun listFolders(parentId: String = "root", pageToken: String? = null): String {
        val query = "'$parentId' in parents and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val fields = "nextPageToken,files(id,name)"
        val url = buildString {
            append(GDriveConstants.DRIVE_API_BASE).append("/files")
            append("?q=").append(URLEncoder.encode(query, "UTF-8"))
            append("&fields=").append(URLEncoder.encode(fields, "UTF-8"))
            append("&pageSize=100&orderBy=name")
            if (pageToken != null) append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
        }
        return executeGet(url)
    }

    suspend fun listAudioFiles(folderId: String, pageToken: String? = null): String {
        val mimeQuery = GDriveConstants.AUDIO_MIME_TYPES.joinToString(" or ") { "mimeType='$it'" }
        val query = "'$folderId' in parents and ($mimeQuery) and trashed=false"
        val fields = "nextPageToken,files(id,name,mimeType,size,modifiedTime,thumbnailLink)"
        val url = buildString {
            append(GDriveConstants.DRIVE_API_BASE).append("/files")
            append("?q=").append(URLEncoder.encode(query, "UTF-8"))
            append("&fields=").append(URLEncoder.encode(fields, "UTF-8"))
            append("&pageSize=100&orderBy=name")
            if (pageToken != null) append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
        }
        return executeGet(url)
    }

    suspend fun createFolder(name: String, parentId: String = "root"): String = withContext(Dispatchers.IO) {
        val auth = getAuthHeader() ?: error("Not signed in to Google Drive")
        val payload = JSONObject().apply {
            put("name", name)
            put("mimeType", "application/vnd.google-apps.folder")
            put("parents", org.json.JSONArray().put(parentId))
        }.toString()
        val request = Request.Builder()
            .url("${GDriveConstants.DRIVE_API_BASE}/files")
            .header("Authorization", auth)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        okHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) error("Drive createFolder failed (${resp.code}): $body")
            body
        }
    }

    private suspend fun executeGet(url: String): String = withContext(Dispatchers.IO) {
        val auth = getAuthHeader() ?: error("Not signed in to Google Drive")
        val request = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .get()
            .build()
        okHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) error("Drive API error (${resp.code}): $body")
            body
        }
    }
}
