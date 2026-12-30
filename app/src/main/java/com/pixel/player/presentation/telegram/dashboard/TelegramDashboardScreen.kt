@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pixel.player.presentation.telegram.dashboard

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pixel.player.R
import com.pixel.player.data.database.TelegramChannelEntity
import com.pixel.player.data.telegram.TelegramChatSummary
import com.pixel.player.data.telegram.TelegramRepository
import com.pixel.player.presentation.components.AppAlertDialog
import com.pixel.player.presentation.components.CollapsibleTopBarScreen
import com.pixel.player.presentation.components.MiniPlayerHeight
import com.pixel.player.presentation.components.rememberModalSheetState
import com.pixel.player.presentation.components.screenContentPadding
import com.pixel.player.presentation.telegram.auth.TelegramLoginActivity
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.ui.theme.appCornerShape
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TelegramDashboardUiState(
    val isLoggedIn: Boolean = false,
    val accountLabel: String? = null,
    val channels: List<TelegramChannelEntity> = emptyList(),
    val totalSongs: Int = 0,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null,
    val availableChats: List<TelegramChatSummary> = emptyList(),
    val isLoadingChats: Boolean = false
)

@HiltViewModel
class TelegramDashboardViewModel @Inject constructor(
    private val repository: TelegramRepository
) : ViewModel() {
    private val _isSyncing = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _availableChats = MutableStateFlow<List<TelegramChatSummary>>(emptyList())
    private val _isLoadingChats = MutableStateFlow(false)
    private val _accountLabel = MutableStateFlow(repository.accountLabel)

    val uiState: StateFlow<TelegramDashboardUiState> = combine(
        repository.isLoggedInFlow,
        repository.observeChannels(),
        repository.observeSongCount(),
        _isSyncing,
        combine(_statusMessage, _availableChats, _isLoadingChats, _accountLabel) { msg, chats, loading, label ->
            Quad(msg, chats, loading, label)
        }
    ) { loggedIn, channels, songCount, syncing, extra ->
        TelegramDashboardUiState(
            isLoggedIn = loggedIn,
            accountLabel = extra.label,
            channels = channels,
            totalSongs = songCount,
            isSyncing = syncing,
            statusMessage = extra.msg,
            availableChats = extra.chats,
            isLoadingChats = extra.loading
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TelegramDashboardUiState())

    private data class Quad(
        val msg: String?,
        val chats: List<TelegramChatSummary>,
        val loading: Boolean,
        val label: String?
    )

    init {
        viewModelScope.launch {
            if (repository.isLoggedInFlow.value) {
                repository.ensureClientStarted()
                _accountLabel.value = repository.refreshAccountProfile()
            }
        }
    }

    fun loadChats() {
        if (_isLoadingChats.value) return
        viewModelScope.launch {
            _isLoadingChats.value = true
            _availableChats.value = repository.loadAvailableChats()
            _isLoadingChats.value = false
        }
    }

    fun searchPublicAndAdd(username: String, onDone: () -> Unit) {
        if (username.isBlank() || _isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _statusMessage.value = null
            val chat = repository.searchPublicChat(username)
            if (chat == null) {
                _statusMessage.value = "Could not find Telegram channel \"$username\""
                _isSyncing.value = false
                return@launch
            }
            val result = repository.addAndSyncChannel(chat)
            _statusMessage.value = result.fold(
                onSuccess = { count -> "Synced $count audio tracks from ${chat.title}" },
                onFailure = { e -> e.message ?: "Sync failed" }
            )
            _isSyncing.value = false
            onDone()
        }
    }

    fun addChat(chat: TelegramChatSummary, onDone: () -> Unit) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _statusMessage.value = null
            val result = repository.addAndSyncChannel(chat)
            _statusMessage.value = result.fold(
                onSuccess = { count -> "Synced $count audio tracks from ${chat.title}" },
                onFailure = { e -> e.message ?: "Sync failed" }
            )
            _isSyncing.value = false
            onDone()
        }
    }

    fun syncChannel(chatId: Long) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _statusMessage.value = null
            val result = repository.syncChannel(chatId)
            _statusMessage.value = result.fold(
                onSuccess = { count -> "Synced $count audio tracks" },
                onFailure = { e -> e.message ?: "Sync failed" }
            )
            _isSyncing.value = false
        }
    }

    fun syncAll() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _statusMessage.value = null
            val result = repository.syncAllChannels()
            _statusMessage.value = result.fold(
                onSuccess = { count -> "Synced $count audio tracks across all channels" },
                onFailure = { e -> e.message ?: "Sync failed" }
            )
            _isSyncing.value = false
        }
    }

    fun removeChannel(chatId: Long) {
        viewModelScope.launch {
            repository.removeChannel(chatId)
        }
    }

    fun disconnect(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.logout()
            onDone()
        }
    }
}

@Composable
fun TelegramDashboardScreen(
    onBack: () -> Unit,
    viewModel: TelegramDashboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showAddChannelSheet by remember { mutableStateOf(false) }
    var showDisconnectDialog by remember { mutableStateOf(false) }

    CollapsibleTopBarScreen(
        title = stringResource(R.string.telegram_dashboard_title),
        onBackClick = onBack,
        lazyListState = listState
    ) { topBar ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = screenContentPadding(
                topBar = topBar,
                top = 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = MiniPlayerHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = appCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_telegram),
                                contentDescription = null,
                                tint = Color(0xFF2AABEE),
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.accountLabel ?: stringResource(R.string.auth_telegram_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = RoundedSans,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(
                                        R.string.telegram_synced_channels_count,
                                        state.channels.size,
                                        state.totalSongs
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        state.statusMessage?.let { msg ->
                            Surface(
                                shape = appCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        if (!state.isLoggedIn) {
                            Button(
                                onClick = { context.startActivity(Intent(context, TelegramLoginActivity::class.java)) },
                                shape = appCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.telegram_login_sign_in), fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        viewModel.loadChats()
                                        showAddChannelSheet = true
                                    },
                                    enabled = !state.isSyncing,
                                    shape = appCornerShape(16.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.telegram_dashboard_add_channel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.syncAll() },
                                    enabled = !state.isSyncing && state.channels.isNotEmpty(),
                                    shape = appCornerShape(16.dp)
                                ) {
                                    if (state.isSyncing) {
                                        LoadingIndicator(modifier = Modifier.size(16.dp))
                                    } else {
                                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.telegram_dashboard_sync_all))
                                }
                            }
                        }
                    }
                }
            }

            if (state.channels.isEmpty()) {
                item {
                    Card(
                        shape = appCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.telegram_dashboard_no_channels),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(state.channels, key = { it.chatId }) { channel ->
                    Card(
                        shape = appCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = channel.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = RoundedSans,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${channel.songCount} tracks" + (channel.username?.let { " · @$it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { viewModel.syncChannel(channel.chatId) },
                                enabled = !state.isSyncing
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = stringResource(R.string.telegram_dashboard_sync_all))
                            }
                            IconButton(
                                onClick = { viewModel.removeChannel(channel.chatId) },
                                enabled = !state.isSyncing
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                            }
                        }
                    }
                }
            }

            if (state.isLoggedIn) {
                item {
                    OutlinedButton(
                        onClick = { showDisconnectDialog = true },
                        shape = appCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.cd_logout), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showAddChannelSheet) {
        val sheetState = rememberModalSheetState(skipPartiallyExpanded = true)
        var searchQuery by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showAddChannelSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.telegram_dashboard_add_channel),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.telegram_dashboard_search_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            viewModel.searchPublicAndAdd(searchQuery) { showAddChannelSheet = false }
                        },
                        enabled = searchQuery.isNotBlank() && !state.isSyncing
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    }
                }

                if (state.isLoadingChats) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        LoadingIndicator(modifier = Modifier.size(28.dp))
                    }
                } else {
                    val filtered = remember(state.availableChats, searchQuery) {
                        val q = searchQuery.trim().lowercase()
                        if (q.isBlank()) state.availableChats
                        else state.availableChats.filter { it.title.lowercase().contains(q) }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.chatId }) { chat ->
                            Surface(
                                shape = appCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.isSyncing) {
                                        viewModel.addChat(chat) { showAddChannelSheet = false }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = chat.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDisconnectDialog) {
        AppAlertDialog(
            onDismissRequest = { showDisconnectDialog = false },
            title = { Text(stringResource(R.string.telegram_dashboard_disconnect_title)) },
            text = { Text(stringResource(R.string.telegram_dashboard_disconnect_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDisconnectDialog = false
                    viewModel.disconnect(onBack)
                }) {
                    Text(stringResource(R.string.dash_action_disconnect), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
