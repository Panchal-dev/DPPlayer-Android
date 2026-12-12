package org.dpplayer.android.feature.library.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxIcons
import org.dpplayer.android.core.model.MediaFormatters
import org.dpplayer.android.feature.library.LibraryUiState
import org.dpplayer.android.feature.library.LibraryViewModel

/**
 * Network Tab (mx_37):
 *  - Stream Link (Direct HTTP/HTTPS/RTSP + YouTube watch/youtu.be/shorts/music links with quality picker)
 *  - Recent Streams list
 *  - Local Network (SMB2/3, FTP/FTPS, WebDAV) saved servers + live remote folder browser
 */
@Composable
fun NetworkTabContent(
    state: LibraryUiState,
    viewModel: LibraryViewModel,
) {
    val palette = LocalMxPalette.current
    val context = LocalContext.current
    var urlInput by remember { mutableStateOf("") }

    // If user opened a saved LAN server, show its live Remote Folder Browser
    val activeConn = state.lanBrowser.connection
    if (activeConn != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = viewModel::navigateLanUp) {
                    Icon(MxIcons.Back, contentDescription = "Up", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(activeConn.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${activeConn.protocol.name}://${activeConn.host}/${state.lanBrowser.currentPath}",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = viewModel::closeLanBrowser) {
                    Icon(MxIcons.Close, contentDescription = "Close server", tint = Color.White)
                }
            }

            when {
                state.lanBrowser.loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.accent)
                    }
                }
                state.lanBrowser.error != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(state.lanBrowser.error!!, color = palette.badgeRed, fontSize = 14.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { viewModel.openNetworkConnection(activeConn, state.lanBrowser.currentPath) }) {
                            Text("Retry")
                        }
                    }
                }
                state.lanBrowser.nodes.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No media files in this folder", color = palette.textSecondary)
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        items(state.lanBrowser.nodes, key = { it.path }) { node ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.playRemoteNode(activeConn, node) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (node.isDirectory) MxIcons.Folder else if (node.mimeType.startsWith("audio/")) MxIcons.MusicNote else MxIcons.Movie,
                                    contentDescription = null,
                                    tint = if (node.isDirectory) palette.accent else Color.White,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(node.name, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (!node.isDirectory && node.sizeBytes > 0L) {
                                        Text(MediaFormatters.formatSize(node.sizeBytes), color = palette.textSecondary, fontSize = 12.sp)
                                    }
                                }
                                if (node.isDirectory) {
                                    Icon(MxIcons.ChevronRight, contentDescription = null, tint = palette.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Stream Link section (Direct URL + YouTube)
            item(key = "stream_link_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.cardBg)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Stream Link", color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        placeholder = { Text("Video URL or YouTube link") },
                        leadingIcon = { Icon(MxIcons.Link, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.let { urlInput = it }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(MxIcons.Paste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paste")
                        }
                        Button(
                            onClick = { viewModel.submitNetworkUrl(urlInput) },
                            enabled = urlInput.isNotBlank() && !state.extractingYouTube,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.actionColor),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.extractingYouTube) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(MxIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play")
                            }
                        }
                    }
                }
            }

            // Recent Streams
            if (state.recentStreams.isNotEmpty()) {
                item(key = "recent_streams_header") {
                    Text("Recent Streams", color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                items(state.recentStreams, key = { it.first }) { (url, title) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surface)
                            .clickable { viewModel.submitNetworkUrl(url) }
                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MxIcons.Network, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(url, color = palette.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { viewModel.deleteRecentStream(url) }) {
                            Icon(MxIcons.Close, contentDescription = "Remove", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Local Network (SMB / FTP / WebDAV)
            item(key = "lan_header") {
                Text("Local Network (SMB · FTP · WebDAV)", color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            if (state.networkConnections.isEmpty()) {
                item(key = "lan_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.cardBg)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(MxIcons.Wifi, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(38.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No network connections", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Add SMB, FTP, or WebDAV servers to browse and stream videos on your Wi-Fi.",
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                items(state.networkConnections, key = { it.id }) { conn ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardBg)
                            .clickable { viewModel.openNetworkConnection(conn) }
                            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MxIcons.Wifi, contentDescription = null, tint = palette.accent, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(conn.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${conn.protocol.name} · ${conn.host}:${conn.port}${if (conn.shareOrPath.isNotBlank()) "/${conn.shareOrPath}" else ""}",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { viewModel.openAddNetworkServerDialog(conn) }) {
                            Icon(MxIcons.Customise, contentDescription = "Edit", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.deleteNetworkConnection(conn.id) }) {
                            Icon(MxIcons.Delete, contentDescription = "Delete", tint = palette.badgeRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { viewModel.openAddNetworkServerDialog() },
            icon = { Icon(MxIcons.Add, contentDescription = null) },
            text = { Text("Add Connection") },
            containerColor = Color(0xFF00536F),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        )
    }
}
