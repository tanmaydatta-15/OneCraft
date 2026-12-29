package com.tanmaydatta.onecraft.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.BuildConfig
import com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger
import com.tanmaydatta.onecraft.data.sources.RegionResolver

/**
 * Live Playback report diagnostic modal showing app/Android version, network type, active region,
 * quality setting, active codec/container/itag/bitrate, HTTP status, and timestamped logs.
 */
@Composable
fun PlaybackReportDialog(
    qualityLabel: String = "Native Opus / Adaptive",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val entries by PlaybackReportLogger.entries.collectAsState()
    val snapshot by PlaybackReportLogger.snapshot.collectAsState()

    val reportText = remember(entries, snapshot, qualityLabel) {
        PlaybackReportLogger.buildReport(context, qualityLabel)
    }
    val region = remember(context) { RegionResolver.resolve(context) }
    val network = remember(context) { PlaybackReportLogger.detectNetworkType(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Playback report",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DiagRow("App", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                        DiagRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                        DiagRow("Network", network)
                        DiagRow("Region", "$region (${RegionResolver.getOverride()})")
                        DiagRow("Quality", qualityLabel)
                        val streamStr = buildString {
                            append(snapshot.codec.ifBlank { "—" })
                            if (snapshot.container.isNotBlank()) append(" / ${snapshot.container}")
                            snapshot.itag?.let { append(" · itag $it") }
                            if (snapshot.bitrateKbps > 0) append(" · ${snapshot.bitrateKbps} kbps")
                        }
                        DiagRow("Stream", streamStr)
                        snapshot.httpStatus?.let { DiagRow("HTTP", "$it ${snapshot.urlHost}") }
                    }
                }
                Text(
                    text = "Stream Resolution Logs (${entries.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            text = reportText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            ),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = { PlaybackReportLogger.clear() },
                        modifier = Modifier.testTag("playback_report_clear"),
                    ) {
                        Text("Clear")
                    }
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("OneCraft Playback Report", reportText))
                        },
                        modifier = Modifier.testTag("playback_report_copy"),
                    ) {
                        Text("Copy")
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                val send = Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, "OneCraft Playback Report")
                                    .putExtra(Intent.EXTRA_TEXT, reportText)
                                context.startActivity(Intent.createChooser(send, "Share playback report"))
                            }
                        },
                        modifier = Modifier.testTag("playback_report_share"),
                    ) {
                        Text("Share")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
