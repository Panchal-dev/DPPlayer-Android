package org.dpplayer.android.feature.library.screens

import org.dpplayer.android.core.designsystem.DpBrandMark
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.model.SortOrder
import org.dpplayer.android.feature.library.LibraryNavigator
import org.dpplayer.android.feature.library.LibraryUiEvent
import org.dpplayer.android.feature.library.LibraryViewModel
import org.dpplayer.android.feature.library.components.LibraryDialogHost

/** Videos or Songs inside a single folder (mx_02) with SRT badge, search, sort/grid & MX multi-select. */
@Composable
fun FolderDetailScreen(
    folderId: String,
    viewModel: LibraryViewModel,
    navigator: LibraryNavigator,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalMxPalette.current
    val context = LocalContext.current
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sortMenuOpen by remember { mutableStateOf(false) }

    DisposableEffect(folderId) {
        onDispose { viewModel.clearSelections() }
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

    val folder = state.library.findFolder(folderId)
    val allItems = folder?.items.orEmpty()
    val visibleItems = remember(allItems, query) {
        val q = query.trim()
        if (q.isEmpty()) allItems else allItems.filter { it.displayTitle.contains(q, ignoreCase = true) }
    }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (state.hasItemSelection) {
                MxSelectionTopBar(
                    selectedCount = state.selectedItemUris.size,
                    totalCount = visibleItems.size,
                    isFolderSelection = false,
                    onClose = viewModel::clearSelections,
                    onPlaySelected = {
                        val chosen = viewModel.resolveSelectedItems(visibleItems)
                        if (chosen.isNotEmpty()) {
                            viewModel.clearSelections()
                            navigator.onPlayLocalQueue(chosen, 0, folderId)
                        }
                    },
                    onProperties = {
                        viewModel.resolveSelectedItems(visibleItems).firstOrNull()?.let { viewModel.openPropertiesForItem(it) }
                    },
                    onShare = {
                        val chosen = viewModel.resolveSelectedItems(visibleItems)
                        viewModel.clearSelections()
                        navigator.onShareItems(chosen)
                    },
                    onLockPrivate = {
                        viewModel.lockItemsInPrivacyVault(viewModel.resolveSelectedItems(visibleItems))
                    },
                    onPlayUsing = if (state.selectedItemUris.size == 1) {
                        {
                            viewModel.resolveSelectedItems(visibleItems).firstOrNull()?.let {
                                viewModel.clearSelections()
                                navigator.onPlayExternalChooser(it)
                            }
                        }
                    } else null,
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.background)
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        if (searchOpen) {
                            searchOpen = false
                            query = ""
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White)
                    }
                    if (searchOpen) {
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (query.isEmpty()) Text("Filter in folder...", color = palette.textSecondary, fontSize = 16.sp)
                                inner()
                            },
                        )
                    } else {
                        Text(
                            text = folder?.name ?: "Folder",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 6.dp),
                        )
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(MxIcons.Search, contentDescription = "Search", tint = Color.White)
                        }
                        Box {
                            IconButton(onClick = { sortMenuOpen = true }) {
                                Icon(
                                    imageVector = if (state.settings.gridView) MxIcons.Grid else MxIcons.List,
                                    contentDescription = "Layout & Sort",
                                    tint = Color.White,
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false },
                                containerColor = palette.dialogBg,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("List", color = if (!state.settings.gridView) palette.accent else Color.White) },
                                    onClick = { viewModel.setGridView(false); sortMenuOpen = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("Grid", color = if (state.settings.gridView) palette.accent else Color.White) },
                                    onClick = { viewModel.setGridView(true); sortMenuOpen = false },
                                )
                                HorizontalDivider(color = palette.divider)
                                SortOrder.entries.take(4).forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text("Sort: ${order.label}", color = if (state.settings.sortOrder == order) palette.accent else Color.White) },
                                        onClick = { viewModel.setSortOrder(order); sortMenuOpen = false },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (state.settings.sortAscending) "Ascending" else "Descending", color = palette.accent) },
                                    onClick = { viewModel.toggleSortAscending(); sortMenuOpen = false },
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (state.hasItemSelection) {
                val chosen = viewModel.resolveSelectedItems(visibleItems)
                Column(modifier = Modifier.navigationBarsPadding()) {
                    MxSelectionBottomBar(
                        allSelected = visibleItems.isNotEmpty() && state.selectedItemUris.size == visibleItems.size,
                        canRename = state.selectedItemUris.size == 1,
                        onToggleSelectAll = { viewModel.toggleSelectAllItems(visibleItems) },
                        onMove = { viewModel.openMoveCopyPicker(chosen, move = true) },
                        onCopy = { viewModel.openMoveCopyPicker(chosen, move = false) },
                        onAddToPlaylist = { viewModel.openAddToPlaylistDialog(chosen) },
                        onRename = { chosen.firstOrNull()?.let { viewModel.openRenameDialog(it) } },
                        onDelete = {
                            val label = if (chosen.size == 1) chosen.first().title else "${chosen.size} items"
                            viewModel.openDeleteDialog(chosen, label)
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            val first = visibleItems.firstOrNull()
            if (!state.hasItemSelection && first != null) {
                FloatingActionButton(
                    onClick = {
                        val lastUri = state.mostRecentHistory?.uri
                        val idx = visibleItems.indexOfFirst { it.uri == lastUri }.takeIf { it >= 0 } ?: 0
                        navigator.onPlayLocalQueue(visibleItems, idx, folderId)
                    },
                    shape = CircleShape,
                    containerColor = Color(0xFF200F22),
                    contentColor = Color.White,
                    modifier = Modifier.navigationBarsPadding().padding(bottom = 12.dp).size(56.dp),
                ) {
                    DpBrandMark(Modifier.size(44.dp), "Play folder")
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
        ) {
            VideoListOrGrid(
                items = visibleItems,
                state = state,
                showFolderName = false,
                onItemClick = { item, idx ->
                    if (state.hasItemSelection) viewModel.toggleItemSelection(item.uri)
                    else { viewModel.markItemOpened(item); navigator.onPlayLocalQueue(visibleItems, idx, folderId) }
                },
                onItemLongClick = { viewModel.toggleItemSelection(it.uri) },
                onItemMenu = viewModel::openVideoActionSheet,
            )
        }
    }

    LibraryDialogHost(state = state, viewModel = viewModel, navigator = navigator)
}
