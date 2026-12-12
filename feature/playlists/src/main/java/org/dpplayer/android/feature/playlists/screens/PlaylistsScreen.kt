package org.dpplayer.android.feature.playlists.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.PlaylistModel
import org.dpplayer.android.feature.playlists.PlaylistsViewModel

/** My Playlists & Favourites screen with Play All, Shuffle, Rename & Delete. */
@Composable
fun PlaylistsScreen(
    openFavouritesInitially: Boolean,
    viewModel: PlaylistsViewModel,
    onPlayQueue: (List<MediaItemModel>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalMxPalette.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<PlaylistModel?>(null) }

    LaunchedEffect(openFavouritesInitially) {
        if (openFavouritesInitially) viewModel.openFavourites()
    }

    val openPl = state.openPlaylist

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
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
                    if (openPl != null && !openFavouritesInitially) viewModel.closePlaylist() else onBack()
                }) {
                    Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = openPl?.name ?: "My Playlists",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                )
                if (openPl == null) {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(MxIcons.Add, contentDescription = "New playlist", tint = Color.White)
                    }
                }
            }
        },
    ) { innerPadding ->
        if (openPl == null) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.playlists, key = { it.id }) { pl ->
                    var menuOpen by remember(pl.id) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surface)
                            .clickable { viewModel.openPlaylist(pl.id) }
                            .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (pl.isSystemFavourites) MxIcons.FavoriteFilled else MxIcons.PlaylistAdd,
                            contentDescription = null,
                            tint = if (pl.isSystemFavourites) palette.badgeRed else palette.accent,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pl.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("${pl.itemCount} item(s)", color = palette.textSecondary, fontSize = 12.sp)
                        }
                        if (!pl.isSystemFavourites) {
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(MxIcons.MoreVert, contentDescription = "Options", tint = Color.White)
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    containerColor = palette.dialogBg,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Rename", color = Color.White) },
                                        onClick = { menuOpen = false; renamingPlaylist = pl },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete playlist", color = palette.badgeRed) },
                                        onClick = { menuOpen = false; viewModel.deletePlaylist(pl.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val items = state.openPlaylistItems
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Empty. Use ⋮ > Add To Playlist on any video.",
                        color = palette.textSecondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "pl_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { onPlayQueue(items, 0) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.actionColor),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(MxIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play All", color = Color.White)
                            }
                            OutlinedButton(
                                onClick = { onPlayQueue(items.shuffled(), 0) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(MxIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle", color = Color.White)
                            }
                        }
                    }
                    itemsIndexed(items, key = { _, it -> it.uri }) { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surface)
                                .clickable { onPlayQueue(items, idx) }
                                .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (item.isAudio) MxIcons.MusicNote else MxIcons.Movie,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.displayTitle, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${MediaFormatters.formatTime(item.durationMs)}  ·  ${MediaFormatters.formatSize(item.sizeBytes)}",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                            IconButton(onClick = { viewModel.removeFromOpenPlaylist(item.uri) }) {
                                Icon(MxIcons.Close, contentDescription = "Remove", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = palette.dialogBg,
            title = { Text("New Playlist", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Playlist name") },
                    singleLine = true,
                )
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.createPlaylist(name); showCreateDialog = false },
                    enabled = name.isNotBlank(),
                ) { Text("CREATE", color = palette.accent, fontWeight = FontWeight.Bold) }
            },
        )
    }

    renamingPlaylist?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renamingPlaylist = null },
            containerColor = palette.dialogBg,
            title = { Text("Rename Playlist", color = Color.White) },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            dismissButton = { TextButton(onClick = { renamingPlaylist = null }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.renamePlaylist(target.id, newName); renamingPlaylist = null },
                    enabled = newName.isNotBlank(),
                ) { Text("OK", color = palette.accent, fontWeight = FontWeight.Bold) }
            },
        )
    }
}
