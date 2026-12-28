package com.pixel.player.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import com.pixel.player.data.jellyfin.JellyfinRepository
import com.pixel.player.data.listenbrainz.ListenBrainzRepository
import com.pixel.player.data.navidrome.NavidromeAccountsLoader
import com.pixel.player.data.stream.LocalNetworkAccess
import com.pixel.player.data.worker.JellyfinSyncWorker
import com.pixel.player.data.worker.NavidromeSyncWorker
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Tells whether a saved server can't be reached for want of the local network permission. */
@HiltViewModel
class LocalNetworkAccessViewModel @Inject constructor(
    private val access: LocalNetworkAccess,
    private val navidromeAccountsLoader: NavidromeAccountsLoader,
    private val jellyfinRepository: Lazy<JellyfinRepository>,
    private val listenBrainzRepository: Lazy<ListenBrainzRepository>,
    private val workManager: WorkManager
) : ViewModel() {

    private val rechecks = MutableStateFlow(0)

    private val navidromeServerUrls = navidromeAccountsLoader.observe(emptyList()) { accounts ->
        accounts.summaries.map { list -> list.filter { it.enabled }.map { it.serverUrl } }
    }

    private val jellyfinServerUrl = flow {
        val repo = withContext(Dispatchers.IO) { jellyfinRepository.get() }
        emitAll(repo.isLoggedInFlow.map { loggedIn -> repo.serverUrl.takeIf { loggedIn } })
    }

    private val listenBrainzServerUrl = flow {
        val repo = withContext(Dispatchers.IO) { listenBrainzRepository.get() }
        emitAll(repo.accountState.map { it.serverUrl })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val isMissing: StateFlow<Boolean> = combine(
        navidromeServerUrls,
        jellyfinServerUrl,
        listenBrainzServerUrl,
        rechecks
    ) { navUrls, jfUrl, lbUrl, _ ->
        navUrls + listOfNotNull(jfUrl, lbUrl)
    }.mapLatest(access::isMissingFor)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Checks again, and catches up with the servers that can be reached now. */
    fun recheck() {
        rechecks.update { it + 1 }
        if (access.takeGrant()) viewModelScope.launch { syncLocalServers() }
    }

    private suspend fun syncLocalServers() {
        withContext(Dispatchers.IO) {
            val accounts = navidromeAccountsLoader.await()
            accounts.summaries.value
                .filter { it.enabled && access.isLocalServer(it.serverUrl) }
                .forEach { NavidromeSyncWorker.requestAllSync(workManager, it.id) }
            val jellyfin = jellyfinRepository.get()
            val jellyfinUrl = jellyfin.serverUrl
            if (jellyfin.isLoggedIn && jellyfinUrl != null && access.isLocalServer(jellyfinUrl)) {
                JellyfinSyncWorker.enqueue(workManager, ExistingWorkPolicy.REPLACE, expedited = true)
            }
            val listenBrainz = listenBrainzRepository.get()
            if (listenBrainz.isAuthorized()) listenBrainz.scheduleFlush()
        }
    }
}
