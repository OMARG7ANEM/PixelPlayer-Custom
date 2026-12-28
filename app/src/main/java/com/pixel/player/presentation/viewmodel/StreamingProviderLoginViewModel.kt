package com.pixel.player.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixel.player.data.jellyfin.JellyfinRepository
import com.pixel.player.data.navidrome.NavidromeAccountsLoader
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * Login state of the streaming providers for screens that only show it, such as Home's
 * provider sheet. Opens encrypted credential stores lazily off the main thread so opening the
 * provider sheet never blocks composition on Android Keystore / EncryptedSharedPreferences I/O.
 */
@HiltViewModel
class StreamingProviderLoginViewModel @Inject constructor(
    navidromeAccountsLoader: NavidromeAccountsLoader,
    jellyfinRepository: Lazy<JellyfinRepository>,
) : ViewModel() {
    val isNavidromeLoggedIn: StateFlow<Boolean> =
        navidromeAccountsLoader.observe(none = false) { it.hasEnabledAccountFlow }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val isJellyfinLoggedIn: StateFlow<Boolean> = flow {
        val repo = withContext(Dispatchers.IO) { jellyfinRepository.get() }
        emitAll(repo.isLoggedInFlow)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)
}
