@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pixel.player.presentation.gdrive.dashboard

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pixel.player.R
import com.pixel.player.data.database.GDriveFolderEntity
import com.pixel.player.data.gdrive.DriveFolderItem
import com.pixel.player.data.gdrive.GDriveRepository
import com.pixel.player.presentation.components.AppAlertDialog
import com.pixel.player.presentation.components.CollapsibleTopBarScreen
import com.pixel.player.presentation.components.MiniPlayerHeight
import com.pixel.player.presentation.components.rememberModalSheetState
import com.pixel.player.presentation.components.screenContentPadding
import com.pixel.player.presentation.gdrive.auth.GDriveLoginActivity
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.ui.theme.appCornerShape
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DriveBrowseTab(val label: String) {
    MY_DRIVE("My Drive"),
    SHARED_WITH_ME("Shared with me")
}

data class GDriveDashboardUiState(
    val isConnected: Boolean = false,
    val hasOAuthSession: Boolean = false,
    val email: String? = null,
    val folders: List<GDriveFolderEntity> = emptyList(),
    val totalSongs: Int = 0,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null,
    val remoteFolders: List<DriveFolderItem> = emptyList(),
    val breadcrumbs: List<DriveFolderItem> = listOf(DriveFolderItem("root", "My Drive")),
    val browseTab: DriveBrowseTab = DriveBrowseTab.MY_DRIVE,
    val isBrowsingFolders: Boolean = false
)

@HiltViewModel
class GDriveDashboardViewModel @Inject constructor(
    private val repository: GDriveRepository
) : ViewModel() {
    private val _isSyncing = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _remoteFolders = MutableStateFlow<List<DriveFolderItem>>(emptyList())
    private val _breadcrumbs = MutableStateFlow(listOf(DriveFolderItem("root", "My Drive")))
    private val _browseTab = MutableStateFlow(DriveBrowseTab.MY_DRIVE)
    private val _isBrowsing = MutableStateFlow(false)
    private var browseJob: Job? = null

    private data class BrowseExtra(
        val msg: String?,
        val remote: List<DriveFolderItem>,
        val crumbs: List<DriveFolderItem>,
        val tab: DriveBrowseTab,
        val browsing: Boolean
    )

    val uiState: StateFlow<GDriveDashboardUiState> = combine(
        repository.isConnectedFlow,
        repository.observeFolders(),
        repository.observeSongCount(),
        _isSyncing,
        combine(_statusMessage, _remoteFolders, _breadcrumbs, _browseTab, _isBrowsing) { m, r, c, t, b ->
            BrowseExtra(m, r, c, t, b)
        }
    ) { connected, folders, songCount, syncing, extra ->
        GDriveDashboardUiState(
            isConnected = connected,
            hasOAuthSession = repository.hasOAuthSession,
            email = repository.userEmail,
            folders = folders,
            totalSongs = songCount,
            isSyncing = syncing,
            statusMessage = extra.msg,
            remoteFolders = extra.remote,
            breadcrumbs = extra.crumbs,
            browseTab = extra.tab,
            isBrowsingFolders = extra.browsing
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), GDriveDashboardUiState())

    fun importFromDrivePicker(uris: List<Uri>) {
        if (uris.isEmpty() || _isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            repository.importDocumentUris(uris).fold(
                onSuccess = { count -> _statusMessage.value = "Imported $count tracks from Google Drive" },
                onFailure = { err -> _statusMessage.value = err.message ?: "Import failed" }
            )
            _isSyncing.value = false
        }
    }

    fun openBrowseTab(tab: DriveBrowseTab) {
        _browseTab.value = tab
        val rootCrumb = if (tab == DriveBrowseTab.MY_DRIVE) {
            DriveFolderItem("root", "My Drive")
        } else {
            DriveFolderItem("__shared__", "Shared with me")
        }
        _breadcrumbs.value = listOf(rootCrumb)
        browseInternal(
            parentId = "root",
            sharedWithMe = tab == DriveBrowseTab.SHARED_WITH_ME,
            searchQuery = null
        )
    }

    fun openSubfolder(folder: DriveFolderItem) {
        _breadcrumbs.value = _breadcrumbs.value + folder
        browseInternal(parentId = folder.id, sharedWithMe = false, searchQuery = null)
    }

    fun navigateToBreadcrumb(index: Int) {
        val current = _breadcrumbs.value
        if (index !in current.indices) return
        val trimmed = current.take(index + 1)
        _breadcrumbs.value = trimmed
        val target = trimmed.last()
        val isSharedRoot = target.id == "__shared__"
        browseInternal(
            parentId = if (isSharedRoot) "root" else target.id,
            sharedWithMe = isSharedRoot,
            searchQuery = null
        )
    }

    fun searchFolders(query: String, immediate: Boolean = false) {
        browseJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            val currentTarget = _breadcrumbs.value.lastOrNull()
            val isSharedRoot = currentTarget?.id == "__shared__"
            browseInternal(
                parentId = if (isSharedRoot || currentTarget == null) "root" else currentTarget.id,
                sharedWithMe = isSharedRoot,
                searchQuery = null
            )
            return
        }
        browseJob = viewModelScope.launch {
            if (!immediate) delay(350L)
            _isBrowsing.value = true
            repository.listDriveFolders(searchQuery = trimmed).fold(
                onSuccess = { list -> _remoteFolders.value = list },
                onFailure = { err -> _statusMessage.value = err.message }
            )
            _isBrowsing.value = false
        }
    }

    private fun browseInternal(parentId: String, sharedWithMe: Boolean, searchQuery: String?) {
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            _isBrowsing.value = true
            repository.listDriveFolders(
                parentId = parentId,
                sharedWithMe = sharedWithMe,
                searchQuery = searchQuery
            ).fold(
                onSuccess = { list -> _remoteFolders.value = list },
                onFailure = { err -> _statusMessage.value = err.message }
            )
            _isBrowsing.value = false
        }
    }

    fun createAndSyncMusicFolder(onDone: () -> Unit) {
        val parent = _breadcrumbs.value.lastOrNull()?.id?.takeUnless { it == "__shared__" } ?: "root"
        viewModelScope.launch {
            _isSyncing.value = true
            repository.createMusicFolder(parent).fold(
                onSuccess = { folder ->
                    repository.addAndSyncFolder(folder.id, folder.name)
                    _statusMessage.value = "Created & synced ${folder.name}"
                    onDone()
                },
                onFailure = { err -> _statusMessage.value = err.message }
            )
            _isSyncing.value = false
        }
    }

    fun selectFolder(folder: DriveFolderItem, onDone: () -> Unit) {
        viewModelScope.launch {
            _isSyncing.value = true
            _statusMessage.value = "Syncing ${folder.name} & subfolders…"
            repository.addAndSyncFolder(folder.id, folder.name) { found ->
                _statusMessage.value = "Syncing ${folder.name} ($found audio tracks found)…"
            }.fold(
                onSuccess = { count -> _statusMessage.value = "Synced $count tracks from ${folder.name}" },
                onFailure = { err -> _statusMessage.value = err.message }
            )
            _isSyncing.value = false
            onDone()
        }
    }

    fun syncAll() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _statusMessage.value = "Syncing all Google Drive folders…"
            repository.syncAllFolders { found ->
                _statusMessage.value = "Scanning Google Drive ($found tracks found)…"
            }.fold(
                onSuccess = { count -> _statusMessage.value = "Synced $count Google Drive tracks" },
                onFailure = { err -> _statusMessage.value = err.message }
            )
            _isSyncing.value = false
        }
    }

    fun removeFolder(folderId: String) {
        viewModelScope.launch {
            repository.removeFolder(folderId)
        }
    }

    fun disconnect(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.disconnect()
            onDone()
        }
    }
}

@Composable
fun GDriveDashboardScreen(
    onBack: () -> Unit,
    viewModel: GDriveDashboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showFolderSheet by remember { mutableStateOf(false) }
    var showDisconnectDialog by remember { mutableStateOf(false) }

    val drivePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFromDrivePicker(uris)
            Toast.makeText(
                context,
                context.getString(R.string.gdrive_toast_imported, uris.size),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    CollapsibleTopBarScreen(
        title = stringResource(R.string.gdrive_dashboard_title),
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
                                painter = painterResource(R.drawable.ic_gdrive),
                                contentDescription = null,
                                tint = Color(0xFF34A853),
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.email ?: stringResource(R.string.auth_gdrive_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = RoundedSans,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(
                                        R.string.gdrive_synced_summary,
                                        state.folders.size,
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    drivePickerLauncher.launch(
                                        arrayOf("audio/*", "application/ogg", "application/octet-stream")
                                    )
                                },
                                enabled = !state.isSyncing,
                                shape = appCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import Files", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (state.hasOAuthSession) {
                                        viewModel.openBrowseTab(DriveBrowseTab.MY_DRIVE)
                                        showFolderSheet = true
                                    } else {
                                        context.startActivity(Intent(context, GDriveLoginActivity::class.java))
                                    }
                                },
                                enabled = !state.isSyncing,
                                shape = appCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (state.hasOAuthSession) "Drive Folders" else "Links / OAuth",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (state.hasOAuthSession) {
                            OutlinedButton(
                                onClick = { viewModel.syncAll() },
                                enabled = !state.isSyncing,
                                shape = appCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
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

            items(state.folders, key = { it.folderId }) { folder ->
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
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = Color(0xFF34A853),
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = RoundedSans,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.songCount} tracks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.removeFolder(folder.folderId) },
                            enabled = !state.isSyncing
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                        }
                    }
                }
            }

            if (state.isConnected) {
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

    if (showFolderSheet) {
        val sheetState = rememberModalSheetState(skipPartiallyExpanded = true)
        var folderSearch by remember { mutableStateOf("") }

        LaunchedEffect(folderSearch) {
            if (folderSearch.isNotBlank()) {
                viewModel.searchFolders(folderSearch, immediate = false)
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showFolderSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.gdrive_browse_folders),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold
                )

                // My Drive / Shared with me switcher
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DriveBrowseTab.entries.forEach { tab ->
                        val selected = state.browseTab == tab
                        Surface(
                            onClick = {
                                folderSearch = ""
                                viewModel.openBrowseTab(tab)
                            },
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = RoundedSans,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Search ANY folder across entire Google Drive
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = folderSearch,
                        onValueChange = {
                            folderSearch = it
                            if (it.isBlank()) viewModel.searchFolders("", immediate = true)
                        },
                        placeholder = { Text("Search all Drive folders…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { viewModel.searchFolders(folderSearch, immediate = true) }
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = { viewModel.searchFolders(folderSearch, immediate = true) },
                        enabled = !state.isBrowsingFolders
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    }
                }

                // Clickable subfolder breadcrumb path
                if (folderSearch.isBlank() && state.breadcrumbs.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        state.breadcrumbs.forEachIndexed { idx, crumb ->
                            if (idx > 0) {
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                onClick = { viewModel.navigateToBreadcrumb(idx) },
                                shape = CircleShape,
                                color = if (idx == state.breadcrumbs.lastIndex) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    Color.Transparent
                                }
                            ) {
                                Text(
                                    text = crumb.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (state.browseTab == DriveBrowseTab.MY_DRIVE && folderSearch.isBlank()) {
                    FilledTonalButton(
                        onClick = { viewModel.createAndSyncMusicFolder { showFolderSheet = false } },
                        enabled = !state.isSyncing,
                        shape = appCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.gdrive_create_music_folder))
                    }
                }

                if (state.isBrowsingFolders) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        LoadingIndicator(modifier = Modifier.size(28.dp))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.remoteFolders, key = { it.id }) { folder ->
                            Surface(
                                shape = appCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.isSyncing) {
                                        folderSearch = ""
                                        viewModel.openSubfolder(folder)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(0xFF34A853))
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.selectFolder(folder) { showFolderSheet = false }
                                        },
                                        enabled = !state.isSyncing,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = stringResource(R.string.gdrive_use_this_folder),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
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
            title = { Text(stringResource(R.string.gdrive_dashboard_disconnect_title)) },
            text = { Text(stringResource(R.string.gdrive_dashboard_disconnect_body)) },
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
