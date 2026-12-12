package org.dpplayer.android.feature.library.screens

import org.dpplayer.android.core.designsystem.DpBrandMark
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxFolderGlyph
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.model.FolderModel
import org.dpplayer.android.core.model.HistoryEntry
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.SortOrder
import org.dpplayer.android.feature.library.LibraryNavigator
import org.dpplayer.android.feature.library.LibraryTab
import org.dpplayer.android.feature.library.LibraryUiEvent
import org.dpplayer.android.feature.library.LibraryUiState
import org.dpplayer.android.feature.library.LibraryViewModel
import org.dpplayer.android.feature.library.components.LibraryDialogHost
import org.dpplayer.android.feature.library.components.MediaThumbnailBox
import org.dpplayer.android.feature.library.components.SrtBadge

/**
 * Main MX-accurate Home Screen with 4 clean tabs (Local / Music / Recents / Network),
 * zero OTT/ads, compact Local History strip, MX flat Folder rows, and full Multi-Select workflow.
 */
@Composable
fun HomeLibraryScreen(
    viewModel: LibraryViewModel,
    navigator: LibraryNavigator,
    hasStoragePermission: Boolean,
    onRequestPermission: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalMxPalette.current
    val context = LocalContext.current

    LaunchedEffect(hasStoragePermission) {
        if (hasStoragePermission) viewModel.onPermissionGranted()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is LibraryUiEvent.Toast -> Toast.makeText(context, ev.message, Toast.LENGTH_SHORT).show()
                is LibraryUiEvent.RequestConsent -> navigator.onRequestMediaStoreConsent(ev.intentSender, ev.retryAction)
                is LibraryUiEvent.LaunchDirectStream -> navigator.onPlayDirectUrl(ev.url, ev.title, ev.isAudio)
                is LibraryUiEvent.LaunchYouTubeStream -> navigator.onPlayYouTube(ev.info, ev.option)
            }
        }
    }

    val activeFolders = when (state.activeTab) {
        LibraryTab.MUSIC -> state.library.audioFolders
        else -> state.library.videoFolders
    }
    val activeAllItems = when (state.activeTab) {
        LibraryTab.MUSIC -> state.library.allAudio
        else -> state.library.allVideos
    }
    val inSelectionMode = state.hasFolderSelection || state.hasItemSelection

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (inSelectionMode) {
                val totalCount = if (state.hasFolderSelection) activeFolders.size else activeAllItems.size
                val selectedCount = if (state.hasFolderSelection) state.selectedFolderIds.size else state.selectedItemUris.size
                MxSelectionTopBar(
                    selectedCount = selectedCount,
                    totalCount = totalCount,
                    isFolderSelection = state.hasFolderSelection,
                    onClose = viewModel::clearSelections,
                    onPlaySelected = {
                        val queue = if (state.hasFolderSelection) {
                            viewModel.resolveSelectedFolderItems(activeFolders)
                        } else {
                            viewModel.resolveSelectedItems(activeAllItems)
                        }
                        if (queue.isNotEmpty()) {
                            viewModel.clearSelections()
                            navigator.onPlayLocalQueue(queue, 0)
                        }
                    },
                    onProperties = {
                        if (state.hasFolderSelection) {
                            viewModel.openPropertiesForFolders(activeFolders.filter { it.id in state.selectedFolderIds })
                        } else {
                            viewModel.resolveSelectedItems(activeAllItems).firstOrNull()?.let { viewModel.openPropertiesForItem(it) }
                        }
                    },
                    onShare = {
                        val items = if (state.hasFolderSelection) {
                            viewModel.resolveSelectedFolderItems(activeFolders)
                        } else {
                            viewModel.resolveSelectedItems(activeAllItems)
                        }
                        viewModel.clearSelections()
                        navigator.onShareItems(items)
                    },
                    onLockPrivate = {
                        val items = if (state.hasFolderSelection) {
                            viewModel.resolveSelectedFolderItems(activeFolders)
                        } else {
                            viewModel.resolveSelectedItems(activeAllItems)
                        }
                        viewModel.lockItemsInPrivacyVault(items)
                    },
                    onHideFolders = if (state.hasFolderSelection) {
                        { viewModel.hideFolders(state.selectedFolderIds) }
                    } else null,
                    onPlayUsing = if (!state.hasFolderSelection && state.selectedItemUris.size == 1) {
                        {
                            viewModel.resolveSelectedItems(activeAllItems).firstOrNull()?.let {
                                viewModel.clearSelections()
                                navigator.onPlayExternalChooser(it)
                            }
                        }
                    } else null,
                )
            } else {
                HomeTopBar(
                    state = state,
                    onToggleSearch = viewModel::toggleSearch,
                    onQueryChange = viewModel::updateSearchQuery,
                    onSelectViewAll = viewModel::setViewAllVideos,
                    onSelectGrid = viewModel::setGridView,
                    onSelectSort = viewModel::setSortOrder,
                    onToggleAsc = viewModel::toggleSortAscending,
                    onOpenSettings = navigator::onOpenSettings,
                )
            }
        },
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding()) {
                if (inSelectionMode) {
                    val selectedItems = if (state.hasFolderSelection) {
                        viewModel.resolveSelectedFolderItems(activeFolders)
                    } else {
                        viewModel.resolveSelectedItems(activeAllItems)
                    }
                    val allSelected = if (state.hasFolderSelection) {
                        activeFolders.isNotEmpty() && state.selectedFolderIds.size == activeFolders.size
                    } else {
                        activeAllItems.isNotEmpty() && state.selectedItemUris.size == activeAllItems.size
                    }
                    MxSelectionBottomBar(
                        allSelected = allSelected,
                        canRename = !state.hasFolderSelection && state.selectedItemUris.size == 1,
                        onToggleSelectAll = {
                            if (state.hasFolderSelection) viewModel.toggleSelectAllFolders(activeFolders)
                            else viewModel.toggleSelectAllItems(activeAllItems)
                        },
                        onMove = { viewModel.openMoveCopyPicker(selectedItems, move = true) },
                        onCopy = { viewModel.openMoveCopyPicker(selectedItems, move = false) },
                        onAddToPlaylist = { viewModel.openAddToPlaylistDialog(selectedItems) },
                        onRename = {
                            selectedItems.firstOrNull()?.let { viewModel.openRenameDialog(it) }
                        },
                        onDelete = {
                            val label = if (state.hasFolderSelection && state.selectedFolderIds.size == 1) {
                                activeFolders.firstOrNull { it.id in state.selectedFolderIds }?.name ?: "Folder"
                            } else if (selectedItems.size == 1) {
                                selectedItems.first().title
                            } else {
                                "${selectedItems.size} items"
                            }
                            viewModel.openDeleteDialog(selectedItems, label, isFolder = state.hasFolderSelection)
                        },
                    )
                } else {
                    HomeBottomNavBar(
                        activeTab = state.activeTab,
                        onSelectTab = viewModel::selectTab,
                    )
                }
            }
        },
        floatingActionButton = {
            val recent = state.mostRecentHistory
            if (!inSelectionMode && hasStoragePermission && recent != null && !state.searchActive && state.activeTab != LibraryTab.NETWORK) {
                FloatingActionButton(
                    onClick = {
                        val queue = resumeQueue(recent, state.library.findFolder(recent.folderId)?.items.orEmpty())
                        navigator.onPlayLocalQueue(queue.first, queue.second, recent.folderId, explicitResume = true)
                    },
                    shape = CircleShape,
                    containerColor = Color(0xFF200F22),
                    contentColor = Color.White,
                    modifier = Modifier.size(58.dp),
                ) {
                    DpBrandMark(Modifier.size(44.dp), "Resume last video")
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.activeTab == LibraryTab.NETWORK -> {
                    NetworkTabContent(
                        state = state,
                        viewModel = viewModel,
                    )
                }
                !hasStoragePermission -> {
                    PermissionPromptBox(onRequestPermission = onRequestPermission)
                }
                !state.library.loaded -> Unit // The launch animation covers the initial scan.
                state.searchQuery.isNotBlank() -> {
                    val q = state.searchQuery.trim()
                    val pool = if (state.activeTab == LibraryTab.MUSIC) state.library.allAudio else state.library.allVideos
                    val hits = remember(pool, q) {
                        pool.filter {
                            it.displayTitle.contains(q, ignoreCase = true) ||
                                it.artist?.contains(q, ignoreCase = true) == true ||
                                it.folderName.contains(q, ignoreCase = true)
                        }
                    }
                    VideoListOrGrid(
                        items = hits,
                        state = state,
                        showFolderName = true,
                        onItemClick = { item, idx -> viewModel.markItemOpened(item); navigator.onPlayLocalQueue(hits, idx, item.folderId) },
                        onItemLongClick = { viewModel.toggleItemSelection(it.uri) },
                        onItemMenu = viewModel::openVideoActionSheet,
                    )
                }
                state.activeTab == LibraryTab.RECENTS -> {
                    RecentsTabList(
                        state = state,
                        onPlayHistory = { entry ->
                            val folder = state.library.findFolder(entry.folderId)
                            if (folder != null) {
                                val idx = folder.items.indexOfFirst { it.uri == entry.uri }.coerceAtLeast(0)
                                navigator.onPlayLocalQueue(folder.items, idx, folder.id)
                            } else {
                                navigator.onPlayDirectUrl(entry.uri, entry.title, entry.isAudio)
                            }
                        },
                        onRemoveHistory = viewModel::removeFromHistory,
                        onShareHistory = { entry ->
                            state.library.findItem(entry.uri)?.let { navigator.onShareItems(listOf(it)) }
                        },
                        onDeleteHistory = { entry ->
                            state.library.findItem(entry.uri)?.let { viewModel.openDeleteDialog(listOf(it), it.title) }
                        },
                    )
                }
                state.activeTab == LibraryTab.MUSIC -> {
                    if (state.settings.viewAllVideos) {
                        VideoListOrGrid(
                            items = state.library.allAudio,
                            state = state,
                            showFolderName = true,
                            onItemClick = { item, idx -> navigator.onPlayLocalQueue(state.library.allAudio, idx, item.folderId) },
                            onItemLongClick = { viewModel.toggleItemSelection(it.uri) },
                            onItemMenu = viewModel::openVideoActionSheet,
                        )
                    } else {
                        FolderListContent(
                            folders = state.library.audioFolders,
                            history = emptyList(),
                            state = state,
                            emptyText = "No audio files found on this device",
                            onFolderClick = { f ->
                                if (state.hasFolderSelection) viewModel.toggleFolderSelection(f.id)
                                else navigator.onOpenFolder(f.id)
                            },
                            onFolderLongClick = { f -> viewModel.toggleFolderSelection(f.id) },
                            onPlayHistory = {},
                            onRemoveHistory = {},
                            onShareHistory = {},
                            onDeleteHistory = {},
                        )
                    }
                }
                else -> {
                    // Local Videos tab (MX default: Local History strip directly followed by compact MX folders)
                    if (state.settings.viewAllVideos) {
                        VideoListOrGrid(
                            items = state.library.allVideos,
                            state = state,
                            showFolderName = true,
                            onItemClick = { item, idx -> viewModel.markItemOpened(item); navigator.onPlayLocalQueue(state.library.allVideos, idx, item.folderId) },
                            onItemLongClick = { viewModel.toggleItemSelection(it.uri) },
                            onItemMenu = viewModel::openVideoActionSheet,
                        )
                    } else {
                        FolderListContent(
                            folders = state.library.videoFolders,
                            history = if (state.settings.showHistoryStrip) state.history.filter { !it.isAudio } else emptyList(),
                            state = state,
                            emptyText = "No videos found on this device",
                            onFolderClick = { f ->
                                if (state.hasFolderSelection) viewModel.toggleFolderSelection(f.id)
                                else navigator.onOpenFolder(f.id)
                            },
                            onFolderLongClick = { f -> viewModel.toggleFolderSelection(f.id) },
                            onPlayHistory = { entry ->
                                val folder = state.library.findFolder(entry.folderId)
                                if (folder != null) {
                                    val idx = folder.items.indexOfFirst { it.uri == entry.uri }.coerceAtLeast(0)
                                    navigator.onPlayLocalQueue(folder.items, idx, folder.id)
                                } else {
                                    navigator.onPlayDirectUrl(entry.uri, entry.title, entry.isAudio)
                                }
                            },
                            onRemoveHistory = viewModel::removeFromHistory,
                            onShareHistory = { entry ->
                                state.library.findItem(entry.uri)?.let { navigator.onShareItems(listOf(it)) }
                            },
                            onDeleteHistory = { entry ->
                                state.library.findItem(entry.uri)?.let { viewModel.openDeleteDialog(listOf(it), it.title) }
                            },
                        )
                    }
                }
            }
        }
    }

    LibraryDialogHost(state = state, viewModel = viewModel, navigator = navigator)
}

@Composable
private fun HomeTopBar(
    state: LibraryUiState,
    onToggleSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectViewAll: (Boolean) -> Unit,
    onSelectGrid: (Boolean) -> Unit,
    onSelectSort: (SortOrder) -> Unit,
    onToggleAsc: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalMxPalette.current
    var sortMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.searchActive) {
            IconButton(onClick = onToggleSearch) {
                Icon(MxIcons.Back, contentDescription = "Close search", tint = Color.White)
            }
            BasicTextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (state.searchQuery.isEmpty()) {
                        Text("Search videos & music...", color = palette.textSecondary, fontSize = 16.sp)
                    }
                    inner()
                },
            )
            if (state.searchQuery.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(MxIcons.Close, contentDescription = "Clear", tint = Color.White)
                }
            }
        } else {
            val heading = when (state.activeTab) {
                LibraryTab.LOCAL -> "Folders"
                LibraryTab.MUSIC -> "Music"
                LibraryTab.RECENTS -> "Recently Played"
                LibraryTab.NETWORK -> "Network"
            }
            Text(
                text = heading,
                color = if (state.activeTab == LibraryTab.RECENTS) palette.accentText else Color.White,
                fontSize = if (state.activeTab == LibraryTab.RECENTS) 24.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (state.activeTab != LibraryTab.NETWORK) {
                IconButton(onClick = onToggleSearch) {
                    Icon(MxIcons.Search, contentDescription = "Search", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { sortMenuOpen = true }) {
                        Icon(
                            imageVector = if (state.settings.gridView) MxIcons.Grid else MxIcons.List,
                            contentDescription = "View & Sort",
                            tint = Color.White,
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false },
                        containerColor = palette.dialogBg,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Folder view", color = if (!state.settings.viewAllVideos) palette.accent else Color.White) },
                            onClick = { onSelectViewAll(false); sortMenuOpen = false },
                        )
                        DropdownMenuItem(
                            text = { Text("All files", color = if (state.settings.viewAllVideos) palette.accent else Color.White) },
                            onClick = { onSelectViewAll(true); sortMenuOpen = false },
                        )
                        HorizontalDivider(color = palette.divider)
                        DropdownMenuItem(
                            text = { Text("List layout", color = if (!state.settings.gridView) palette.accent else Color.White) },
                            onClick = { onSelectGrid(false); sortMenuOpen = false },
                        )
                        DropdownMenuItem(
                            text = { Text("Grid layout", color = if (state.settings.gridView) palette.accent else Color.White) },
                            onClick = { onSelectGrid(true); sortMenuOpen = false },
                        )
                        HorizontalDivider(color = palette.divider)
                        SortOrder.entries.take(4).forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Sort: ${order.label}",
                                        color = if (state.settings.sortOrder == order) palette.accent else Color.White,
                                    )
                                },
                                onClick = { onSelectSort(order); sortMenuOpen = false },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (state.settings.sortAscending) "Order: Ascending" else "Order: Descending",
                                    color = palette.accent,
                                )
                            },
                            onClick = { onToggleAsc(); sortMenuOpen = false },
                        )
                    }
                }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(MxIcons.Settings, contentDescription = "Settings", tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderListContent(
    folders: List<FolderModel>,
    history: List<HistoryEntry>,
    state: LibraryUiState,
    emptyText: String,
    onFolderClick: (FolderModel) -> Unit,
    onFolderLongClick: (FolderModel) -> Unit,
    onPlayHistory: (HistoryEntry) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onShareHistory: (HistoryEntry) -> Unit,
    onDeleteHistory: (HistoryEntry) -> Unit,
) {
    val palette = LocalMxPalette.current
    val rowHeightDp = state.settings.effectiveFolderRowDp()
    val scale = (rowHeightDp / 62f).coerceIn(0.85f, 1.35f)
    val historyScale = state.settings.effectiveHistoryScale()
    val cardWidthDp = (164f * historyScale).dp
    val cardHeightDp = (cardWidthDp.value * 9f / 16f).dp

    if (folders.isEmpty() && history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = palette.textSecondary, fontSize = 15.sp)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        // Compact MX Local History strip (no shortcut bar above it, no title pill above it)
        if (history.isNotEmpty()) {
            item(key = "local_history_strip") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(history, key = { it.uri }) { entry ->
                        var menuOpen by remember(entry.uri) { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .width(cardWidthDp)
                                .clickable { onPlayHistory(entry) },
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(cardWidthDp)
                                    .height(cardHeightDp),
                            ) {
                                MediaThumbnailBox(
                                    uri = entry.uri,
                                    isAudio = entry.isAudio,
                                    durationMs = entry.durationMs,
                                    progressFraction = entry.progressFraction,
                                    showThumbnails = state.settings.showThumbnails,
                                    framePositionMs = entry.positionMs,
                                    cornerRadius = 10.dp,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                                    IconButton(
                                        onClick = { menuOpen = true },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(MxIcons.MoreVert, contentDescription = "Options", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                        containerColor = palette.dialogBg,
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Remove from history", color = Color.White) },
                                            onClick = { menuOpen = false; onRemoveHistory(entry.uri) },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Share", color = Color.White) },
                                            onClick = { menuOpen = false; onShareHistory(entry) },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = palette.badgeRed) },
                                            onClick = { menuOpen = false; onDeleteHistory(entry) },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = entry.title,
                                color = Color.White,
                                fontSize = (12f * historyScale.coerceIn(0.9f, 1.15f)).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Compact MX flat folder rows
        items(folders, key = { it.id }) { folder ->
            val selected = folder.id in state.selectedFolderIds
            val countWord = if (folder.isAudio) {
                if (folder.itemCount == 1) "1 song" else "${folder.itemCount} songs"
            } else {
                if (folder.itemCount == 1) "1 video" else "${folder.itemCount} videos"
            }
            val subText = if (state.settings.showFolderSize) {
                "$countWord  ·  ${MediaFormatters.formatSize(folder.totalSizeBytes)}"
            } else {
                countWord
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeightDp.dp)
                    .background(if (selected) Color(0x283B82F6) else Color.Transparent)
                    .combinedClickable(
                        onClick = { onFolderClick(folder) },
                        onLongClick = { onFolderLongClick(folder) },
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MxFolderGlyph(
                    folderName = folder.name,
                    isAudio = folder.isAudio,
                    newCount = folder.newUnplayedCount,
                    selected = selected,
                    selectionMode = state.hasFolderSelection,
                    scale = scale,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        color = if (folder.isLastPlayed) palette.accentText else Color.White,
                        fontSize = (15f * scale.coerceIn(0.92f, 1.2f)).sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subText,
                        color = palette.textSecondary,
                        fontSize = (12f * scale.coerceIn(0.92f, 1.18f)).sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListOrGrid(
    items: List<MediaItemModel>,
    state: LibraryUiState,
    showFolderName: Boolean,
    onItemClick: (MediaItemModel, Int) -> Unit,
    onItemLongClick: (MediaItemModel) -> Unit,
    onItemMenu: (MediaItemModel) -> Unit,
) {
    val palette = LocalMxPalette.current
    val historyMap = remember(state.history) { state.history.associateBy { it.uri } }
    val lastPlayedUri = state.mostRecentHistory?.uri

    if (items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No media files found", color = palette.textSecondary, fontSize = 15.sp)
        }
        return
    }

    if (state.settings.gridView) {
        val cols = state.settings.gridColumns.coerceIn(2, 4)
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items.size, key = { items[it].uri }) { idx ->
                val item = items[idx]
                val hist = historyMap[item.uri]
                val selected = item.uri in state.selectedItemUris
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { onItemClick(item, idx) },
                            onLongClick = { onItemLongClick(item) },
                        ),
                ) {
                    MediaThumbnailBox(
                        uri = item.uri,
                        isAudio = item.isAudio,
                        durationMs = item.durationMs,
                        progressFraction = hist?.progressFraction ?: 0f,
                        showThumbnails = state.settings.showThumbnails,
                        framePositionMs = hist?.positionMs ?: 0L,
                        selected = selected,
                        isNew = item.isNew,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.displayTitle,
                        color = if (item.uri == lastPlayedUri) palette.accentText else Color.White,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            items(items.size, key = { items[it].uri }) { idx ->
                val item = items[idx]
                val hist = historyMap[item.uri]
                val selected = item.uri in state.selectedItemUris
                val metaParts = buildList {
                    if (item.isAudio && !item.artist.isNullOrBlank()) add(item.artist!!)
                    if (item.resolutionBadge.isNotEmpty()) add(item.resolutionBadge)
                    add(MediaFormatters.formatSize(item.sizeBytes))
                    if (showFolderName && item.folderName.isNotBlank()) add(item.folderName)
                }.joinToString("  ·  ")

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (selected) Color(0x283B82F6) else Color.Transparent)
                        .combinedClickable(
                            onClick = { onItemClick(item, idx) },
                            onLongClick = { onItemLongClick(item) },
                        )
                        .padding(start = 14.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MediaThumbnailBox(
                        uri = item.uri,
                        isAudio = item.isAudio,
                        durationMs = item.durationMs,
                        progressFraction = hist?.progressFraction ?: 0f,
                        showThumbnails = state.settings.showThumbnails,
                        framePositionMs = hist?.positionMs ?: 0L,
                        selected = selected,
                        isNew = item.isNew,
                        modifier = Modifier.size(width = 114.dp, height = 64.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayTitle,
                            color = if (item.uri == lastPlayedUri) palette.accentText else Color.White,
                            fontSize = 15.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (item.hasExternalSubtitle && state.settings.showSrtBadge) {
                                SrtBadge()
                            }
                            Text(
                                text = metaParts,
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { onItemMenu(item) }) {
                        Icon(MxIcons.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentsTabList(
    state: LibraryUiState,
    onPlayHistory: (HistoryEntry) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onShareHistory: (HistoryEntry) -> Unit,
    onDeleteHistory: (HistoryEntry) -> Unit,
) {
    val palette = LocalMxPalette.current
    if (state.history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nothing played yet", color = palette.textSecondary, fontSize = 15.sp)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        items(state.history, key = { it.uri }) { entry ->
            var menuOpen by remember(entry.uri) { mutableStateOf(false) }
            val matchedItem = state.library.findItem(entry.uri)
            val sizeBytes = entry.sizeBytes.takeIf { it > 0L } ?: matchedItem?.sizeBytes ?: 0L

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlayHistory(entry) }
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MediaThumbnailBox(
                    uri = entry.uri,
                    isAudio = entry.isAudio,
                    durationMs = entry.durationMs,
                    progressFraction = entry.progressFraction,
                    showThumbnails = state.settings.showThumbnails,
                    framePositionMs = entry.positionMs,
                    cornerRadius = 14.dp,
                    verboseDuration = true,
                    modifier = Modifier.size(width = 148.dp, height = 84.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF2B2B2E))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = if (sizeBytes > 0L) MediaFormatters.formatSize(sizeBytes) else MediaFormatters.formatTime(entry.positionMs),
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(MxIcons.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = palette.dialogBg,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Remove from history", color = Color.White) },
                            onClick = { menuOpen = false; onRemoveHistory(entry.uri) },
                        )
                        if (matchedItem != null) {
                            DropdownMenuItem(
                                text = { Text("Share", color = Color.White) },
                                onClick = { menuOpen = false; onShareHistory(entry) },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = palette.badgeRed) },
                                onClick = { menuOpen = false; onDeleteHistory(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Exact MX Multi-Select Top Bar ("X   N / M Selected   ▶   ⓘ   ⋮"). */
@Composable
fun MxSelectionTopBar(
    selectedCount: Int,
    totalCount: Int,
    isFolderSelection: Boolean,
    onClose: () -> Unit,
    onPlaySelected: () -> Unit,
    onProperties: () -> Unit,
    onShare: () -> Unit,
    onLockPrivate: () -> Unit,
    onHideFolders: (() -> Unit)? = null,
    onPlayUsing: (() -> Unit)? = null,
) {
    val palette = LocalMxPalette.current
    var overflowOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(MxIcons.Close, contentDescription = "Cancel selection", tint = Color.White)
        }
        Text(
            text = "$selectedCount / $totalCount Selected",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .weight(1f)
                .padding(start = 6.dp),
        )
        IconButton(onClick = onPlaySelected) {
            Icon(MxIcons.Play, contentDescription = "Play selected", tint = Color.White)
        }
        IconButton(onClick = onProperties) {
            Icon(MxIcons.Info, contentDescription = "Properties", tint = Color.White)
        }
        Box {
            IconButton(onClick = { overflowOpen = true }) {
                Icon(MxIcons.MoreVert, contentDescription = "More actions", tint = Color.White)
            }
            DropdownMenu(
                expanded = overflowOpen,
                onDismissRequest = { overflowOpen = false },
                containerColor = palette.dialogBg,
            ) {
                if (onPlayUsing != null) {
                    DropdownMenuItem(
                        text = { Text("Play using...", color = Color.White) },
                        onClick = { overflowOpen = false; onPlayUsing() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Share", color = Color.White) },
                    onClick = { overflowOpen = false; onShare() },
                )
                DropdownMenuItem(
                    text = { Text("Lock in Private Folder", color = Color.White) },
                    onClick = { overflowOpen = false; onLockPrivate() },
                )
                if (isFolderSelection && onHideFolders != null) {
                    DropdownMenuItem(
                        text = { Text("Hide", color = Color.White) },
                        onClick = { overflowOpen = false; onHideFolders() },
                    )
                }
            }
        }
    }
}

/** Exact MX Multi-Select Bottom Action Bar (Select All | Move | Copy | Add to Playlist | Rename | Delete). */
@Composable
fun MxSelectionBottomBar(
    allSelected: Boolean,
    canRename: Boolean,
    onToggleSelectAll: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMxPalette.current
    HorizontalDivider(color = palette.divider)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0A0A0C))
            .height(56.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggleSelectAll) {
            Icon(
                imageVector = MxIcons.Check,
                contentDescription = if (allSelected) "Deselect all" else "Select all",
                tint = if (allSelected) palette.accent else Color.White,
            )
        }
        IconButton(onClick = onMove) {
            Icon(MxIcons.Move, contentDescription = "Move", tint = Color.White)
        }
        IconButton(onClick = onCopy) {
            Icon(MxIcons.Copy, contentDescription = "Copy", tint = Color.White)
        }
        IconButton(onClick = onAddToPlaylist) {
            Icon(MxIcons.PlaylistAdd, contentDescription = "Add to playlist", tint = Color.White)
        }
        IconButton(onClick = onRename, enabled = canRename) {
            Icon(
                MxIcons.Customise,
                contentDescription = "Rename",
                tint = if (canRename) Color.White else palette.textTertiary,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(MxIcons.Delete, contentDescription = "Delete", tint = Color.White)
        }
    }
}

@Composable
private fun HomeBottomNavBar(
    activeTab: LibraryTab,
    onSelectTab: (LibraryTab) -> Unit,
) {
    val palette = LocalMxPalette.current
    HorizontalDivider(color = palette.divider)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background)
            .height(60.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LibraryTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val icon = when (tab) {
                LibraryTab.LOCAL -> MxIcons.Folder
                LibraryTab.MUSIC -> MxIcons.MusicNote
                LibraryTab.RECENTS -> MxIcons.History
                LibraryTab.NETWORK -> MxIcons.Network
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // MX top blue indicator bar on active tab
                Box(
                    modifier = Modifier
                        .width(26.dp)
                        .height(2.5.dp)
                        .background(if (selected) palette.accent else Color.Transparent),
                )
                Spacer(Modifier.height(5.dp))
                Icon(
                    imageVector = icon,
                    contentDescription = tab.label,
                    tint = if (selected) palette.accent else palette.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tab.label,
                    color = if (selected) palette.accent else palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun PermissionPromptBox(onRequestPermission: () -> Unit) {
    val palette = LocalMxPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        DpBrandMark(Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Allow media access",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "DP Player needs access to your device videos and audio files to list folders and play offline.",
            color = palette.textSecondary,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(20.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(palette.actionColor)
                .clickable(onClick = onRequestPermission)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text("Grant Access", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

/** A missing or filtered folder must never turn Resume into playback of its first item. */
internal fun resumeQueue(
    recent: org.dpplayer.android.core.model.HistoryEntry,
    folder: List<MediaItemModel>,
): Pair<List<MediaItemModel>, Int> {
    val index = folder.indexOfFirst { it.uri == recent.uri }
    return if (index >= 0) folder to index else listOf(MediaItemModel(
        uri = recent.uri, title = recent.title, isAudio = recent.isAudio, isNetwork = recent.isNetwork,
    )) to 0
}
