package com.pixel.player.presentation.screens

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixel.player.R
import com.pixel.player.data.model.Song
import com.pixel.player.data.service.player.VideoPlaybackBridge
import com.pixel.player.presentation.components.MiniPlayerHeight
import com.pixel.player.presentation.components.screenContentPadding
import com.pixel.player.presentation.viewmodel.PlayerViewModel
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.utils.formatDuration
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lightweight on-device video metadata mapped cleanly onto PixelPlayer's native [Song] model. */
internal data class DeviceVideoItem(
    val mediaStoreId: Long,
    val song: Song,
    val folderName: String,
    val resolutionLabel: String?,
    val sizeBytes: Long,
)

private enum class VideoViewMode { GRID, COMPACT_GRID, LIST }

private enum class VideoSortMode(val labelRes: Int) {
    NEWEST(R.string.videos_sort_newest),
    TITLE(R.string.videos_sort_title),
    DURATION(R.string.videos_sort_duration),
    SIZE(R.string.videos_sort_size),
}

private const val VIDEO_TAB_PREFS = "video_tab_prefs"
private const val KEY_VIDEO_VIEW_MODE = "view_mode"
private const val KEY_VIDEO_SORT_MODE = "sort_mode"

private object VideoThumbnailCache {
    // 20 MB LRU (~100+ crisp 360x204 thumbnails) prevents repeated disk re-decoding while scrolling
    // large video libraries on high-density tablets like Xiaomi Pad 8.
    private const val MAX_BYTES = 20 * 1024 * 1024
    private val cache = object : LruCache<Long, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(context: Context, videoId: Long): Bitmap? {
        cache.get(videoId)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(videoId)?.let { return@withContext it }
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoId)
            val bitmap = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(uri, Size(360, 204), null)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver,
                        videoId,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null
                    )
                }
            }.getOrNull()
            if (bitmap != null) {
                cache.put(videoId, bitmap)
            }
            bitmap
        }
    }
}

private fun requiredVideoPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun hasVideoPermission(context: Context): Boolean {
    if (ContextCompat.checkSelfPermission(context, requiredVideoPermission()) == PackageManager.PERMISSION_GRANTED) {
        return true
    }
    // Support Android 14+ (API 34+) "Select photos and videos" partial media grant.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        ) == PackageManager.PERMISSION_GRANTED
    }
    return false
}

private fun formatVideoSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.0f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

private suspend fun queryDeviceVideos(context: Context): List<DeviceVideoItem> = withContext(Dispatchers.IO) {
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.TITLE,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.MIME_TYPE,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.DATE_ADDED,
        MediaStore.Video.Media.DATE_MODIFIED,
        MediaStore.Video.Media.DATA,
    )
    val items = ArrayList<DeviceVideoItem>()
    runCatching {
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Video.Media.DURATION} > 0",
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeIdx = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val wIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val hIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val bucketIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val modIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val dataIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                val rawTitle = cursor.getString(titleIdx)?.takeIf { it.isNotBlank() }
                    ?: cursor.getString(nameIdx)?.substringBeforeLast('.')
                    ?: "Video"
                val duration = cursor.getLong(durIdx).coerceAtLeast(0L)
                val sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                val mimeType = cursor.getString(mimeIdx)?.takeIf { it.isNotBlank() } ?: "video/mp4"
                val width = cursor.getInt(wIdx)
                val height = cursor.getInt(hIdx)
                val folder = cursor.getString(bucketIdx)?.takeIf { it.isNotBlank() } ?: "Videos"
                val dateAdded = cursor.getLong(addedIdx)
                val dateModified = cursor.getLong(modIdx)
                val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""

                val resolution = if (width > 0 && height > 0) {
                    val shortSide = minOf(width, height)
                    when {
                        shortSide >= 2100 -> "4K"
                        shortSide >= 1400 -> "1440p"
                        shortSide >= 1000 -> "1080p"
                        shortSide >= 700 -> "720p"
                        shortSide >= 460 -> "480p"
                        else -> "${shortSide}p"
                    }
                } else {
                    null
                }

                val song = Song(
                    id = "video:$id",
                    title = rawTitle,
                    artist = folder,
                    artistId = -id,
                    album = resolution ?: folder,
                    albumId = -id,
                    path = path,
                    contentUriString = uri.toString(),
                    albumArtUriString = null,
                    duration = duration,
                    dateAdded = dateAdded,
                    dateModified = dateModified,
                    mimeType = mimeType,
                    bitrate = null,
                    sampleRate = null,
                )
                items.add(
                    DeviceVideoItem(
                        mediaStoreId = id,
                        song = song,
                        folderName = folder,
                        resolutionLabel = resolution,
                        sizeBytes = sizeBytes,
                    )
                )
            }
        }
    }
    items
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryVideosTab(
    playerViewModel: PlayerViewModel,
    bottomBarHeight: Dp,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(VIDEO_TAB_PREFS, Context.MODE_PRIVATE)
    }
    val stableState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    val resumePositions by playerViewModel.trackResumePositions.collectAsStateWithLifecycle()
    val currentSongId = stableState.currentSong?.id

    var permissionGranted by remember { mutableStateOf(hasVideoPermission(context)) }
    var videos by remember { mutableStateOf<List<DeviceVideoItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var viewMode by rememberSaveable {
        val saved = prefs.getString(KEY_VIDEO_VIEW_MODE, null)
        mutableStateOf(
            VideoViewMode.entries.firstOrNull { it.name == saved } ?: VideoViewMode.GRID
        )
    }
    var sortMode by rememberSaveable {
        val saved = prefs.getString(KEY_VIDEO_SORT_MODE, null)
        mutableStateOf(
            VideoSortMode.entries.firstOrNull { it.name == saved } ?: VideoSortMode.NEWEST
        )
    }
    var selectedFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted || hasVideoPermission(context)
        if (permissionGranted) refreshNonce++
    }

    val openVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            playerViewModel.playExternalUri(uri)
        }
    }

    LaunchedEffect(permissionGranted, refreshNonce) {
        if (!permissionGranted) {
            videos = emptyList()
            return@LaunchedEffect
        }
        isLoading = true
        videos = queryDeviceVideos(context)
        isLoading = false
    }

    val folderCounts = remember(videos) {
        videos.groupingBy { it.folderName }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    // Clear folder filter if that folder disappears after a refresh.
    LaunchedEffect(folderCounts, selectedFolder) {
        if (selectedFolder != null && folderCounts.none { it.first == selectedFolder }) {
            selectedFolder = null
        }
    }

    val filteredSortedVideos = remember(videos, selectedFolder, searchQuery, sortMode) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        val filtered = videos.filter { item ->
            val folderOk = selectedFolder == null || item.folderName == selectedFolder
            val searchOk = q.isEmpty() ||
                item.song.title.lowercase(Locale.getDefault()).contains(q) ||
                item.folderName.lowercase(Locale.getDefault()).contains(q)
            folderOk && searchOk
        }
        when (sortMode) {
            VideoSortMode.NEWEST -> filtered
            VideoSortMode.TITLE -> filtered.sortedBy { it.song.title.lowercase(Locale.getDefault()) }
            VideoSortMode.DURATION -> filtered.sortedByDescending { it.song.duration }
            VideoSortMode.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    val defaultQueueName = stringResource(R.string.library_tab_videos)
    val activeQueueName = selectedFolder ?: defaultQueueName

    if (!permissionGranted) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp)
                .padding(bottom = bottomBarHeight + MiniPlayerHeight),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.videos_permission_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.videos_permission_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = RoundedSans,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { permissionLauncher.launch(requiredVideoPermission()) },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.videos_permission_allow),
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    FilledTonalButton(
                        onClick = { openVideoPicker.launch(arrayOf("video/*")) },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.videos_open_file),
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = { refreshNonce++ },
        modifier = Modifier.fillMaxSize()
    ) {
        if (!isLoading && videos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = bottomBarHeight + MiniPlayerHeight),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = stringResource(R.string.lib_empty_videos_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.lib_empty_videos_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    FilledTonalButton(
                        onClick = { openVideoPicker.launch(arrayOf("video/*")) },
                        shape = CircleShape
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.videos_open_file), fontFamily = RoundedSans)
                    }
                }
            }
        } else {
            val allVideoSongs = remember(filteredSortedVideos) { filteredSortedVideos.map { it.song } }
            val gridColumns = when (viewMode) {
                VideoViewMode.GRID -> GridCells.Adaptive(minSize = 230.dp)
                VideoViewMode.COMPACT_GRID -> GridCells.Adaptive(minSize = 152.dp)
                VideoViewMode.LIST -> GridCells.Fixed(1)
            }
            val itemSpacing = when (viewMode) {
                VideoViewMode.GRID -> 12.dp
                VideoViewMode.COMPACT_GRID -> 10.dp
                VideoViewMode.LIST -> 8.dp
            }

            LazyVerticalGrid(
                columns = gridColumns,
                contentPadding = screenContentPadding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomBarHeight + MiniPlayerHeight + ListExtraBottomGap
                ),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "videos_header_bar") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.videos_count_label, filteredSortedVideos.size),
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = RoundedSans,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Expandable in-tab search button
                                Surface(
                                    onClick = {
                                        isSearchExpanded = !isSearchExpanded
                                        if (!isSearchExpanded) searchQuery = ""
                                    },
                                    shape = CircleShape,
                                    color = if (isSearchExpanded || searchQuery.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isSearchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.videos_search_hint),
                                        tint = if (isSearchExpanded || searchQuery.isNotEmpty()) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .size(18.dp)
                                    )
                                }

                                // Sort selector pill + dropdown
                                Box {
                                    Surface(
                                        onClick = { showSortMenu = true },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = stringResource(sortMode.labelRes),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = RoundedSans,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false }
                                    ) {
                                        VideoSortMode.entries.forEach { option ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = stringResource(option.labelRes),
                                                        fontFamily = RoundedSans
                                                    )
                                                },
                                                trailingIcon = if (option == sortMode) {
                                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                                } else {
                                                    null
                                                },
                                                onClick = {
                                                    sortMode = option
                                                    prefs.edit().putString(KEY_VIDEO_SORT_MODE, option.name).apply()
                                                    showSortMenu = false
                                                }
                                            )
                                        }
                                    }
                                }

                                // View mode cycle button (Grid -> Compact Grid -> List)
                                Surface(
                                    onClick = {
                                        val all = VideoViewMode.entries
                                        val next = all[(all.indexOf(viewMode) + 1) % all.size]
                                        viewMode = next
                                        prefs.edit().putString(KEY_VIDEO_VIEW_MODE, next.name).apply()
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Icon(
                                        imageVector = when (viewMode) {
                                            VideoViewMode.GRID -> Icons.Rounded.GridView
                                            VideoViewMode.COMPACT_GRID -> Icons.Rounded.ViewModule
                                            VideoViewMode.LIST -> Icons.AutoMirrored.Rounded.ViewList
                                        },
                                        contentDescription = stringResource(R.string.videos_view_mode_cd),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .size(18.dp)
                                    )
                                }

                                // Open any video file via system document picker
                                Surface(
                                    onClick = { openVideoPicker.launch(arrayOf("video/*")) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderOpen,
                                            contentDescription = stringResource(R.string.videos_open_file),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.videos_open_file),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = RoundedSans,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        // Expandable live search box
                        AnimatedVisibility(
                            visible = isSearchExpanded,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.videos_search_hint),
                                        fontFamily = RoundedSans
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                                },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Horizontal folder filter chips when multiple video folders exist
                        if (folderCounts.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoFolderFilterChip(
                                    label = stringResource(R.string.videos_filter_all),
                                    count = videos.size,
                                    selected = selectedFolder == null,
                                    onClick = { selectedFolder = null }
                                )
                                folderCounts.forEach { (folder, count) ->
                                    VideoFolderFilterChip(
                                        label = folder,
                                        count = count,
                                        selected = selectedFolder == folder,
                                        onClick = {
                                            selectedFolder = if (selectedFolder == folder) null else folder
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                items(items = filteredSortedVideos, key = { it.mediaStoreId }) { item ->
                    val savedMs = resumePositions[item.song.id] ?: 0L
                    val resumeFraction = if (
                        item.song.duration > 10_000L &&
                        savedMs >= 5_000L &&
                        savedMs < item.song.duration - 5_000L
                    ) {
                        (savedMs.toFloat() / item.song.duration.toFloat()).coerceIn(0.03f, 0.97f)
                    } else {
                        null
                    }

                    val onPlayFullscreen = {
                        playerViewModel.showAndPlaySong(
                            song = item.song,
                            contextSongs = allVideoSongs,
                            queueName = activeQueueName
                        )
                        // Open Fullscreen Video directly without expanding the orange audio sheet.
                        playerViewModel.collapsePlayerSheetImmediately()
                        VideoPlaybackBridge.openFullscreen()
                    }
                    val onPlayAudioOnly = {
                        playerViewModel.showAndPlaySong(
                            song = item.song,
                            contextSongs = allVideoSongs,
                            queueName = activeQueueName
                        )
                        playerViewModel.collapsePlayerSheetImmediately()
                        VideoPlaybackBridge.closeFullscreen(rememberCompactCard = false)
                    }
                    val onPlayNext = { playerViewModel.addSongNextToQueue(item.song) }
                    val onAddToQueue = { playerViewModel.addSongToQueue(item.song) }

                    when (viewMode) {
                        VideoViewMode.LIST -> {
                            VideoListRow(
                                item = item,
                                isPlayingCurrent = item.song.id == currentSongId,
                                resumeFraction = resumeFraction,
                                resumePositionMs = savedMs,
                                onClick = onPlayFullscreen,
                                onPlayAudioOnly = onPlayAudioOnly,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                            )
                        }
                        VideoViewMode.COMPACT_GRID -> {
                            VideoLibraryCard(
                                item = item,
                                isPlayingCurrent = item.song.id == currentSongId,
                                compact = true,
                                resumeFraction = resumeFraction,
                                onClick = onPlayFullscreen,
                                onPlayAudioOnly = onPlayAudioOnly,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                            )
                        }
                        VideoViewMode.GRID -> {
                            VideoLibraryCard(
                                item = item,
                                isPlayingCurrent = item.song.id == currentSongId,
                                compact = false,
                                resumeFraction = resumeFraction,
                                onClick = onPlayFullscreen,
                                onPlayAudioOnly = onPlayAudioOnly,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoFolderFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = RoundedSans,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = RoundedSans,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun VideoItemOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPlayFullscreen: () -> Unit,
    onPlayAudioOnly: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.videos_action_play_fullscreen), fontFamily = RoundedSans) },
            leadingIcon = { Icon(Icons.Rounded.Fullscreen, contentDescription = null) },
            onClick = {
                onDismiss()
                onPlayFullscreen()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.videos_action_play_audio_only), fontFamily = RoundedSans) },
            leadingIcon = { Icon(Icons.Rounded.Headphones, contentDescription = null) },
            onClick = {
                onDismiss()
                onPlayAudioOnly()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.videos_action_play_next), fontFamily = RoundedSans) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null) },
            onClick = {
                onDismiss()
                onPlayNext()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.videos_action_add_queue), fontFamily = RoundedSans) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
            onClick = {
                onDismiss()
                onAddToQueue()
            }
        )
    }
}

@Composable
private fun VideoLibraryCard(
    item: DeviceVideoItem,
    isPlayingCurrent: Boolean,
    compact: Boolean,
    resumeFraction: Float?,
    onClick: () -> Unit,
    onPlayAudioOnly: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = item.mediaStoreId) {
        value = VideoThumbnailCache.load(context, item.mediaStoreId)
    }
    var menuExpanded by remember { mutableStateOf(false) }

    val cardRadius = if (compact) 18.dp else 22.dp

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(cardRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (isPlayingCurrent) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        ),
        border = if (isPlayingCurrent) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumbnail
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(if (compact) 28.dp else 36.dp)
                    )
                }

                // Subtle bottom scrim so duration pill and progress bar stay crisp over bright frames.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 34.dp else 44.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                            )
                        )
                )

                // Center subtle play badge
                Box(
                    modifier = Modifier
                        .size(if (compact) 32.dp else 40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isPlayingCurrent) MaterialTheme.colorScheme.primary
                            else Color.Black.copy(alpha = 0.52f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (isPlayingCurrent) MaterialTheme.colorScheme.onPrimary else Color.White,
                        modifier = Modifier.size(if (compact) 19.dp else 24.dp)
                    )
                }

                // Resolution badge (top-end)
                item.resolutionLabel?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = Color.Black.copy(alpha = 0.66f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 6.dp else 8.dp)
                    ) {
                        Text(
                            text = res,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }

                // Duration badge (bottom-end)
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = Color.Black.copy(alpha = 0.74f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = if (compact) 6.dp else 8.dp,
                            bottom = if (resumeFraction != null) 8.dp else (if (compact) 6.dp else 8.dp)
                        )
                ) {
                    Text(
                        text = formatDuration(item.song.duration),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                // Watched / Resume progress strip along thumbnail bottom edge
                if (resumeFraction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomStart)
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(resumeFraction)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (compact) 10.dp else 14.dp,
                        end = 4.dp,
                        top = if (compact) 7.dp else 10.dp,
                        bottom = if (compact) 7.dp else 10.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.song.title,
                        style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = if (isPlayingCurrent) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = remember(item.folderName, item.sizeBytes) {
                        val sizeStr = formatVideoSize(item.sizeBytes)
                        if (sizeStr.isNotEmpty() && !compact) "${item.folderName} · $sizeStr" else item.folderName
                    }
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = RoundedSans,
                        color = if (isPlayingCurrent) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    VideoItemOverflowMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onPlayFullscreen = onClick,
                        onPlayAudioOnly = onPlayAudioOnly,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoListRow(
    item: DeviceVideoItem,
    isPlayingCurrent: Boolean,
    resumeFraction: Float?,
    resumePositionMs: Long,
    onClick: () -> Unit,
    onPlayAudioOnly: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = item.mediaStoreId) {
        value = VideoThumbnailCache.load(context, item.mediaStoreId)
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPlayingCurrent) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        ),
        border = if (isPlayingCurrent) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumbnail
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(24.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.74f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 4.dp, bottom = if (resumeFraction != null) 6.dp else 4.dp)
                ) {
                    Text(
                        text = formatDuration(item.song.duration),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }

                if (resumeFraction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomStart)
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(resumeFraction)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.song.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = if (isPlayingCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val subtitle = remember(item.folderName, item.sizeBytes) {
                        val sizeStr = formatVideoSize(item.sizeBytes)
                        if (sizeStr.isNotEmpty()) "${item.folderName} · $sizeStr" else item.folderName
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = RoundedSans,
                        color = if (isPlayingCurrent) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.resolutionLabel?.let { res ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        ) {
                            Text(
                                text = res,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = RoundedSans,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (resumeFraction != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = formatDuration(resumePositionMs),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = RoundedSans,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                VideoItemOverflowMenu(
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onPlayFullscreen = onClick,
                    onPlayAudioOnly = onPlayAudioOnly,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                )
            }
        }
    }
}
