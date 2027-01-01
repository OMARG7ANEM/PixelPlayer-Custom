package com.pixel.player.data.telegram

import android.content.Context
import android.os.Build
import com.pixel.player.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
 * Battery-first, lazy TDLib client manager.
 *
 * - Never loads `libtdjni.so` or opens a network socket until Telegram UI or playback is actually used.
 * - Keeps `useMessageDatabase = false` and `online = false` so TDLib never mirrors unrelated group
 *   chats or holds presence heartbeats.
 * - Tracks active usage leases ([acquireLease]/[releaseLease]): after [IDLE_OFFLINE_DELAY_MS]
 *   with zero active leases, switches TDLib to `NetworkTypeNone` (0 radio/TCP wakeups), and after
 *   [IDLE_CLOSE_DELAY_MS] closes the native client completely (0 native threads/RAM), waking
 *   transparently on the next Telegram request.
 */
@Singleton
class TelegramClientManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val metaPrefs = context.applicationContext.getSharedPreferences("telegram_meta", Context.MODE_PRIVATE)
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var client: Client? = null

    @Volatile
    private var networkHibernated = false

    @Volatile
    private var isClosing = false

    @Volatile
    private var loggedOutExplicitly = false

    @Volatile
    private var recreateClientAfterClose = false

    private val activeLeases = AtomicInteger(0)
    private var idleHibernateJob: Job? = null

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

    /** Keeps TDLib awake while Telegram UI, sync, or streaming is actively in use. */
    fun acquireLease() {
        activeLeases.incrementAndGet()
        cancelIdleHibernate()
        if (isClosing && !loggedOutExplicitly) {
            recreateClientAfterClose = true
        } else {
            wakeNetworkIfNeeded()
        }
    }

    /** Releases an active usage lease and schedules power-saving hibernation when none remain. */
    fun releaseLease() {
        val remaining = activeLeases.decrementAndGet().coerceAtLeast(0)
        if (remaining == 0) {
            activeLeases.set(0)
            scheduleIdleHibernate()
        }
    }

    private fun cancelIdleHibernate() {
        idleHibernateJob?.cancel()
        idleHibernateJob = null
    }

    private fun scheduleIdleHibernate() {
        cancelIdleHibernate()
        if (client == null || activeLeases.get() > 0) return
        idleHibernateJob = managerScope.launch {
            delay(IDLE_OFFLINE_DELAY_MS)
            if (activeLeases.get() > 0) return@launch
            val c = client ?: return@launch
            networkHibernated = true
            runCatching { c.send(TdApi.SetNetworkType(TdApi.NetworkTypeNone()), defaultHandler) }
            Timber.d("TelegramClientManager: Switched TDLib network offline for battery savings")

            delay(IDLE_CLOSE_DELAY_MS - IDLE_OFFLINE_DELAY_MS)
            if (activeLeases.get() > 0) return@launch
            synchronized(this@TelegramClientManager) {
                if (activeLeases.get() > 0) return@synchronized
                val activeClient = client ?: return@synchronized
                if (isClosing) return@synchronized
                isClosing = true
                recreateClientAfterClose = false
                runCatching { activeClient.send(TdApi.Close(), defaultHandler) }
                Timber.d("TelegramClientManager: Hibernated TDLib native client (0 idle power)")
            }
        }
    }

    private fun wakeNetworkIfNeeded() {
        if (!networkHibernated) return
        val c = client ?: return
        networkHibernated = false
        runCatching { c.send(TdApi.SetNetworkType(TdApi.NetworkTypeOther()), defaultHandler) }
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
        cancelIdleHibernate()
        if (isClosing) {
            if (!loggedOutExplicitly) recreateClientAfterClose = true
            return true
        }
        if (client != null) {
            wakeNetworkIfNeeded()
            if (activeLeases.get() == 0) scheduleIdleHibernate()
            return true
        }
        if (!loadNativeIfNeeded()) return false
        try {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
        } catch (e: Exception) {
            Timber.w(e, "Failed to set TDLib log verbosity")
        }
        networkHibernated = false
        isClosing = false
        loggedOutExplicitly = false
        _authorizationState.value = null
        client = Client.create(updateHandler, null, null)
        if (client != null && activeLeases.get() == 0) {
            scheduleIdleHibernate()
        }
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
                        true,  // useFileDatabase (tracks cached audio files)
                        true,  // useChatInfoDatabase (fast chat title/channel lookup)
                        false, // useMessageDatabase = false -> avoids indexing all group messages 24/7!
                        false, // useSecretChats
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
                // Battery-friendly options: never keep presence online or compute top-chat rankings.
                client?.send(TdApi.SetOption("online", TdApi.OptionValueBoolean(false)), defaultHandler)
                client?.send(TdApi.SetOption("disable_top_chats", TdApi.OptionValueBoolean(true)), defaultHandler)
                client?.send(TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(true)), defaultHandler)
                Timber.d("TelegramClientManager: Ready (battery-optimized)")
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                metaPrefs.edit().putBoolean(KEY_LOGGED_IN, false).remove(KEY_ACCOUNT_LABEL).apply()
                _isLoggedIn.value = false
            }
            is TdApi.AuthorizationStateClosed -> {
                val shouldRecreate = synchronized(this) {
                    client = null
                    networkHibernated = false
                    isClosing = false
                    val recreate = !loggedOutExplicitly && (recreateClientAfterClose || activeLeases.get() > 0)
                    recreateClientAfterClose = false
                    loggedOutExplicitly = false
                    recreate
                }
                if (shouldRecreate) {
                    ensureInitialized()
                }
            }
            else -> Unit
        }
    }

    fun logout() {
        cancelIdleHibernate()
        metaPrefs.edit().putBoolean(KEY_LOGGED_IN, false).remove(KEY_ACCOUNT_LABEL).apply()
        _isLoggedIn.value = false
        synchronized(this) {
            loggedOutExplicitly = true
            recreateClientAfterClose = false
            isClosing = true
            client?.send(TdApi.LogOut(), defaultHandler)
        }
    }

    suspend fun <T : TdApi.Object> sendRequest(function: TdApi.Function<*>): T {
        if (!ensureInitialized()) {
            throw IllegalStateException("Telegram native library unavailable")
        }
        if (isClosing) {
            withTimeoutOrNull(5_000L) {
                while (isClosing || client == null) {
                    delay(50L)
                }
            }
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
        if (error.code != 404) {
            Timber.w("TDLib Error: %d - %s", error.code, error.message)
        }
    }

    fun isReady(): Boolean = client != null && !isClosing && _authorizationState.value is TdApi.AuthorizationStateReady

    suspend fun awaitReady(timeoutMs: Long = 20_000L): Boolean {
        if (!ensureInitialized()) return false
        if (isReady()) return true
        return try {
            withTimeoutOrNull(timeoutMs) {
                authorizationState.first { state ->
                    when (state) {
                        is TdApi.AuthorizationStateReady -> !isClosing
                        is TdApi.AuthorizationStateWaitPhoneNumber -> true
                        is TdApi.AuthorizationStateClosed ->
                            loggedOutExplicitly || (!recreateClientAfterClose && activeLeases.get() == 0)
                        else -> false
                    }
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
        /** Drop TDLib persistent socket 20s after last Telegram UI/stream activity. */
        const val IDLE_OFFLINE_DELAY_MS = 20_000L
        /** Shut down native TDLib client 90s after last activity (0 idle RAM/CPU). */
        const val IDLE_CLOSE_DELAY_MS = 90_000L
    }
}
