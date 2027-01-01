package com.tanmaydatta.onecraft.data.subscriptions

import android.app.Activity
import android.content.Context
import android.content.IntentSender
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.tanmaydatta.onecraft.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

@Immutable
data class GoogleAccountProfile(
    val email: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val lastSyncMs: Long = 0L,
)

sealed interface YouTubeSyncOutcome {
    data class Success(val channelCount: Int) : YouTubeSyncOutcome
    data class NeedsAuthorization(val pendingIntentSender: IntentSender) : YouTubeSyncOutcome
    data class Error(val message: String) : YouTubeSyncOutcome
}

/**
 * Passwordless Google Sign-In via Jetpack Credential Manager + YouTube Data API v3
 * (`youtube.readonly`) sync into local `filesDir/subscriptions.json`.
 *
 * Reads Web Client ID exclusively from `BuildConfig.GOOGLE_WEB_CLIENT_ID` (Secrets panel / `.env`).
 * Never crashes if blank or unconfigured.
 */
object GoogleYouTubeAuthManager {
    const val YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val PREFS_NAME = "onecraft_google_account"
    private const val KEY_EMAIL = "email"
    private const val KEY_NAME = "display_name"
    private const val KEY_AVATAR = "avatar_url"
    private const val KEY_LAST_SYNC = "last_sync_ms"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private var prefs: SharedPreferences? = null
    private val _profile = MutableStateFlow<GoogleAccountProfile?>(null)
    val profile: StateFlow<GoogleAccountProfile?> = _profile.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val email = sp.getString(KEY_EMAIL, null)?.takeIf { it.isNotBlank() }
        if (email != null) {
            _profile.value = GoogleAccountProfile(
                email = email,
                displayName = sp.getString(KEY_NAME, null).orEmpty().ifBlank { email.substringBefore('@') },
                avatarUrl = sp.getString(KEY_AVATAR, null)?.takeIf { it.isNotBlank() },
                lastSyncMs = sp.getLong(KEY_LAST_SYNC, 0L),
            )
        }
    }

    fun isConfigured(): Boolean {
        val id = safeWebClientId()
        return id.isNotBlank() && !id.contains("YOUR_", ignoreCase = true)
    }

    private fun safeWebClientId(): String = runCatching {
        BuildConfig.GOOGLE_WEB_CLIENT_ID.trim()
    }.getOrDefault("")

    /**
     * Attempts silent/auto-selected Google Sign-In when previously authorized on the device.
     * Safe no-op if unconfigured or offline.
     */
    suspend fun signIn(
        activity: Activity,
        autoSelectOnly: Boolean = false,
    ): Result<GoogleAccountProfile> = withContext(Dispatchers.Main) {
        init(activity)
        val clientId = safeWebClientId()
        if (clientId.isBlank() || clientId.contains("YOUR_", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Set GOOGLE_WEB_CLIENT_ID in AI Studio Secrets (and register your app SHA-1 in Google Cloud) to enable Google Sign-In."
                )
            )
        }
        runCatching {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(autoSelectOnly)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(activity)
            val response = credentialManager.getCredential(activity, request)
            val cred = response.credential
            if (cred is CustomCredential &&
                cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val email = googleCred.id
                val name = googleCred.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore('@')
                val avatar = googleCred.profilePictureUri?.toString()
                val saved = GoogleAccountProfile(
                    email = email,
                    displayName = name,
                    avatarUrl = avatar,
                    lastSyncMs = _profile.value?.lastSyncMs ?: 0L,
                )
                persistProfile(saved)
                _profile.value = saved
                saved
            } else {
                error("Unexpected credential type returned by Google Sign-In.")
            }
        }.recoverCatching { err ->
            when (err) {
                is GetCredentialCancellationException -> throw IllegalStateException("Google Sign-In cancelled")
                is NoCredentialException -> throw IllegalStateException("No Google account available on this device")
                else -> throw err
            }
        }
    }

    /**
     * Requests `youtube.readonly` via Play Services AuthorizationClient and fetches all
     * pages of `subscriptions?part=snippet&mine=true&maxResults=50` into `subscriptions.json`.
     */
    suspend fun authorizeAndSyncSubscriptions(activity: Activity): YouTubeSyncOutcome =
        withContext(Dispatchers.IO) {
            init(activity)
            SubscriptionsJsonStore.init(activity)
            if (_profile.value == null) {
                val signInRes = signIn(activity, autoSelectOnly = false)
                if (signInRes.isFailure) {
                    return@withContext YouTubeSyncOutcome.Error(
                        signInRes.exceptionOrNull()?.message ?: "Sign in with Google first"
                    )
                }
            }
            _isSyncing.value = true
            try {
                val authRequest = AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(Scope(YOUTUBE_READONLY_SCOPE)))
                    .build()
                val authResult = authorizeWithClient(activity, authRequest)
                    ?: return@withContext YouTubeSyncOutcome.Error("Authorization was cancelled or failed")
                if (authResult.hasResolution()) {
                    val intentSender = authResult.pendingIntent?.intentSender
                        ?: return@withContext YouTubeSyncOutcome.Error("Missing authorization prompt")
                    return@withContext YouTubeSyncOutcome.NeedsAuthorization(intentSender)
                }
                val token = authResult.accessToken
                    ?: return@withContext YouTubeSyncOutcome.Error("Google did not return an access token")
                fetchAndStoreSubscriptions(token)
            } catch (t: Throwable) {
                YouTubeSyncOutcome.Error(t.message ?: "Failed to sync YouTube subscriptions")
            } finally {
                _isSyncing.value = false
            }
        }

    /** Completes subscription sync after the user approves the `AuthorizationClient` consent intent. */
    suspend fun handleAuthorizationIntentResult(
        activity: Activity,
        resultData: android.content.Intent?,
    ): YouTubeSyncOutcome = withContext(Dispatchers.IO) {
        init(activity)
        SubscriptionsJsonStore.init(activity)
        _isSyncing.value = true
        try {
            val authResult = runCatching {
                Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(resultData)
            }.getOrNull() ?: return@withContext YouTubeSyncOutcome.Error("Authorization cancelled")
            val token = authResult.accessToken
                ?: return@withContext YouTubeSyncOutcome.Error("No access token granted for YouTube")
            fetchAndStoreSubscriptions(token)
        } catch (t: Throwable) {
            YouTubeSyncOutcome.Error(t.message ?: "Failed to finish YouTube sync")
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun authorizeWithClient(
        activity: Activity,
        request: AuthorizationRequest,
    ): AuthorizationResult? = suspendCancellableCoroutine { cont ->
        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { res ->
                if (cont.isActive) cont.resume(res)
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume(null)
            }
    }

    private suspend fun fetchAndStoreSubscriptions(accessToken: String): YouTubeSyncOutcome =
        withContext(Dispatchers.IO) {
            val allChannels = mutableListOf<SubscribedChannel>()
            var pageToken: String? = null
            var pages = 0

            while (pages < 10) {
                pages++
                val pageParam = if (!pageToken.isNullOrBlank()) {
                    "&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}"
                } else ""
                val url = "https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50$pageParam"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .build()

                val bodyStr = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errText = resp.body?.string().orEmpty().take(180)
                        return@withContext YouTubeSyncOutcome.Error(
                            "YouTube API error (${resp.code}): ${errText.ifBlank { resp.message }}"
                        )
                    }
                    resp.body?.string().orEmpty()
                }

                val root = JSONObject(bodyStr)
                val items = root.optJSONArray("items") ?: break
                for (i in 0 until items.length()) {
                    val snippet = items.optJSONObject(i)?.optJSONObject("snippet") ?: continue
                    val resourceId = snippet.optJSONObject("resourceId") ?: continue
                    val channelId = resourceId.optString("channelId").trim()
                    val title = snippet.optString("title").trim()
                    if (channelId.isBlank() || title.isBlank()) continue
                    val thumbs = snippet.optJSONObject("thumbnails")
                    val avatar = thumbs?.optJSONObject("medium")?.optString("url")
                        ?.takeIf { it.isNotBlank() }
                        ?: thumbs?.optJSONObject("default")?.optString("url")?.takeIf { it.isNotBlank() }
                    allChannels += SubscribedChannel(
                        id = channelId,
                        name = title,
                        avatarUrl = avatar,
                        handle = null,
                        source = SubscribedChannel.SOURCE_GOOGLE_SYNC,
                    )
                }
                pageToken = root.optString("nextPageToken").takeIf { it.isNotBlank() } ?: break
            }

            SubscriptionsJsonStore.replaceGoogleSyncedChannels(allChannels)
            val now = System.currentTimeMillis()
            _profile.value?.let { current ->
                val updated = current.copy(lastSyncMs = now)
                persistProfile(updated)
                _profile.value = updated
            }
            YouTubeFeedLoader.refreshFeedForChannels(SubscriptionsJsonStore.state.value.channels)
            YouTubeSyncOutcome.Success(allChannels.size)
        }

    suspend fun signOut(context: Context, clearSyncedChannels: Boolean = false) =
        withContext(Dispatchers.IO) {
            init(context)
            runCatching {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            }
            prefs?.edit()?.clear()?.apply()
            _profile.value = null
            if (clearSyncedChannels) {
                SubscriptionsJsonStore.clearSyncedAccountData()
            }
        }

    private fun persistProfile(p: GoogleAccountProfile) {
        prefs?.edit()
            ?.putString(KEY_EMAIL, p.email)
            ?.putString(KEY_NAME, p.displayName)
            ?.putString(KEY_AVATAR, p.avatarUrl)
            ?.putLong(KEY_LAST_SYNC, p.lastSyncMs)
            ?.apply()
    }
}
