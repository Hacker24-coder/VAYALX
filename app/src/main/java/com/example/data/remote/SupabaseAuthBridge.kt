package com.example.data.remote

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private val Context.supabaseSessionDataStore by preferencesDataStore(name = "vayalx_supabase_session")

data class PersistedSupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val email: String,
    val expiresAtMs: Long,
    val firebaseUid: String,
    val lockedRole: String
)

class SupabaseSessionStore(private val context: Context) {
    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val EMAIL = stringPreferencesKey("email")
        val EXPIRES_AT_MS = longPreferencesKey("expires_at_ms")
        val FIREBASE_UID = stringPreferencesKey("firebase_uid")
        val LOCKED_ROLE = stringPreferencesKey("locked_role")
    }

    suspend fun save(session: PersistedSupabaseSession) {
        context.supabaseSessionDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = session.accessToken
            prefs[Keys.REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.EMAIL] = session.email
            prefs[Keys.EXPIRES_AT_MS] = session.expiresAtMs
            prefs[Keys.FIREBASE_UID] = session.firebaseUid
            prefs[Keys.LOCKED_ROLE] = session.lockedRole
        }
    }

    suspend fun read(): PersistedSupabaseSession? {
        val prefs = context.supabaseSessionDataStore.data.first()
        val access = prefs[Keys.ACCESS_TOKEN].orEmpty()
        val refresh = prefs[Keys.REFRESH_TOKEN].orEmpty()
        if (access.isBlank() || refresh.isBlank()) return null
        return PersistedSupabaseSession(
            accessToken = access,
            refreshToken = refresh,
            email = prefs[Keys.EMAIL].orEmpty(),
            expiresAtMs = prefs[Keys.EXPIRES_AT_MS] ?: 0L,
            firebaseUid = prefs[Keys.FIREBASE_UID].orEmpty(),
            lockedRole = prefs[Keys.LOCKED_ROLE].orEmpty()
        )
    }

    suspend fun clear() {
        context.supabaseSessionDataStore.edit { it.clear() }
    }
}

sealed interface SupabaseOtpSendResult {
    data class Sent(val email: String, val message: String) : SupabaseOtpSendResult
    data class RateLimited(val message: String) : SupabaseOtpSendResult
    data class Failed(val message: String) : SupabaseOtpSendResult
}

sealed interface SupabaseOtpVerifyResult {
    data class Authenticated(
        val email: String,
        val firebaseUid: String,
        val role: String,
        val roleLocked: Boolean
    ) : SupabaseOtpVerifyResult

    data class InvalidOtp(val message: String) : SupabaseOtpVerifyResult
    data class Expired(val message: String) : SupabaseOtpVerifyResult
    data class Failed(val message: String) : SupabaseOtpVerifyResult
}

@JsonClass(generateAdapter = true)
data class FirebaseIdentityBridgeResponse(
    val firebaseCustomToken: String,
    val firebaseUid: String,
    val role: String,
    val roleLocked: Boolean,
    val email: String,
    val supabaseUserId: String
)

/**
 * Integrates Supabase Auth (6-digit numerical Email OTP only; SMS disabled) with Firebase Auth
 * via the server-side `firebase-identity-bridge` Edge Function, and retains user sessions
 * across app restarts using DataStore.
 */
class SupabaseAuthBridge(
    private val context: Context,
    private val supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val supabaseKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY
) {
    private val store = SupabaseSessionStore(context.applicationContext)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val bridgeAdapter = moshi.adapter(FirebaseIdentityBridgeResponse::class.java)

    val isConfigured: Boolean
        get() {
            val url = supabaseUrl.trim()
            val key = supabaseKey.trim()
            return url.startsWith("https://") &&
                !url.startsWith("YOUR_") &&
                key.isNotBlank() &&
                !key.startsWith("YOUR_")
        }

    private fun baseUrl(): String = supabaseUrl.trim().trimEnd('/')

    /**
     * Dispatches a 6-digit numerical Email OTP via Supabase Auth.
     * SMS / Phone auth is never used.
     */
    suspend fun sendEmailOtp(email: String): SupabaseOtpSendResult = withContext(Dispatchers.IO) {
        val trimmed = email.trim().lowercase()
        if (!EmailVerificationValidator.isValidEmail(trimmed)) {
            return@withContext SupabaseOtpSendResult.Failed("Enter a valid email address.")
        }
        if (!isConfigured) {
            return@withContext SupabaseOtpSendResult.Failed("Supabase Auth is not configured in .env.")
        }

        val payload = JSONObject()
            .put("email", trimmed)
            .put("create_user", true)
            .toString()

        val request = Request.Builder()
            .url("${baseUrl()}/auth/v1/otp")
            .header("apikey", supabaseKey.trim())
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> SupabaseOtpSendResult.Sent(
                        email = trimmed,
                        message = "A 6-digit verification code was sent to $trimmed. It expires in 5 minutes."
                    )
                    response.code == 429 -> SupabaseOtpSendResult.RateLimited(
                        extractSupabaseError(rawBody) ?: "Too many OTP requests. Please wait 60 seconds before resending."
                    )
                    else -> SupabaseOtpSendResult.Failed(
                        extractSupabaseError(rawBody) ?: "Unable to send Email OTP (${response.code})."
                    )
                }
            }
        }.getOrElse { err ->
            SupabaseOtpSendResult.Failed("Network error sending OTP: ${err.localizedMessage ?: "check connection"}")
        }
    }

    /**
     * Verifies the 6-digit numerical Email OTP with Supabase Auth, exchanges the Supabase JWT
     * for a Firebase Custom Token via the Edge Function bridge, and signs into Firebase Auth.
     */
    suspend fun verifyEmailOtpAndBridgeToFirebase(
        email: String,
        otpCode: String
    ): SupabaseOtpVerifyResult = withContext(Dispatchers.IO) {
        val trimmedEmail = email.trim().lowercase()
        val code = otpCode.trim()
        if (!EmailVerificationValidator.isValidEmail(trimmedEmail)) {
            return@withContext SupabaseOtpVerifyResult.Failed("Enter a valid email address.")
        }
        if (!EmailVerificationValidator.isValidSixDigitOtp(code)) {
            return@withContext SupabaseOtpVerifyResult.InvalidOtp("Enter the 6-digit numerical code sent to $trimmedEmail.")
        }
        if (!isConfigured) {
            return@withContext SupabaseOtpVerifyResult.Failed("Supabase Auth is not configured.")
        }

        val verifyPayload = JSONObject()
            .put("email", trimmedEmail)
            .put("token", code)
            .put("type", "email")
            .toString()

        val verifyReq = Request.Builder()
            .url("${baseUrl()}/auth/v1/verify")
            .header("apikey", supabaseKey.trim())
            .header("Content-Type", "application/json")
            .post(verifyPayload.toRequestBody(jsonMediaType))
            .build()

        val authTokens = runCatching {
            httpClient.newCall(verifyReq).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = extractSupabaseError(rawBody).orEmpty()
                    val lower = msg.lowercase()
                    return@withContext when {
                        lower.contains("expired") -> SupabaseOtpVerifyResult.Expired(
                            "This 6-digit code has expired. Tap Resend Code to get a new one."
                        )
                        lower.contains("invalid") || lower.contains("token") || response.code in listOf(400, 401, 403, 422) ->
                            SupabaseOtpVerifyResult.InvalidOtp(
                                msg.ifBlank { "Incorrect 6-digit code. Please check your inbox and try again." }
                            )
                        else -> SupabaseOtpVerifyResult.Failed(msg.ifBlank { "OTP verification failed (${response.code})." })
                    }
                }
                JSONObject(rawBody)
            }
        }.getOrElse { err ->
            return@withContext SupabaseOtpVerifyResult.Failed(
                "Network error verifying OTP: ${err.localizedMessage ?: "check connection"}"
            )
        }

        val accessToken = authTokens.optString("access_token")
        val refreshToken = authTokens.optString("refresh_token")
        val expiresInSec = authTokens.optLong("expires_in", 3600L)
        if (accessToken.isBlank() || refreshToken.isBlank()) {
            return@withContext SupabaseOtpVerifyResult.Failed("Supabase did not return a valid session.")
        }

        val bridge = exchangeForFirebaseCustomToken(accessToken, requestedRole = null)
            .getOrElse { err ->
                return@withContext SupabaseOtpVerifyResult.Failed(err.message ?: "Firebase identity bridge failed.")
            }

        runCatching {
            Firebase.auth.signInWithCustomToken(bridge.firebaseCustomToken).await()
        }.getOrElse { err ->
            return@withContext SupabaseOtpVerifyResult.Failed(
                "Firebase sign-in failed: ${err.localizedMessage ?: "unknown error"}"
            )
        }

        store.save(
            PersistedSupabaseSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                email = bridge.email,
                expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L,
                firebaseUid = bridge.firebaseUid,
                lockedRole = bridge.role
            )
        )

        SupabaseOtpVerifyResult.Authenticated(
            email = bridge.email,
            firebaseUid = bridge.firebaseUid,
            role = bridge.role,
            roleLocked = bridge.roleLocked
        )
    }

    /**
     * Locks the user's chosen onboarding role (FARMER, CUSTOMER, or DELIVERY_PARTNER) on the
     * Supabase backend and refreshes their Firebase Custom Token claims.
     */
    suspend fun syncLockedRoleWithBridge(requestedRole: String): Result<FirebaseIdentityBridgeResponse> =
        withContext(Dispatchers.IO) {
            val saved = store.read() ?: return@withContext Result.failure(
                IllegalStateException("No active Supabase session to sync role.")
            )
            val validAccessToken = ensureFreshAccessToken(saved).getOrElse {
                return@withContext Result.failure(it)
            }
            val bridge = exchangeForFirebaseCustomToken(validAccessToken, requestedRole = requestedRole)
                .getOrElse { return@withContext Result.failure(it) }

            runCatching {
                Firebase.auth.signInWithCustomToken(bridge.firebaseCustomToken).await()
            }.onFailure { return@withContext Result.failure(it) }

            val updatedSaved = store.read()
            if (updatedSaved != null) {
                store.save(updatedSaved.copy(firebaseUid = bridge.firebaseUid, lockedRole = bridge.role))
            }
            Result.success(bridge)
        }

    /**
     * Restores a persisted Supabase session on app startup and re-authenticates Firebase Auth
     * with a fresh custom token so users stay retained in the app across restarts.
     */
    suspend fun restoreSessionIfPossible(): Boolean = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext false
        if (Firebase.auth.currentUser != null) return@withContext true

        val saved = store.read() ?: return@withContext false
        val accessToken = ensureFreshAccessToken(saved).getOrElse {
            store.clear()
            return@withContext false
        }

        val bridge = exchangeForFirebaseCustomToken(accessToken, requestedRole = null).getOrElse {
            return@withContext false
        }

        runCatching {
            Firebase.auth.signInWithCustomToken(bridge.firebaseCustomToken).await()
            true
        }.getOrElse { false }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val saved = store.read()
        if (saved != null && isConfigured) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl()}/auth/v1/logout")
                    .header("apikey", supabaseKey.trim())
                    .header("Authorization", "Bearer ${saved.accessToken}")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        store.clear()
    }

    private suspend fun ensureFreshAccessToken(saved: PersistedSupabaseSession): Result<String> {
        // Refresh if token expires within the next 60 seconds
        if (saved.accessToken.isNotBlank() && saved.expiresAtMs - System.currentTimeMillis() > 60_000L) {
            return Result.success(saved.accessToken)
        }
        val payload = JSONObject().put("refresh_token", saved.refreshToken).toString()
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/token?grant_type=refresh_token")
            .header("apikey", supabaseKey.trim())
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException(extractSupabaseError(body) ?: "Session expired. Please sign in again.")
                }
                val json = JSONObject(body)
                val newAccess = json.optString("access_token")
                val newRefresh = json.optString("refresh_token", saved.refreshToken)
                val expiresIn = json.optLong("expires_in", 3600L)
                if (newAccess.isBlank()) throw IllegalStateException("Missing refreshed access token")
                store.save(
                    saved.copy(
                        accessToken = newAccess,
                        refreshToken = newRefresh,
                        expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L
                    )
                )
                newAccess
            }
        }
    }

    private fun exchangeForFirebaseCustomToken(
        supabaseAccessToken: String,
        requestedRole: String?
    ): Result<FirebaseIdentityBridgeResponse> {
        val bodyJson = JSONObject().apply {
            if (!requestedRole.isNullOrBlank()) {
                put("requestedRole", requestedRole)
            }
        }.toString()

        val req = Request.Builder()
            .url("${baseUrl()}/functions/v1/firebase-identity-bridge")
            .header("apikey", supabaseKey.trim())
            .header("Authorization", "Bearer $supabaseAccessToken")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException(extractSupabaseError(raw) ?: "Bridge error (${res.code})")
                }
                bridgeAdapter.fromJson(raw)
                    ?: throw IllegalStateException("Invalid response from Firebase identity bridge")
            }
        }
    }

    private fun extractSupabaseError(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return runCatching {
            val json = JSONObject(rawBody)
            json.optString("msg").takeIf { it.isNotBlank() }
                ?: json.optString("error_description").takeIf { it.isNotBlank() }
                ?: json.optString("error").takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
