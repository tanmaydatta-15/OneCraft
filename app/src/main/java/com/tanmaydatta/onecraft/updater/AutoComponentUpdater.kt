/*
 * OneCraft — Silent Background Component & VCDIFF Delta App Updater
 *
 * Uses WorkManager (NetworkType.CONNECTED) with HTTP ETag / If-None-Match conditional requests to:
 *   1. Silently keep yt-dlp and hosted non-executable data/asset bundles in filesDir/ current
 *      using SHA-256 verification and atomic temp-file swap + rollback on failure.
 *   2. Silently check update_manifest.json on tanmaydatta-15/OneCraft-, pre-download and
 *      SHA-256-verify update-arm64.patch (via VcdiffPatchApplier), and expose a single
 *      one-tap "Restart to update" StateFlow handed straight to PackageInstaller.
 *
 * SECURITY: Never downloads, loads, or executes external .dex / .jar / Kotlin code at runtime.
 */
package com.tanmaydatta.onecraft.updater

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanmaydatta.onecraft.BuildConfig
import com.tanmaydatta.onecraft.data.local.UpdateChannelPref
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReadyAppUpdate(
    val versionLabel: String,
    val targetVersionCode: Long,
    val apkFile: File,
    val release: AppReleaseInfo,
)

object AutoComponentUpdater {
    private const val TAG = "AutoComponentUpdater"
    private const val PREFS_NAME = "onecraft_auto_component_prefs"
    private const val KEY_MANIFEST_ETAG = "manifest_etag"
    private const val KEY_YTDLP_LAST_CHECK_MS = "ytdlp_last_check_ms"
    private const val KEY_READY_APK_PATH = "ready_apk_path"
    private const val KEY_READY_VERSION_LABEL = "ready_version_label"
    private const val KEY_READY_VERSION_CODE = "ready_version_code"
    private const val KEY_DISMISSED_VERSION = "dismissed_ready_version"
    private const val WORK_PERIODIC_COMPONENTS = "onecraft_auto_components_periodic"
    private const val WORK_LAUNCH_COMPONENTS = "onecraft_auto_components_launch"
    private const val WORK_PERIODIC_APP_UPDATE = "onecraft_silent_app_update_periodic"
    private const val WORK_LAUNCH_APP_UPDATE = "onecraft_silent_app_update_launch"
    private const val YTDLP_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    internal const val DEFAULT_GITHUB_REPO = "tanmaydatta-15/OneCraft-"

    private val _readyAppUpdate = MutableStateFlow<ReadyAppUpdate?>(null)
    val readyAppUpdate: StateFlow<ReadyAppUpdate?> = _readyAppUpdate.asStateFlow()

    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun schedule(context: Context) {
        val appCtx = context.applicationContext
        restorePersistedReadyUpdate(appCtx)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        runCatching {
            val wm = WorkManager.getInstance(appCtx)
            wm.enqueueUniqueWork(
                WORK_LAUNCH_COMPONENTS,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<AutoComponentUpdaterWorker>()
                    .setConstraints(constraints)
                    .build(),
            )
            wm.enqueueUniquePeriodicWork(
                WORK_PERIODIC_COMPONENTS,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AutoComponentUpdaterWorker>(12, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build(),
            )
            wm.enqueueUniqueWork(
                WORK_LAUNCH_APP_UPDATE,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SilentAppUpdateWorker>()
                    .setConstraints(constraints)
                    .build(),
            )
            wm.enqueueUniquePeriodicWork(
                WORK_PERIODIC_APP_UPDATE,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SilentAppUpdateWorker>(12, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build(),
            )
        }.onFailure { err ->
            Log.w(TAG, "Unable to schedule background updaters: ${err.message}")
        }
    }

    fun dismissReadyBanner(context: Context, versionLabel: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_VERSION, versionLabel)
            .apply()
        _readyAppUpdate.value = null
    }

    fun installReadyUpdate(context: Context): Result<Unit> {
        val ready = _readyAppUpdate.value
            ?: return Result.failure(IllegalStateException("No staged update available"))
        if (!ready.apkFile.isFile) {
            clearReadyUpdate(context)
            return Result.failure(IllegalStateException("Staged update file missing"))
        }
        val manager = AppUpdateManager(context.applicationContext)
        return if (!manager.canInstallPackages()) {
            manager.openInstallPermissionSettings()
            Result.failure(IllegalStateException("Allow OneCraft to install updates, then tap Restart to update."))
        } else {
            manager.installApk(ready.apkFile)
        }
    }

    internal fun restorePersistedReadyUpdate(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(KEY_READY_APK_PATH, null) ?: return
        val label = prefs.getString(KEY_READY_VERSION_LABEL, null) ?: return
        val targetCode = prefs.getLong(KEY_READY_VERSION_CODE, 0L)
        val dismissed = prefs.getString(KEY_DISMISSED_VERSION, null)
        val file = File(path)
        if (!file.isFile || targetCode in 1..BuildConfig.VERSION_CODE.toLong()) {
            clearReadyUpdate(context)
            return
        }
        if (dismissed == label) return
        _readyAppUpdate.value = ReadyAppUpdate(
            versionLabel = label,
            targetVersionCode = targetCode,
            apkFile = file,
            release = AppReleaseInfo(
                tagName = label,
                title = "OneCraft $label",
                releaseNotes = "Downloaded in the background and verified with SHA-256.",
                apkDownloadUrl = null,
                apkSizeBytes = file.length(),
                releasePageUrl = "https://github.com/$DEFAULT_GITHUB_REPO/releases",
                isPrerelease = false,
                isUpdateAvailable = true,
                resolvedVersionLabel = label,
                targetVersionCode = targetCode,
            ),
        )
    }

    internal fun saveReadyUpdate(context: Context, ready: ReadyAppUpdate) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_READY_APK_PATH, ready.apkFile.absolutePath)
            .putString(KEY_READY_VERSION_LABEL, ready.versionLabel)
            .putLong(KEY_READY_VERSION_CODE, ready.targetVersionCode)
            .apply()
        if (prefs.getString(KEY_DISMISSED_VERSION, null) != ready.versionLabel) {
            _readyAppUpdate.value = ready
        }
    }

    internal fun clearReadyUpdate(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_READY_APK_PATH)
            .remove(KEY_READY_VERSION_LABEL)
            .remove(KEY_READY_VERSION_CODE)
            .apply()
        _readyAppUpdate.value = null
    }

    internal fun getManifestEtag(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MANIFEST_ETAG, null)

    internal fun setManifestEtag(context: Context, etag: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MANIFEST_ETAG, etag)
            .apply()
    }

    internal fun shouldCheckYtDlp(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_YTDLP_LAST_CHECK_MS, 0L)
        return nowMs - last >= YTDLP_CHECK_INTERVAL_MS
    }

    internal fun markYtDlpChecked(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_YTDLP_LAST_CHECK_MS, nowMs)
            .apply()
    }

    /**
     * Downloads a non-executable data/asset bundle using ETag + SHA-256 verification
     * and atomically swaps it into [targetFile] with rollback on failure.
     */
    suspend fun updateDataBundleIfChanged(
        context: Context,
        bundleKey: String,
        url: String,
        expectedSha256: String?,
        targetFile: File,
    ): Boolean = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val etagKey = "bundle_etag_$bundleKey"
        val prevEtag = prefs.getString(etagKey, null)

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "OneCraft-AutoComponent/3.0")
        if (!prevEtag.isNullOrBlank()) {
            reqBuilder.header("If-None-Match", prevEtag)
        }

        val tmpFile = File(targetFile.parentFile ?: context.filesDir, ".${targetFile.name}.tmp")
        val backupFile = File(targetFile.parentFile ?: context.filesDir, ".${targetFile.name}.bak")
        try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 304) return@withContext false
                if (!resp.isSuccessful) return@withContext false
                val body = resp.body ?: return@withContext false
                targetFile.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output -> input.copyTo(output) }
                }
                if (!expectedSha256.isNullOrBlank()) {
                    val actual = sha256Hex(tmpFile)
                    if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                        tmpFile.delete()
                        Log.w(TAG, "Bundle SHA-256 mismatch for $bundleKey")
                        return@withContext false
                    }
                }
                val swapped = atomicReplaceWithRollback(tmpFile, targetFile, backupFile)
                if (swapped) {
                    val newEtag = resp.header("ETag")
                    if (!newEtag.isNullOrBlank()) {
                        prefs.edit().putString(etagKey, newEtag).apply()
                    }
                }
                swapped
            }
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            Log.w(TAG, "Data bundle update skipped for $bundleKey: ${t.message}")
            false
        }
    }

    internal fun atomicReplaceWithRollback(tmpFile: File, targetFile: File, backupFile: File): Boolean {
        if (!tmpFile.isFile) return false
        runCatching { if (backupFile.exists()) backupFile.delete() }
        val hadOriginal = targetFile.isFile
        if (hadOriginal && !targetFile.renameTo(backupFile)) {
            return false
        }
        return if (tmpFile.renameTo(targetFile)) {
            runCatching { if (backupFile.exists()) backupFile.delete() }
            true
        } else {
            // Rollback original file if swap failed
            if (hadOriginal && backupFile.isFile) {
                runCatching { backupFile.renameTo(targetFile) }
            }
            runCatching { tmpFile.delete() }
            false
        }
    }

    internal fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

class AutoComponentUpdaterWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (AutoComponentUpdater.shouldCheckYtDlp(applicationContext)) {
            runCatching {
                YoutubeDL.getInstance().init(applicationContext)
                YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.STABLE)
                AutoComponentUpdater.markYtDlpChecked(applicationContext)
            }.onFailure { err ->
                Log.w("AutoComponentUpdater", "Silent yt-dlp check skipped: ${err.message}")
            }
        }
        Result.success()
    }
}

class SilentAppUpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val manifestUrl = "https://github.com/${AutoComponentUpdater.DEFAULT_GITHUB_REPO}/releases/latest/download/update_manifest.json"
            val prevEtag = AutoComponentUpdater.getManifestEtag(applicationContext)

            // Conditional ETag check so unchanged manifests cost almost zero bandwidth.
            val probeReq = Request.Builder()
                .url(manifestUrl)
                .header("User-Agent", "OneCraft-Updater/3.0")
                .apply { if (!prevEtag.isNullOrBlank()) header("If-None-Match", prevEtag) }
                .build()

            val (notModified, newEtag) = runCatching {
                AutoComponentUpdater.httpClient.newCall(probeReq).execute().use { resp ->
                    (resp.code == 304) to resp.header("ETag")
                }
            }.getOrDefault(false to null)

            if (notModified) {
                AutoComponentUpdater.restorePersistedReadyUpdate(applicationContext)
                return@withContext Result.success()
            }

            val manager = AppUpdateManager(applicationContext)
            val outcome = manager.checkForUpdate(
                repoInput = AutoComponentUpdater.DEFAULT_GITHUB_REPO,
                directFeedUrl = "",
                channel = UpdateChannelPref.STABLE,
            )
            if (outcome is UpdateCheckOutcome.UpdateAvailable) {
                if (!newEtag.isNullOrBlank()) {
                    AutoComponentUpdater.setManifestEtag(applicationContext, newEtag)
                }
                val release = outcome.release
                // Only silently pre-stage verified delta patches in background to save data.
                if (release.isDeltaPatchApplicable && !release.patchDownloadUrl.isNullOrBlank()) {
                    val prepared = manager.downloadAndPrepareUpdate(
                        release = release,
                        forceFullApk = false,
                        onProgress = {},
                        onStage = {},
                    )
                    prepared.onSuccess { apkFile ->
                        AutoComponentUpdater.saveReadyUpdate(
                            applicationContext,
                            ReadyAppUpdate(
                                versionLabel = release.resolvedVersionLabel,
                                targetVersionCode = release.targetVersionCode,
                                apkFile = apkFile,
                                release = release,
                            ),
                        )
                    }.onFailure { err ->
                        Log.w("SilentAppUpdateWorker", "Silent patch staging skipped: ${err.message}")
                    }
                }
            } else if (outcome is UpdateCheckOutcome.UpToDate) {
                if (!newEtag.isNullOrBlank()) {
                    AutoComponentUpdater.setManifestEtag(applicationContext, newEtag)
                }
                AutoComponentUpdater.clearReadyUpdate(applicationContext)
            }
            Result.success()
        } catch (t: Throwable) {
            Log.w("SilentAppUpdateWorker", "Silent update check skipped: ${t.message}")
            Result.success()
        }
    }
}
