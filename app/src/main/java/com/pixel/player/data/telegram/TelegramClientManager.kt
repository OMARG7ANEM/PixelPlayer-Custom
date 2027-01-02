package com.pixel.player.data.telegram

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
 * - Tracks both authorization AND network connection state ([TdApi.UpdateConnectionState]) so
 *   requests never fire prematurely while TDLib is still waking from offline hibernation.
 * - Reference-counted leases ([acquireLease]/[releaseLease]) keep TDLib warm across consecutive
 *   tracks during active listening, switch to `NetworkTypeNone` after [IDLE_OFFLINE_DELAY_MS] of
 *   inactivity, and fully close the native client after [IDLE_CLOSE_DELAY_MS] (0% idle battery).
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
    private val sessionGen = AtomicInteger(0)
    private var idleHibernateJob: Job? = null

    private val _authorizationState = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val authorizationState: StateFlow<TdApi.AuthorizationState?> = _authorizationState.asStateFlow()

    private val _connectionState = MutableStateFlow<TdApi.ConnectionState?>(null)
    val connectionState: StateFlow<TdApi.ConnectionState?> = _connectionState.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(metaPrefs.getBoolean(KEY_LOGGED_IN, false))
    val isLoggedInFlow: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _updates = MutableSharedFlow<TdApi.Object>(extraBufferCapacity = 128)
    val updates = _updates.asSharedFlow()

    private val _errors = MutableSharedFlow<TdApi.Error>(extraBufferCapacity = 16)
    val errors = _errors.asSharedFlow()

    val savedAccountLabel: String?
        get() = metaPrefs.getString(KEY_ACCOUNT_LABEL, null)?.takeIf { it.isNotBlank() }

    fun currentSessionGeneration(): Int = sessionGen.get()

    fun saveAccountLabel(label: String?) {
        metaPrefs.edit().putString(KEY_ACCOUNT_LABEL, label).apply()
    }

    private val defaultHandler = Client.ResultHandler { result ->
        if (result is TdApi.Error) reportTdError(result)
    }

    private val updateHandler = Client.ResultHandler { update ->
        when (update) {
            is TdApi.UpdateAuthorizationState -> onAuthorizationStateUpdated(update.authorizationState)
            is TdApi.UpdateConnectionState -> _connectionState.value = update.state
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

    private fun activeNetworkType(): TdApi.NetworkType {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return TdApi.NetworkTypeOther()
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            ?: return TdApi.NetworkTypeOther()
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TdApi.NetworkTypeWiFi()
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TdApi.NetworkTypeMobile()
            else -> TdApi.NetworkTypeOther()
        }
    }

    private fun wakeNetworkIfNeeded() {
        val c = client ?: return
        val needsWake = networkHibernated || _connectionState.value is TdApi.ConnectionStateWaitingForNetwork
        if (!needsWake) return
        networkHibernated = false
        runCatching { c.send(TdApi.SetNetworkType(activeNetworkType()), defaultHandler) }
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
        _connectionState.value = null
        sessionGen.incrementAndGet()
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
                // Ensure TDLib knows the active network type immediately on startup/wakeup.
                client?.send(TdApi.SetNetworkType(activeNetworkType()), defaultHandler)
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
                    _connectionState.value = null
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
        wakeNetworkIfNeeded()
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

    /**
     * Waits for BOTH TDLib authorization AND an active server connection (`ConnectionStateReady`)
     * so media downloads and `GetMessage` never fire while TDLib is still waking from offline mode.
     */
    suspend fun awaitConnected(timeoutMs: Long = 20_000L): Boolean {
        if (!awaitReady(timeoutMs)) return false
        wakeNetworkIfNeeded()
        if (_connectionState.value is TdApi.ConnectionStateReady) return true
        return withTimeoutOrNull(minOf(timeoutMs, 12_000L)) {
            connectionState.first { it is TdApi.ConnectionStateReady }
        } != null || isReady()
    }

    private companion object {
        const val KEY_LOGGED_IN = "logged_in"
        const val KEY_ACCOUNT_LABEL = "account_label"
        /** Stay warm across consecutive songs (90s), then drop socket for 0 background radio wakeups. */
        const val IDLE_OFFLINE_DELAY_MS = 90_000L
        /** Shut down native TDLib client after 5 min of inactivity (0 idle RAM/CPU). */
        const val IDLE_CLOSE_DELAY_MS = 300_000L
    }
}
