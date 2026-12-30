package com.pixel.player.data.telegram

import android.content.Context
import android.os.Build
import com.pixel.player.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import timber.log.Timber

class TdlibRequestException(
    val code: Int,
    rawMessage: String?
) : Exception(rawMessage ?: "Unknown TDLib error")

/**
 * Lazy TDLib client manager.
 *
 * Does NOT load `libtdjni.so` or start a native TDLib session at cold app startup unless the user
 * already signed in to Telegram or explicitly opens Telegram Login / Dashboard / playback.
 */
@Singleton
class TelegramClientManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val metaPrefs = context.applicationContext.getSharedPreferences("telegram_meta", Context.MODE_PRIVATE)

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var client: Client? = null

    @Volatile
    private var recreateClientAfterClose = false

    private val _authorizationState = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val authorizationState: StateFlow<TdApi.AuthorizationState?> = _authorizationState.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(metaPrefs.getBoolean(KEY_LOGGED_IN, false))
    val isLoggedInFlow: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _updates = MutableSharedFlow<TdApi.Object>(extraBufferCapacity = 64)
    val updates = _updates.asSharedFlow()

    private val _errors = MutableSharedFlow<TdApi.Error>(extraBufferCapacity = 16)
    val errors = _errors.asSharedFlow()

    val savedAccountLabel: String?
        get() = metaPrefs.getString(KEY_ACCOUNT_LABEL, null)?.takeIf { it.isNotBlank() }

    fun saveAccountLabel(label: String?) {
        metaPrefs.edit().putString(KEY_ACCOUNT_LABEL, label).apply()
    }

    private val defaultHandler = Client.ResultHandler { result ->
        if (result is TdApi.Error) reportTdError(result)
    }

    private val updateHandler = Client.ResultHandler { update ->
        when (update) {
            is TdApi.UpdateAuthorizationState -> onAuthorizationStateUpdated(update.authorizationState)
            is TdApi.UpdateFile -> _updates.tryEmit(update)
            is TdApi.Error -> reportTdError(update)
            else -> Unit
        }
    }

    private fun loadNativeIfNeeded(): Boolean {
        if (nativeLoaded) return true
        return synchronized(this) {
            if (nativeLoaded) return@synchronized true
            try {
                System.loadLibrary("tdjni")
                nativeLoaded = true
                true
            } catch (e: UnsatisfiedLinkError) {
                Timber.e(e, "Failed to load TDLib native library")
                false
            }
        }
    }

    @Synchronized
    fun ensureInitialized(): Boolean {
        if (client != null) return true
        if (!loadNativeIfNeeded()) return false
        try {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
        } catch (e: Exception) {
            Timber.w(e, "Failed to set TDLib log verbosity")
        }
        client = Client.create(updateHandler, null, null)
        return client != null
    }

    private fun onAuthorizationStateUpdated(authState: TdApi.AuthorizationState) {
        _authorizationState.value = authState
        when (authState) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                val databaseDirectory = File(context.filesDir, "tdlib").absolutePath
                val filesDirectory = File(context.filesDir, "tdlib_files").absolutePath
                client?.send(
                    TdApi.SetTdlibParameters(
                        false,
                        databaseDirectory,
                        filesDirectory,
                        null,
                        true,
                        true,
                        true,
                        false,
                        BuildConfig.TELEGRAM_API_ID,
                        BuildConfig.TELEGRAM_API_HASH,
                        "en",
                        "PixelPlayer Instance",
                        Build.VERSION.RELEASE,
                        BuildConfig.VERSION_NAME
                    ),
                    defaultHandler
                )
            }
            is TdApi.AuthorizationStateReady -> {
                metaPrefs.edit().putBoolean(KEY_LOGGED_IN, true).apply()
                _isLoggedIn.value = true
                Timber.d("TelegramClientManager: Ready")
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                metaPrefs.edit().putBoolean(KEY_LOGGED_IN, false).remove(KEY_ACCOUNT_LABEL).apply()
                _isLoggedIn.value = false
            }
            is TdApi.AuthorizationStateClosed -> {
                client = null
                if (recreateClientAfterClose) {
                    recreateClientAfterClose = false
                    ensureInitialized()
                }
            }
            else -> Unit
        }
    }

    fun sendPhoneNumber(phoneNumber: String) {
        if (!ensureInitialized()) return
        client?.send(
            TdApi.SetAuthenticationPhoneNumber(phoneNumber, TdApi.PhoneNumberAuthenticationSettings()),
            defaultHandler
        )
    }

    fun checkAuthenticationCode(code: String) {
        if (!ensureInitialized()) return
        client?.send(TdApi.CheckAuthenticationCode(code), defaultHandler)
    }

    fun checkAuthenticationPassword(password: String) {
        if (!ensureInitialized()) return
        client?.send(TdApi.CheckAuthenticationPassword(password), defaultHandler)
    }

    fun logout() {
        metaPrefs.edit().putBoolean(KEY_LOGGED_IN, false).remove(KEY_ACCOUNT_LABEL).apply()
        _isLoggedIn.value = false
        recreateClientAfterClose = false
        client?.send(TdApi.LogOut(), defaultHandler)
    }

    suspend fun <T : TdApi.Object> sendRequest(function: TdApi.Function<*>): T {
        if (!ensureInitialized()) {
            throw IllegalStateException("Telegram native library unavailable")
        }
        return suspendCancellableCoroutine { continuation ->
            val localClient = client
            if (localClient == null) {
                continuation.resumeWith(Result.failure(IllegalStateException("Telegram client not initialized")))
                return@suspendCancellableCoroutine
            }
            localClient.send(function) { result ->
                if (!continuation.isActive) return@send
                if (result is TdApi.Error) {
                    reportTdError(result)
                    continuation.resumeWith(Result.failure(TdlibRequestException(result.code, result.message)))
                } else {
                    @Suppress("UNCHECKED_CAST")
                    continuation.resumeWith(Result.success(result as T))
                }
            }
        }
    }

    private fun reportTdError(error: TdApi.Error) {
        _errors.tryEmit(error)
        Timber.w("TDLib Error: %d - %s", error.code, error.message)
    }

    fun isReady(): Boolean = _authorizationState.value is TdApi.AuthorizationStateReady

    suspend fun awaitReady(timeoutMs: Long = 20_000L): Boolean {
        if (!ensureInitialized()) return false
        if (isReady()) return true
        return try {
            withTimeoutOrNull(timeoutMs) {
                authorizationState.first { state ->
                    state is TdApi.AuthorizationStateReady ||
                        state is TdApi.AuthorizationStateWaitPhoneNumber ||
                        state is TdApi.AuthorizationStateClosed
                }
            } is TdApi.AuthorizationStateReady
        } catch (e: Exception) {
            Timber.w(e, "Telegram awaitReady failed")
            false
        }
    }

    private companion object {
        const val KEY_LOGGED_IN = "logged_in"
        const val KEY_ACCOUNT_LABEL = "account_label"
    }
}
