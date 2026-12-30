package com.tanmaydatta.onecraft.ui.music

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.backup.BackupSummary
import com.tanmaydatta.onecraft.data.backup.OneCraftBackupManager
import com.tanmaydatta.onecraft.data.model.PlaylistUi
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreSheet(
    playlists: List<PlaylistUi>,
    onRestored: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var mergeStats by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<BackupSummary?>(null) }
    var syncFolderUri by remember { mutableStateOf(OneCraftBackupManager.getSavedSyncFolderUri(context)) }
    var lastSyncMs by remember { mutableLongStateOf(OneCraftBackupManager.getLastSyncTimestamp(context)) }
    var pendingM3uPlaylist by remember { mutableStateOf<PlaylistUi?>(null) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val res = OneCraftBackupManager.writeJsonToUri(context, uri)
                status = res
                busy = false
                if (res.ok) haptics.pattern(Haptics.Pattern.DONE)
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val res = OneCraftBackupManager.readAndRestoreFromUri(context, uri, mergeStats)
                status = res
                busy = false
                if (res.ok) {
                    haptics.pattern(Haptics.Pattern.DONE)
                    onRestored()
                }
            }
        }
    }

    val exportM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        val pl = pendingM3uPlaylist
        pendingM3uPlaylist = null
        if (uri != null && pl != null) {
            busy = true
            scope.launch {
                val res = OneCraftBackupManager.writeM3uToUri(context, uri, pl)
                status = res
                busy = false
                if (res.ok) haptics.pattern(Haptics.Pattern.DONE)
            }
        }
    }

    val pickSyncFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            OneCraftBackupManager.saveSyncFolderUri(context, treeUri)
            syncFolderUri = treeUri
            haptics.tick()
            status = BackupSummary(ok = true, message = "Linked folder: ${OneCraftBackupManager.formatFolderLabel(treeUri)}")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VoxPalette.Card,
        contentColor = VoxPalette.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("backup_restore_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = VoxPalette.TextPrimary,
                    )
                    Text(
                        text = "Playlists, Replay stats, Home layout & custom EQ",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoxPalette.TextSecondary,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("backup_close_btn")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = VoxPalette.TextSecondary)
                }
            }

            status?.let { s ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (s.ok) VoxPalette.AccentSoft else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    border = BorderStroke(
                        0.6.dp,
                        if (s.ok) VoxPalette.Accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("backup_status_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (s.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (s.ok) VoxPalette.Accent else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = s.message,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = VoxPalette.TextPrimary,
                        )
                    }
                }
            }

            // Local JSON Backup & Restore card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VoxPalette.CardHigh,
                border = BorderStroke(0.5.dp, VoxPalette.Divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BackupCardHeader(
                        icon = Icons.Rounded.Upload,
                        title = "Local JSON Backup",
                        subtitle = "Single portable file for playlists, likes, Replay & EQ presets",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                haptics.tick()
                                val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                                exportJsonLauncher.launch("onecraft_backup_$stamp.json")
                            },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoxPalette.Accent,
                                contentColor = VoxPalette.OnAccent,
                            ),
                            modifier = Modifier.weight(1f).testTag("backup_export_json_btn"),
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export")
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics.tick()
                                importJsonLauncher.launch(arrayOf("application/json", "*/*"))
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f).testTag("backup_import_json_btn"),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Merge Replay stats",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = VoxPalette.TextPrimary,
                            )
                            Text(
                                text = "Keep the higher play count & union likes",
                                style = MaterialTheme.typography.bodySmall,
                                color = VoxPalette.TextSecondary,
                            )
                        }
                        Switch(
                            checked = mergeStats,
                            onCheckedChange = { mergeStats = it },
                            modifier = Modifier.testTag("backup_merge_switch"),
                        )
                    }
                }
            }

            // Optional manual cloud folder sync via SAF
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VoxPalette.CardHigh,
                border = BorderStroke(0.5.dp, VoxPalette.Divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BackupCardHeader(
                        icon = Icons.Rounded.CloudSync,
                        title = "Manual Cloud Folder Sync (SAF)",
                        subtitle = if (syncFolderUri != null) {
                            val label = OneCraftBackupManager.formatFolderLabel(syncFolderUri!!)
                            val last = if (lastSyncMs > 0L) {
                                " • Synced ${DateUtils.getRelativeTimeSpanString(lastSyncMs)}"
                            } else ""
                            "$label$last"
                        } else {
                            "Pick Drive, Nextcloud, Syncthing, or a local folder"
                        },
                    )
                    if (syncFolderUri == null) {
                        OutlinedButton(
                            onClick = {
                                haptics.tick()
                                pickSyncFolderLauncher.launch(null)
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().testTag("backup_choose_folder_btn"),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Choose Sync Folder")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    val target = syncFolderUri ?: return@Button
                                    busy = true
                                    scope.launch {
                                        val res = OneCraftBackupManager.syncBackupToFolder(context, target, playlists)
                                        status = res
                                        lastSyncMs = OneCraftBackupManager.getLastSyncTimestamp(context)
                                        busy = false
                                        if (res.ok) haptics.pattern(Haptics.Pattern.DONE)
                                    }
                                },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VoxPalette.Accent,
                                    contentColor = VoxPalette.OnAccent,
                                ),
                                modifier = Modifier.weight(1f).testTag("backup_sync_now_btn"),
                            ) {
                                Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Now")
                            }
                            FilledTonalButton(
                                onClick = {
                                    val target = syncFolderUri ?: return@FilledTonalButton
                                    busy = true
                                    scope.launch {
                                        val res = OneCraftBackupManager.restoreBackupFromFolder(context, target, mergeStats)
                                        status = res
                                        busy = false
                                        if (res.ok) {
                                            haptics.pattern(Haptics.Pattern.DONE)
                                            onRestored()
                                        }
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f).testTag("backup_restore_folder_btn"),
                            ) {
                                Text("Restore")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(onClick = { pickSyncFolderLauncher.launch(null) }) {
                                Text("Change folder")
                            }
                            TextButton(
                                onClick = {
                                    OneCraftBackupManager.clearSyncFolderUri(context)
                                    syncFolderUri = null
                                    lastSyncMs = 0L
                                    status = BackupSummary(ok = true, message = "Sync folder unlinked")
                                },
                            ) {
                                Text("Unlink", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // M3U Playlist Export section
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VoxPalette.CardHigh,
                border = BorderStroke(0.5.dp, VoxPalette.Divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BackupCardHeader(
                        icon = Icons.Rounded.PlaylistPlay,
                        title = "M3U Playlist Export",
                        subtitle = "Share or save standard .m3u playlists for other apps",
                    )
                    if (playlists.isEmpty()) {
                        Text(
                            text = "Create a playlist in Library to export it as .m3u.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VoxPalette.TextSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        playlists.forEachIndexed { idx, pl ->
                            if (idx > 0) HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = VoxPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${pl.tracks.size} tracks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoxPalette.TextSecondary,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        haptics.tick()
                                        pendingM3uPlaylist = pl
                                        val safe = pl.name.replace(Regex("""[^\w-]"""), "_").take(40)
                                        exportM3uLauncher.launch("$safe.m3u")
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = "Save ${pl.name} as M3U",
                                        tint = VoxPalette.TextSecondary,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        haptics.tick()
                                        OneCraftBackupManager.shareM3uPlaylist(context, pl)
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.Share,
                                        contentDescription = "Share ${pl.name} as M3U",
                                        tint = VoxPalette.Accent,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun BackupCardHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(VoxPalette.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VoxPalette.Accent,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VoxPalette.TextSecondary,
            )
        }
    }
}
