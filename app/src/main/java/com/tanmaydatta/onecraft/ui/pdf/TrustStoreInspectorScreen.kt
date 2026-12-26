/*
 * OneCraft — Offline Trust Store Certificate Inspector
 * Inspects bundled India CCA / eMudhra / nCode / NIC / other CA anchors and user-trusted certs,
 * displays validity timelines, and cryptographically verifies issuer chains 100% offline.
 */
package com.tanmaydatta.onecraft.ui.pdf

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.docs.CertValidityStatus
import com.tanmaydatta.onecraft.docs.PdfSignatureEngine
import com.tanmaydatta.onecraft.docs.TrustChainLink
import com.tanmaydatta.onecraft.docs.TrustChainLinkStatus
import com.tanmaydatta.onecraft.docs.TrustChainStatus
import com.tanmaydatta.onecraft.docs.TrustStoreCertDetail
import com.tanmaydatta.onecraft.pdfcraft.ui.PdfColors
import com.tanmaydatta.onecraft.pdfcraft.ui.PdfcraftTheme
import com.tanmaydatta.onecraft.pdfcraft.ui.ThemeChoice
import com.tanmaydatta.onecraft.pdfcraft.ui.pdfColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

private enum class TrustStoreFilter(val label: String, val tag: String) {
    ALL("All", "trust_filter_all"),
    CCA("CCA", "trust_filter_cca"),
    EMUDHRA("eMudhra", "trust_filter_emudhra"),
    NCODE("nCode", "trust_filter_ncode"),
    NIC("NIC", "trust_filter_nic"),
    OTHER_CA("Other CA", "trust_filter_other_ca"),
    USER("User", "trust_filter_user"),
    VALID_NOW("Valid Now", "trust_filter_valid_now"),
    EXPIRED("Expired", "trust_filter_expired"),
    ISSUES("Issues", "trust_filter_issues"),
}

private data class TrustSemanticPalette(
    val ok: Color,
    val okBg: Color,
    val warn: Color,
    val warnBg: Color,
    val err: Color,
    val errBg: Color,
    val info: Color,
    val infoBg: Color,
)

private fun semanticPalette(c: PdfColors, eInk: Boolean): TrustSemanticPalette = when {
    eInk -> TrustSemanticPalette(
        ok = Color.Black,
        okBg = Color(0xFFEAEAEA),
        warn = Color.Black,
        warnBg = Color(0xFFEAEAEA),
        err = Color.Black,
        errBg = Color(0xFFEAEAEA),
        info = Color.Black,
        infoBg = Color(0xFFEAEAEA),
    )
    c.dark -> TrustSemanticPalette(
        ok = Color(0xFF34D399),
        okBg = Color(0xFF064E3B).copy(alpha = 0.55f),
        warn = Color(0xFFFBBF24),
        warnBg = Color(0xFF78350F).copy(alpha = 0.5f),
        err = c.red,
        errBg = c.red.copy(alpha = 0.18f),
        info = c.accent,
        infoBg = c.accent.copy(alpha = 0.16f),
    )
    else -> TrustSemanticPalette(
        ok = Color(0xFF12805C),
        okBg = Color(0xFFE6F4EE),
        warn = Color(0xFFB45309),
        warnBg = Color(0xFFFEF3C7),
        err = c.red,
        errBg = Color(0xFFFDECEC),
        info = Color(0xFF1473E6),
        infoBg = Color(0xFFE8F1FC),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrustStoreInspectorScreen(
    onBack: () -> Unit,
    eInkMode: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var allCerts by remember { mutableStateOf<List<TrustStoreCertDetail>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isVerifying by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(TrustStoreFilter.ALL) }
    var selectedCert by remember { mutableStateOf<TrustStoreCertDetail?>(null) }

    val importCaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    PdfSignatureEngine.importCaCertificateUri(context, uri)
                }
                result.fold(
                    onSuccess = { imported ->
                        reloadKey++
                        val label = if (imported.size == 1) {
                            "Imported \"${imported.first().subjectCn}\""
                        } else {
                            "Imported ${imported.size} certificates"
                        }
                        snackbarHostState.showSnackbar(label)
                    },
                    onFailure = { err ->
                        snackbarHostState.showSnackbar(
                            "Import failed: ${err.message ?: err.javaClass.simpleName}",
                        )
                    },
                )
            }
        }
    }

    LaunchedEffect(reloadKey) {
        isLoading = allCerts.isEmpty()
        isVerifying = true
        val loaded = runCatching {
            PdfSignatureEngine.inspectTrustStore(context, System.currentTimeMillis())
        }.getOrDefault(emptyList())
        allCerts = loaded
        selectedCert?.let { current ->
            selectedCert = loaded.firstOrNull { it.sha256Fingerprint == current.sha256Fingerprint }
        }
        isLoading = false
        isVerifying = false
    }

    val filteredCerts by remember(allCerts, searchQuery, activeFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase(Locale.US)
            allCerts.filter { detail ->
                val matchesFilter = when (activeFilter) {
                    TrustStoreFilter.ALL -> true
                    TrustStoreFilter.CCA -> detail.folder.equals("cca", ignoreCase = true)
                    TrustStoreFilter.EMUDHRA -> detail.folder.equals("emudhra", ignoreCase = true)
                    TrustStoreFilter.NCODE -> detail.folder.equals("ncode", ignoreCase = true)
                    TrustStoreFilter.NIC -> detail.folder.equals("nic", ignoreCase = true)
                    TrustStoreFilter.OTHER_CA -> detail.folder.equals("other_india_ca", ignoreCase = true)
                    TrustStoreFilter.USER -> detail.entry.source != "BUNDLED_CA"
                    TrustStoreFilter.VALID_NOW -> detail.validityStatus == CertValidityStatus.VALID_NOW
                    TrustStoreFilter.EXPIRED -> detail.validityStatus == CertValidityStatus.EXPIRED
                    TrustStoreFilter.ISSUES -> detail.validityStatus != CertValidityStatus.VALID_NOW ||
                        detail.chainStatus == TrustChainStatus.PARTIAL_MISSING_ISSUER ||
                        detail.chainStatus == TrustChainStatus.BROKEN_SIGNATURE
                }
                if (!matchesFilter) return@filter false
                if (q.isEmpty()) return@filter true
                detail.entry.subjectCn.lowercase(Locale.US).contains(q) ||
                    detail.entry.issuerCn.lowercase(Locale.US).contains(q) ||
                    detail.entry.organization.lowercase(Locale.US).contains(q) ||
                    detail.sha256Fingerprint.lowercase(Locale.US).contains(q) ||
                    detail.sha256Fingerprint.replace(":", "").lowercase(Locale.US).contains(q) ||
                    detail.folder.lowercase(Locale.US).contains(q) ||
                    detail.entry.certFileName.lowercase(Locale.US).contains(q)
            }
        }
    }

    val bundledCount = remember(allCerts) { allCerts.count { it.entry.source == "BUNDLED_CA" } }
    val validNowCount = remember(allCerts) { allCerts.count { it.validityStatus == CertValidityStatus.VALID_NOW } }
    val expiredCount = remember(allCerts) { allCerts.count { it.validityStatus == CertValidityStatus.EXPIRED } }
    val verifiedChainsCount = remember(allCerts) {
        allCerts.count {
            it.chainStatus == TrustChainStatus.SELF_SIGNED_ROOT ||
                it.chainStatus == TrustChainStatus.VERIFIED_TO_ROOT
        }
    }

    BackHandler(onBack = onBack)

    PdfcraftTheme(
        choice = if (eInkMode) ThemeChoice.Light else ThemeChoice.System,
        eInk = eInkMode,
    ) {
        val c = pdfColors
        val pal = remember(c, eInkMode) { semanticPalette(c, eInkMode) }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(c.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("trust_store_inspector_screen"),
            containerColor = c.surface,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column(modifier = Modifier.fillMaxWidth().background(c.surface)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("trust_store_back"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = c.icon,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                        ) {
                            Text(
                                text = "Trust Store",
                                color = c.text,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isLoading) {
                                    "Loading certificates…"
                                } else {
                                    "${allCerts.size} certificates · $bundledCount bundled"
                                },
                                color = c.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = {
                                if (!isVerifying) {
                                    scope.launch {
                                        isVerifying = true
                                        val refreshed = runCatching {
                                            PdfSignatureEngine.inspectTrustStore(context, System.currentTimeMillis())
                                        }.getOrDefault(allCerts)
                                        allCerts = refreshed
                                        isVerifying = false
                                        val okChains = refreshed.count {
                                            it.chainStatus == TrustChainStatus.SELF_SIGNED_ROOT ||
                                                it.chainStatus == TrustChainStatus.VERIFIED_TO_ROOT
                                        }
                                        val validNow = refreshed.count { it.validityStatus == CertValidityStatus.VALID_NOW }
                                        snackbarHostState.showSnackbar(
                                            "Verified ${refreshed.size} certs: $validNow valid now, $okChains chains verified",
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.testTag("trust_store_verify_all"),
                        ) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = c.accent,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Verify all certificate chains",
                                    tint = c.icon,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                runCatching {
                                    importCaLauncher.launch(
                                        arrayOf(
                                            "application/x-x509-ca-cert",
                                            "application/pkix-cert",
                                            "application/x-pem-file",
                                            "*/*",
                                        ),
                                    )
                                }
                            },
                            modifier = Modifier.testTag("trust_store_import_ca"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Import CA certificate",
                                tint = c.accent,
                            )
                        }
                    }
                    HorizontalDivider(color = c.divider.copy(alpha = 0.55f), thickness = 0.75.dp)
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                        .testTag("trust_store_cert_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "summary_card") {
                        TrustStoreSummaryCard(
                            total = allCerts.size,
                            validNow = validNowCount,
                            expired = expiredCount,
                            verifiedChains = verifiedChainsCount,
                            c = c,
                            pal = pal,
                            eInkMode = eInkMode,
                        )
                    }

                    item(key = "search_bar") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Search CN, issuer, org, SHA-256, or folder…",
                                    color = c.textTertiary,
                                    fontSize = 13.sp,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = c.textSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.testTag("trust_store_search_clear"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear search",
                                            tint = c.textSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = c.accent,
                                unfocusedBorderColor = c.divider.copy(alpha = 0.7f),
                                focusedContainerColor = c.surfaceRaised,
                                unfocusedContainerColor = c.surfaceRaised,
                                focusedTextColor = c.text,
                                unfocusedTextColor = c.text,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("trust_store_search"),
                        )
                    }

                    item(key = "filter_chips") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TrustStoreFilter.entries.forEach { filter ->
                                val selected = activeFilter == filter
                                FilterChip(
                                    selected = selected,
                                    onClick = { activeFilter = filter },
                                    label = {
                                        Text(
                                            text = filter.label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = if (eInkMode) Color.Black else c.accent.copy(alpha = 0.14f),
                                        selectedLabelColor = if (eInkMode) Color.White else c.accent,
                                        containerColor = c.surfaceRaised,
                                        labelColor = c.textSecondary,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = c.divider.copy(alpha = 0.6f),
                                        selectedBorderColor = if (eInkMode) Color.Black else c.accent.copy(alpha = 0.6f),
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag(filter.tag),
                                )
                            }
                        }
                    }

                    if (isLoading) {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(color = c.accent)
                                    Text(
                                        text = "Inspecting X.509 certificates & verifying issuer chains…",
                                        color = c.textSecondary,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    } else if (filteredCerts.isEmpty()) {
                        item(key = "empty") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = c.surfaceRaised,
                                border = BorderStroke(0.75.dp, c.divider.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = c.textTertiary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Text(
                                        text = "No matching certificates",
                                        color = c.text,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Try a different search term or reset your active filter.",
                                        color = c.textSecondary,
                                        fontSize = 13.sp,
                                    )
                                    if (searchQuery.isNotEmpty() || activeFilter != TrustStoreFilter.ALL) {
                                        TextButton(
                                            onClick = {
                                                searchQuery = ""
                                                activeFilter = TrustStoreFilter.ALL
                                            },
                                            modifier = Modifier.testTag("trust_store_reset_filters"),
                                        ) {
                                            Text("Reset filters", color = c.accent)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(
                            items = filteredCerts,
                            key = { "${it.entry.id}_${it.sha256Fingerprint}" },
                        ) { detail ->
                            TrustStoreCertCard(
                                detail = detail,
                                c = c,
                                pal = pal,
                                onClick = { selectedCert = detail },
                            )
                        }
                    }
                }
            }
        }

        val detail = selectedCert
        if (detail != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { selectedCert = null },
                sheetState = sheetState,
                containerColor = c.surface,
                contentColor = c.text,
                scrimColor = c.scrim,
            ) {
                TrustStoreDetailSheet(
                    detail = detail,
                    c = c,
                    pal = pal,
                    onCopy = { label, value ->
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                        scope.launch {
                            snackbarHostState.showSnackbar("$label copied to clipboard")
                        }
                    },
                    onRemove = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                PdfSignatureEngine.removeTrustedEntry(context, detail.entry.id)
                            }
                            selectedCert = null
                            reloadKey++
                            snackbarHostState.showSnackbar("Removed \"${detail.entry.subjectCn}\"")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TrustStoreSummaryCard(
    total: Int,
    validNow: Int,
    expired: Int,
    verifiedChains: Int,
    c: PdfColors,
    pal: TrustSemanticPalette,
    eInkMode: Boolean,
) {
    val bgBrush = if (eInkMode) {
        Brush.linearGradient(listOf(c.surface, c.surface))
    } else {
        Brush.linearGradient(
            listOf(
                c.accent.copy(alpha = if (c.dark) 0.16f else 0.10f),
                pal.ok.copy(alpha = if (c.dark) 0.12f else 0.08f),
            ),
        )
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = if (eInkMode) 1.dp else 0.75.dp,
            color = if (eInkMode) Color.Black else c.accent.copy(alpha = 0.28f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trust_store_summary_card"),
    ) {
        Column(
            modifier = Modifier
                .background(bgBrush)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(pal.okBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GppGood,
                        contentDescription = null,
                        tint = pal.ok,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Offline Root & Intermediate Anchors",
                        color = c.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Real X.509 validity & cryptographic issuer-chain checks",
                        color = c.textSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SummaryStatTile("Total", total.toString(), c.text, c.surface.copy(alpha = if (eInkMode) 1f else 0.72f), c, Modifier.weight(1f))
                SummaryStatTile("Valid Now", validNow.toString(), pal.ok, c.surface.copy(alpha = if (eInkMode) 1f else 0.72f), c, Modifier.weight(1f))
                SummaryStatTile("Expired", expired.toString(), if (expired > 0) pal.warn else c.textSecondary, c.surface.copy(alpha = if (eInkMode) 1f else 0.72f), c, Modifier.weight(1f))
                SummaryStatTile("Chains OK", verifiedChains.toString(), pal.info, c.surface.copy(alpha = if (eInkMode) 1f else 0.72f), c, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    valueColor: Color,
    bgColor: Color,
    c: PdfColors,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(0.5.dp, c.divider.copy(alpha = 0.45f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                color = valueColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = label,
                color = c.textSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TrustStoreCertCard(
    detail: TrustStoreCertDetail,
    c: PdfColors,
    pal: TrustSemanticPalette,
    onClick: () -> Unit,
) {
    val (statusIcon, statusTint, statusBg) = when {
        detail.chainStatus == TrustChainStatus.BROKEN_SIGNATURE ->
            Triple(Icons.Rounded.ErrorOutline, pal.err, pal.errBg)
        detail.validityStatus == CertValidityStatus.EXPIRED ->
            Triple(Icons.Rounded.WarningAmber, pal.warn, pal.warnBg)
        detail.validityStatus == CertValidityStatus.NOT_YET_VALID ->
            Triple(Icons.Rounded.Schedule, pal.info, pal.infoBg)
        detail.chainStatus == TrustChainStatus.PARTIAL_MISSING_ISSUER ->
            Triple(Icons.Rounded.WarningAmber, pal.warn, pal.warnBg)
        else ->
            Triple(Icons.Rounded.VerifiedUser, pal.ok, pal.okBg)
    }

    val (chainTint, chainBg) = when (detail.chainStatus) {
        TrustChainStatus.SELF_SIGNED_ROOT,
        TrustChainStatus.VERIFIED_TO_ROOT,
        -> pal.ok to pal.okBg
        TrustChainStatus.PARTIAL_MISSING_ISSUER -> pal.warn to pal.warnBg
        TrustChainStatus.BROKEN_SIGNATURE -> pal.err to pal.errBg
    }

    val (validityLabel, valTint, valBg) = validityBadge(detail, pal)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceRaised,
        border = BorderStroke(0.75.dp, c.divider.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trust_store_cert_card_${detail.entry.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = detail.chainSummary,
                        tint = statusTint,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = detail.entry.subjectCn,
                        color = c.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Issuer: ${detail.entry.issuerCn}",
                        color = c.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = folderDisplayName(detail.folder),
                            textColor = pal.info,
                            bgColor = pal.infoBg,
                        )
                        StatusPill(
                            text = sourceDisplayName(detail.entry.source),
                            textColor = c.textSecondary,
                            bgColor = c.pressed,
                        )
                        if (detail.isCa) {
                            StatusPill(
                                text = "CA",
                                textColor = c.textSecondary,
                                bgColor = c.pressed,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = c.divider.copy(alpha = 0.35f), thickness = 0.5.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${detail.entry.validFrom}  →  ${detail.entry.validUntil}",
                    color = c.textSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
                StatusPill(text = validityLabel, textColor = valTint, bgColor = valBg)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = detail.chainSummary,
                    textColor = chainTint,
                    bgColor = chainBg,
                )
                Text(
                    text = detail.keyAlgorithmSummary,
                    color = c.textTertiary,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun TrustStoreDetailSheet(
    detail: TrustStoreCertDetail,
    c: PdfColors,
    pal: TrustSemanticPalette,
    onCopy: (String, String) -> Unit,
    onRemove: () -> Unit,
) {
    val (valLabel, valTint, valBg) = validityBadge(detail, pal)
    val nowMs = remember { System.currentTimeMillis() }
    val progress = remember(detail, nowMs) {
        val span = (detail.notAfterMs - detail.notBeforeMs).coerceAtLeast(1L)
        ((nowMs - detail.notBeforeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(text = valLabel, textColor = valTint, bgColor = valBg)
                StatusPill(text = folderDisplayName(detail.folder), textColor = pal.info, bgColor = pal.infoBg)
                StatusPill(text = sourceDisplayName(detail.entry.source), textColor = c.textSecondary, bgColor = c.pressed)
            }
            Text(
                text = detail.entry.subjectCn,
                color = c.text,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (detail.entry.organization.isNotBlank()) {
                Text(
                    text = detail.entry.organization,
                    color = c.textSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        // Validity Timeline
        DetailSectionCard(title = "Validity Period", c = c) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Not Before", color = c.textTertiary, fontSize = 11.sp)
                    Text(
                        detail.entry.validFrom,
                        color = c.text,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Not After", color = c.textTertiary, fontSize = 11.sp)
                    Text(
                        detail.entry.validUntil,
                        color = c.text,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = valTint,
                trackColor = c.divider.copy(alpha = 0.45f),
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            val timelineNote = when (detail.validityStatus) {
                CertValidityStatus.VALID_NOW ->
                    "Currently active · ${detail.daysRemaining} days remaining (${(progress * 100).toInt()}% elapsed)"
                CertValidityStatus.EXPIRED ->
                    "Expired ${abs(detail.daysRemaining)} days ago — retained only for verifying signatures created before expiry"
                CertValidityStatus.NOT_YET_VALID ->
                    "Not yet valid — activates on ${detail.entry.validFrom}"
            }
            Text(text = timelineNote, color = c.textSecondary, fontSize = 12.sp)
        }

        // Visual Issuer Chain Verification Tree
        DetailSectionCard(title = "Issuer Chain Verification", c = c) {
            val (chainTint, chainBg) = when (detail.chainStatus) {
                TrustChainStatus.SELF_SIGNED_ROOT,
                TrustChainStatus.VERIFIED_TO_ROOT,
                -> pal.ok to pal.okBg
                TrustChainStatus.PARTIAL_MISSING_ISSUER -> pal.warn to pal.warnBg
                TrustChainStatus.BROKEN_SIGNATURE -> pal.err to pal.errBg
            }
            StatusPill(text = detail.chainSummary, textColor = chainTint, bgColor = chainBg)
            Spacer(Modifier.height(4.dp))
            detail.chainLinks.forEachIndexed { idx, link ->
                ChainLinkNode(
                    link = link,
                    isFirst = idx == 0,
                    isLast = idx == detail.chainLinks.lastIndex,
                    c = c,
                    pal = pal,
                )
            }
        }

        // Cryptographic Details
        DetailSectionCard(title = "Cryptographic Metadata", c = c) {
            MetaRow("Key Algorithm", detail.keyAlgorithmSummary, c)
            MetaRow("Signature Algorithm", detail.signatureAlgorithm, c)
            MetaRow("Serial Number", detail.serialHex.ifBlank { "—" }, c, mono = true)
            MetaRow("Basic Constraints", if (detail.isCa) "CA: TRUE" else "CA: FALSE", c)
            MetaRow("Self-Signed", if (detail.isSelfSigned) "Yes" else "No", c)
            MetaRow("Subject DN", detail.subjectDn.ifBlank { "—" }, c)
            MetaRow("Issuer DN", detail.issuerDn.ifBlank { "—" }, c)
            MetaRow("Source File", detail.entry.certFileName.ifBlank { "—" }, c, mono = true)
        }

        // Copyable Fingerprints
        DetailSectionCard(title = "Fingerprints", c = c) {
            FingerprintRow("SHA-256", detail.sha256Fingerprint, c, onCopy, "trust_store_copy_sha256")
            HorizontalDivider(color = c.divider.copy(alpha = 0.4f), thickness = 0.5.dp)
            FingerprintRow("SHA-1", detail.sha1Fingerprint, c, onCopy, "trust_store_copy_sha1")
        }

        if (detail.entry.source != "BUNDLED_CA") {
            OutlinedButton(
                onClick = onRemove,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = pal.err),
                border = BorderStroke(1.dp, pal.err.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("trust_store_remove_cert"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Remove from Trust Store", fontWeight = FontWeight.Medium)
            }
        } else {
            Text(
                text = "Bundled public India CA certificate — read-only.",
                color = c.textTertiary,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun ChainLinkNode(
    link: TrustChainLink,
    isFirst: Boolean,
    isLast: Boolean,
    c: PdfColors,
    pal: TrustSemanticPalette,
) {
    val (icon: ImageVector, tint: Color, bg: Color) = when (link.linkStatus) {
        TrustChainLinkStatus.SELF_SIGNED_ROOT,
        TrustChainLinkStatus.VERIFIED_PARENT,
        -> Triple(Icons.Rounded.CheckCircle, pal.ok, pal.okBg)
        TrustChainLinkStatus.MISSING_PARENT ->
            Triple(Icons.Rounded.WarningAmber, pal.warn, pal.warnBg)
        TrustChainLinkStatus.SIGNATURE_INVALID ->
            Triple(Icons.Rounded.ErrorOutline, pal.err, pal.errBg)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(10.dp)
                    .background(if (isFirst) Color.Transparent else c.divider),
            )
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = link.detail,
                    tint = tint,
                    modifier = Modifier.size(14.dp),
                )
            }
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .background(if (isLast) Color.Transparent else c.divider),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 6.dp, bottom = if (isLast) 2.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = link.subjectCn,
                color = c.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Issued by ${link.issuerCn} · ${link.validFrom} → ${link.validUntil}",
                color = c.textSecondary,
                fontSize = 11.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = link.detail,
                    color = tint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = link.sha256Short,
                    color = c.textTertiary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun DetailSectionCard(
    title: String,
    c: PdfColors,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = c.surfaceRaised,
        border = BorderStroke(0.75.dp, c.divider.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = c.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}

@Composable
private fun MetaRow(
    label: String,
    value: String,
    c: PdfColors,
    mono: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(text = label, color = c.textTertiary, fontSize = 11.sp)
        Text(
            text = value,
            color = c.text,
            fontSize = 12.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        )
    }
}

@Composable
private fun FingerprintRow(
    label: String,
    value: String,
    c: PdfColors,
    onCopy: (String, String) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCopy(label, value) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, color = c.textTertiary, fontSize = 11.sp)
            Text(
                text = value,
                color = c.text,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 16.sp,
            )
        }
        IconButton(
            onClick = { onCopy(label, value) },
            modifier = Modifier.testTag(testTag),
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy $label fingerprint",
                tint = c.accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    textColor: Color,
    bgColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

private fun validityBadge(
    detail: TrustStoreCertDetail,
    pal: TrustSemanticPalette,
): Triple<String, Color, Color> = when (detail.validityStatus) {
    CertValidityStatus.VALID_NOW -> Triple("Valid · ${detail.daysRemaining}d left", pal.ok, pal.okBg)
    CertValidityStatus.EXPIRED -> Triple("Expired · ${abs(detail.daysRemaining)}d ago", pal.warn, pal.warnBg)
    CertValidityStatus.NOT_YET_VALID -> Triple("Not yet valid", pal.info, pal.infoBg)
}

private fun folderDisplayName(folder: String): String = when (folder.lowercase(Locale.US)) {
    "cca" -> "CCA"
    "emudhra" -> "eMudhra"
    "ncode" -> "nCode"
    "nic" -> "NIC"
    "other_india_ca" -> "Other CA"
    "user" -> "User"
    else -> folder.replaceFirstChar { it.uppercase(Locale.US) }
}

private fun sourceDisplayName(source: String): String = when (source) {
    "BUNDLED_CA" -> "Bundled"
    "IMPORTED_CA" -> "Imported"
    "OWN_DIGITAL_ID" -> "Digital ID"
    "USER_TRUSTED" -> "Trusted"
    else -> source
}
