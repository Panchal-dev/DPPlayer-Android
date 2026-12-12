package org.dpplayer.android.feature.library.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import org.dpplayer.android.feature.library.LibraryViewModel

/** 30-day MX Recycle Bin screen with Restore, Delete Forever, and Empty Bin actions. */
@Composable
fun RecycleBinScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalMxPalette.current
    var confirmEmpty by remember { mutableStateOf(false) }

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
                IconButton(onClick = onBack) {
                    Icon(MxIcons.Back, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Recycle Bin",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                )
                if (state.recycleBin.isNotEmpty()) {
                    TextButton(onClick = { confirmEmpty = true }) {
                        Text("Empty", color = palette.badgeRed, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
    ) { innerPadding ->
        if (state.recycleBin.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(MxIcons.RecycleBin, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Recycle Bin is empty", color = palette.textSecondary, fontSize = 15.sp)
                }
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
                items(state.recycleBin, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surface)
                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (item.isAudio) MxIcons.MusicNote else MxIcons.Movie,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.displayName, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${MediaFormatters.formatSize(item.sizeBytes)} · ${MediaFormatters.formatDaysLeft(item.expiresAtMs)}",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        IconButton(onClick = { viewModel.restoreTrashItem(item.id) }) {
                            Icon(MxIcons.Restore, contentDescription = "Restore", tint = palette.accent)
                        }
                        IconButton(onClick = { viewModel.deleteTrashItemForever(item.id) }) {
                            Icon(MxIcons.Delete, contentDescription = "Delete permanently", tint = palette.badgeRed)
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            containerColor = palette.dialogBg,
            title = { Text("Empty Recycle Bin?", color = Color.White) },
            text = { Text("All ${state.recycleBin.size} item(s) will be permanently removed.", color = palette.textSecondary) },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("CANCEL") } },
            confirmButton = {
                TextButton(onClick = { confirmEmpty = false; viewModel.emptyRecycleBin() }) {
                    Text("EMPTY", color = palette.badgeRed, fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}
