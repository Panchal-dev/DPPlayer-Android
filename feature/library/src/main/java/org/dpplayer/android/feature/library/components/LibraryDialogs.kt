package org.dpplayer.android.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxCheckbox
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.designsystem.MxSleekRangeSlider
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.MediaProperties
import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.NetworkProtocol
import org.dpplayer.android.core.model.PlaylistModel
import org.dpplayer.android.core.model.StorageVolumeModel
import org.dpplayer.android.core.model.YouTubeVideoInfo
import org.dpplayer.android.feature.library.ActiveLibraryDialog
import org.dpplayer.android.feature.library.LibraryNavigator
import org.dpplayer.android.feature.library.LibraryUiState
import org.dpplayer.android.feature.library.LibraryViewModel
import java.io.File
import java.util.Locale

/** Renders whichever MX modal dialog or bottom sheet is currently active in LibraryUiState. */
@Composable
fun LibraryDialogHost(
    state: LibraryUiState,
    viewModel: LibraryViewModel,
    navigator: LibraryNavigator,
) {
    when (val dlg = state.activeDialog) {
        null -> Unit
        is ActiveLibraryDialog.VideoActions -> MxVideoActionSheet(
            item = dlg.item,
            isFavourite = dlg.isFavourite,
            onDismiss = viewModel::dismissDialog,
            onFavourite = { viewModel.toggleFavourite(dlg.item) },
            onAddToPlaylist = { viewModel.openAddToPlaylistDialog(listOf(dlg.item)) },
            onLockPrivate = { viewModel.lockItemsInPrivacyVault(listOf(dlg.item)) },
            onConvertToAudio = { viewModel.convertToAudio(dlg.item) },
            onShare = { viewModel.dismissDialog(); navigator.onShareItems(listOf(dlg.item)) },
            onRename = { viewModel.openRenameDialog(dlg.item) },
            onMove = { viewModel.openMoveCopyPicker(listOf(dlg.item), move = true) },
            onCopy = { viewModel.openMoveCopyPicker(listOf(dlg.item), move = false) },
            onCut = { viewModel.openQuickCutDialog(dlg.item) },
            onProperties = { viewModel.openPropertiesForItem(dlg.item) },
            onDelete = { viewModel.openDeleteDialog(listOf(dlg.item), dlg.item.title) },
        )

        is ActiveLibraryDialog.DeleteConfirm -> MxDeleteDialog(
            label = dlg.label,
            count = dlg.items.size,
            isFolder = dlg.isFolder,
            recycleBinEnabled = state.settings.enableRecycleBin,
            retentionDays = state.settings.recycleBinDays,
            onDismiss = viewModel::dismissDialog,
            onPermanentDelete = { viewModel.confirmPermanentDelete(dlg.items) },
            onMoveToRecycleBin = { viewModel.confirmMoveToRecycleBin(dlg.items) },
        )

        is ActiveLibraryDialog.Rename -> MxRenameDialog(
            item = dlg.item,
            onDismiss = viewModel::dismissDialog,
            onConfirm = { newBase -> viewModel.confirmRename(dlg.item, newBase) },
        )

        is ActiveLibraryDialog.Properties -> MxPropertiesDialog(
            props = dlg.props,
            onDismiss = viewModel::dismissDialog,
        )

        is ActiveLibraryDialog.MoveCopy -> MxMoveCopyStorageSheet(
            itemCount = dlg.items.size,
            isMove = dlg.move,
            volumes = dlg.volumes,
            onCreateFolder = { parent, name -> viewModel.createSubfolder(parent, name) },
            onConfirmTarget = { targetPath -> viewModel.confirmTransfer(dlg.items, targetPath, dlg.move) },
            onDismiss = viewModel::dismissDialog,
        )

        is ActiveLibraryDialog.AddToPlaylist -> MxAddToPlaylistDialog(
            playlists = state.playlists,
            onSelectPlaylist = { pl -> viewModel.addItemsToPlaylist(pl.id, pl.name, dlg.items) },
            onCreateNew = { name -> viewModel.createPlaylistAndAdd(name, dlg.items) },
            onDismiss = viewModel::dismissDialog,
        )

        is ActiveLibraryDialog.QuickCut -> MxQuickCutDialog(
            item = dlg.item,
            onConfirm = { startMs, endMs -> viewModel.startQuickCut(dlg.item, startMs, endMs) },
            onDismiss = viewModel::dismissDialog,
        )

        is ActiveLibraryDialog.YouTubeQualityPicker -> MxYouTubeQualityDialog(
            info = dlg.info,
            initialIndex = dlg.selectedIndex,
            onPlay = { idx -> viewModel.confirmYouTubeQuality(dlg.info, idx) },
            onDismiss = viewModel::dismissDialog,
        )

        is ActiveLibraryDialog.AddNetworkServer -> MxAddNetworkServerDialog(
            editing = dlg.editing,
            onSave = { conn -> viewModel.saveNetworkConnection(conn) },
            onDismiss = viewModel::dismissDialog,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MxVideoActionSheet(
    item: MediaItemModel,
    isFavourite: Boolean,
    onDismiss: () -> Unit,
    onFavourite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onLockPrivate: () -> Unit,
    onConvertToAudio: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMxPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF1F1F22),
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = item.displayTitle,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            HorizontalDivider(color = palette.divider)

            SheetActionRow(
                icon = if (isFavourite) MxIcons.FavoriteFilled else MxIcons.FavoriteBorder,
                iconTint = if (isFavourite) palette.badgeRed else Color.White,
                label = if (isFavourite) "Remove Favourite" else "Favourite",
                onClick = onFavourite,
            )
            SheetActionRow(MxIcons.PlaylistAdd, Color.White, "Add To Playlist", onAddToPlaylist)
            SheetActionRow(MxIcons.Privacy, Color.White, "Lock in Private Folder", onLockPrivate)
            if (!item.isAudio) {
                SheetActionRow(MxIcons.AudioFile, Color.White, "Convert to Audio (M4A/MP3)", onConvertToAudio)
            }
            SheetActionRow(MxIcons.Share, Color.White, "Share", onShare)
            SheetActionRow(MxIcons.Customise, Color.White, "Rename", onRename)
            SheetActionRow(MxIcons.Move, Color.White, "Move", onMove)
            SheetActionRow(MxIcons.Copy, Color.White, "Copy", onCopy)
            if (!item.isAudio && item.durationMs > 2_000L) {
                SheetActionRow(MxIcons.Cut, Color.White, "Cut", onCut)
            }
            SheetActionRow(MxIcons.Info, Color.White, "Properties", onProperties)
            SheetActionRow(MxIcons.Delete, palette.badgeRed, "Delete", onDelete)
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(text = label, color = Color.White, fontSize = 15.sp)
    }
}

/** Exact MX Player Delete dialog (30-day Recycle Bin vs Permanent Delete). */
@Composable
private fun MxDeleteDialog(
    label: String,
    count: Int,
    isFolder: Boolean,
    recycleBinEnabled: Boolean,
    retentionDays: Int,
    onDismiss: () -> Unit,
    onPermanentDelete: () -> Unit,
    onMoveToRecycleBin: () -> Unit,
) {
    val palette = LocalMxPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        titleContentColor = Color.White,
        textContentColor = palette.textSecondary,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (count > 1) "Delete $count items" else "Delete the following item",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(MxIcons.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (recycleBinEnabled) {
                    Text(
                        text = "This item will be moved to Recycle Bin & kept for $retentionDays days before being permanently deleted from your device.",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF3A3A3D))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isFolder) MxIcons.Folder else MxIcons.Movie,
                        contentDescription = null,
                        tint = palette.folderGrey,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onPermanentDelete) {
                    Text("Permanently Delete", color = Color.White, fontSize = 14.sp)
                }
                if (recycleBinEnabled) {
                    TextButton(onClick = onMoveToRecycleBin) {
                        Text("Move to Recycle Bin", color = palette.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                }
            }
        },
    )
}

@Composable
private fun MxRenameDialog(
    item: MediaItemModel,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalMxPalette.current
    var text by remember(item.uri) { mutableStateOf(item.title.substringBeforeLast('.')) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        title = { Text("Rename to", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.textSecondary) }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) {
                Text("OK", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
private fun MxPropertiesDialog(
    props: MediaProperties,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        title = {
            Text(
                text = props.title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (props.isFolder) "Folder" else "Media File",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
                PropLine("Location", props.path)
                if (props.dateModifiedSec > 0L) {
                    PropLine("Date", MediaFormatters.formatDateTime(props.dateModifiedSec))
                }
                PropLine(
                    "Total size",
                    "${MediaFormatters.formatSize(props.sizeBytes)} (${String.format(Locale.US, "%,d", props.sizeBytes)} bytes)",
                )
                if (props.isFolder) {
                    PropLine("Contains", "${props.itemCount} item(s)")
                } else {
                    if (props.durationMs > 0L) PropLine("Duration", MediaFormatters.formatTime(props.durationMs))
                    if (props.width > 0 && props.height > 0) PropLine("Resolution", "${props.width} x ${props.height}")
                    if (props.videoCodec.isNotBlank()) PropLine("Video codec", props.videoCodec)
                    if (props.audioCodec.isNotBlank()) PropLine("Audio codec", props.audioCodec)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Okay", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
private fun PropLine(label: String, value: String) {
    val palette = LocalMxPalette.current
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.width(86.dp))
        Text(text = value, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

/** Exact MX Player Move / Copy Storage Picker with directory browsing & CREATE folder button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MxMoveCopyStorageSheet(
    itemCount: Int,
    isMove: Boolean,
    volumes: List<StorageVolumeModel>,
    onCreateFolder: (parentPath: String, name: String) -> Result<String>,
    onConfirmTarget: (targetPath: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    var currentDir by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }

    var subdirs by remember { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(currentDir, refreshTick) {
        val p = currentDir
        if (p == null) {
            subdirs = emptyList()
        } else {
            subdirs = withContext(Dispatchers.IO) {
                File(p).listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                    ?: emptyList()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF1A1C20),
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentDir != null) {
                    IconButton(onClick = {
                        val cur = File(currentDir!!)
                        val isVolumeRoot = volumes.any { it.rootPath == cur.absolutePath }
                        currentDir = if (isVolumeRoot) null else cur.parent
                    }) {
                        Icon(MxIcons.Back, contentDescription = "Up", tint = Color.White)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMove) "Move" else "Copy",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = currentDir ?: "$itemCount item(s) selected · Storage",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(MxIcons.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 340.dp),
            ) {
                if (currentDir == null) {
                    items(volumes, key = { it.id }) { vol ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentDir = vol.rootPath }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(MxIcons.Storage, contentDescription = null, tint = palette.accent, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vol.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "${MediaFormatters.formatSize(vol.usedBytes)} of ${MediaFormatters.formatSize(vol.totalBytes)} used",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                            Icon(MxIcons.ChevronRight, contentDescription = null, tint = palette.textSecondary)
                        }
                    }
                } else {
                    items(subdirs, key = { it.absolutePath }) { dir ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentDir = dir.absolutePath }
                                .padding(vertical = 11.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(MxIcons.Folder, contentDescription = null, tint = palette.folderGrey, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(dir.name, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Icon(MxIcons.ChevronRight, contentDescription = null, tint = palette.textSecondary)
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = { showCreateDialog = true },
                    enabled = currentDir != null,
                ) {
                    Text("CREATE", color = if (currentDir != null) Color.White else palette.textTertiary)
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { currentDir?.let(onConfirmTarget) },
                    enabled = currentDir != null,
                ) {
                    Text(
                        text = if (isMove) "MOVE HERE" else "COPY HERE",
                        color = if (currentDir != null) palette.accent else palette.textTertiary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    if (showCreateDialog && currentDir != null) {
        var newName by remember { mutableStateOf("") }
        val ioScope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = palette.dialogBg,
            title = { Text("Create folder", color = Color.White, fontSize = 17.sp) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val parent = currentDir ?: return@TextButton
                        val folderName = newName
                        showCreateDialog = false
                        ioScope.launch {
                            val res = withContext(Dispatchers.IO) { onCreateFolder(parent, folderName) }
                            res.onSuccess { createdPath ->
                                currentDir = createdPath
                                refreshTick++
                            }
                        }
                    },
                    enabled = newName.isNotBlank(),
                ) { Text("CREATE", color = palette.accent) }
            },
        )
    }
}

@Composable
private fun MxAddToPlaylistDialog(
    playlists: List<PlaylistModel>,
    onSelectPlaylist: (PlaylistModel) -> Unit,
    onCreateNew: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        title = {
            Text(
                text = if (creating) "New playlist" else "Add to playlist",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            if (creating) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Column {
                    playlists.forEach { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPlaylist(pl) }
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (pl.isSystemFavourites) MxIcons.FavoriteFilled else MxIcons.PlaylistAdd,
                                contentDescription = null,
                                tint = if (pl.isSystemFavourites) palette.badgeRed else palette.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(pl.name, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Text("${pl.itemCount}", color = palette.textSecondary, fontSize = 13.sp)
                        }
                    }
                    HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { creating = true }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MxIcons.Add, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(12.dp))
                        Text("New playlist", color = palette.accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.textSecondary) } },
        confirmButton = {
            if (creating) {
                TextButton(onClick = { onCreateNew(newName) }, enabled = newName.isNotBlank()) {
                    Text("CREATE", color = palette.accent)
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MxQuickCutDialog(
    item: MediaItemModel,
    onConfirm: (startMs: Long, endMs: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    val maxSec = (item.durationMs / 1000f).coerceAtLeast(2f)
    var range by remember(item.uri) { mutableStateOf(0f..maxSec) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        title = { Text("Cut Video", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = item.displayTitle,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MxSleekRangeSlider(
                    value = range,
                    onValueChange = { range = it },
                    valueRange = 0f..maxSec,
                    minGap = 1f,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Start: ${MediaFormatters.formatTime((range.start * 1000).toLong())}", color = Color.White, fontSize = 13.sp)
                    Text("End: ${MediaFormatters.formatTime((range.endInclusive * 1000).toLong())}", color = Color.White, fontSize = 13.sp)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.textSecondary) } },
        confirmButton = {
            TextButton(onClick = {
                onConfirm((range.start * 1000L).toLong(), (range.endInclusive * 1000L).toLong())
            }) {
                Text("SAVE TRIM", color = palette.accent, fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun MxYouTubeQualityDialog(
    info: YouTubeVideoInfo,
    initialIndex: Int,
    onPlay: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    var selected by remember(info.canonicalUrl) { mutableIntStateOf(initialIndex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        title = {
            Text(
                text = info.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                info.options.forEachIndexed { idx, opt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = idx }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected == idx,
                            onClick = { selected = idx },
                            colors = RadioButtonDefaults.colors(selectedColor = palette.accent),
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = if (idx == 0 && opt.height > 0 && info.options.size > 1) "${opt.label}  (Best)" else opt.label,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (opt.note.isNotBlank()) {
                                Text(opt.note, color = palette.textSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.textSecondary) } },
        confirmButton = {
            TextButton(onClick = { onPlay(selected) }) {
                Text("PLAY", color = palette.accent, fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun MxAddNetworkServerDialog(
    editing: NetworkConnection?,
    onSave: (NetworkConnection) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMxPalette.current
    var protocol by remember { mutableStateOf(editing?.protocol ?: NetworkProtocol.SMB) }
    var name by remember { mutableStateOf(editing?.name.orEmpty()) }
    var host by remember { mutableStateOf(editing?.host.orEmpty()) }
    var port by remember { mutableStateOf((editing?.port ?: protocol.defaultPort).toString()) }
    var share by remember { mutableStateOf(editing?.shareOrPath.orEmpty()) }
    var user by remember { mutableStateOf(editing?.username.orEmpty()) }
    var pass by remember { mutableStateOf(editing?.password.orEmpty()) }
    var useTls by remember { mutableStateOf(editing?.useTls ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.dialogBg,
        title = {
            Text(
                text = if (editing == null) "Add Network Server" else "Edit Server",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NetworkProtocol.entries.forEach { p ->
                        val active = protocol == p
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.selectedCardFill else Color(0xFF3A3A3D))
                                .clickable {
                                    protocol = p
                                    port = p.defaultPort.toString()
                                    if (p == NetworkProtocol.WEBDAV) useTls = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = p.name,
                                color = if (active) palette.accent else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP Address") }, singleLine = true)
                OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true)
                OutlinedTextField(
                    value = share,
                    onValueChange = { share = it },
                    label = { Text(if (protocol == NetworkProtocol.SMB) "Share Name (e.g. Videos)" else "Base Path (optional)") },
                    singleLine = true,
                )
                OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Username (optional)") }, singleLine = true)
                OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Password (optional)") }, singleLine = true)
                if (protocol != NetworkProtocol.SMB) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(if (protocol == NetworkProtocol.FTP) "Use FTPS (TLS)" else "Use HTTPS", color = Color.White, fontSize = 14.sp)
                        MxCheckbox(checked = useTls, onCheckedChange = { useTls = it })
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = palette.textSecondary) } },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        NetworkConnection(
                            id = editing?.id ?: 0L,
                            name = name.ifBlank { host },
                            protocol = protocol,
                            host = host.trim(),
                            port = port.toIntOrNull() ?: protocol.defaultPort,
                            shareOrPath = share.trim(),
                            username = user.trim(),
                            password = pass,
                            useTls = useTls,
                        )
                    )
                },
                enabled = host.isNotBlank() && (protocol != NetworkProtocol.SMB || share.isNotBlank()),
            ) {
                Text("SAVE", color = palette.accent, fontWeight = FontWeight.Bold)
            }
        },
    )
}
