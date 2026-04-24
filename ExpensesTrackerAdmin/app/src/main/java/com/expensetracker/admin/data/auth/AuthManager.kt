package com.expensetracker.admin.data.auth

import android.util.Log
import android.util.Base64
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.gotrue.SessionStatus
import io.github.jan.supabase.gotrue.user.UserInfo
import io.github.jan.supabase.gotrue.providers.builtin.Email
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TAG = "AuthManager"

private val json = Json { ignoreUnknownKeys = true }

/**
 * Singleton wrapper around Supabase GoTrue auth (gotrue-kt).
 *
 * Admin App rules:
 *   - No register screen — admin accounts are created in the Supabase dashboard.
 *   - Only users with role = 'admin' in app_metadata are allowed to sign in.
 *   - Session persists via EncryptedSharedPreferences (gotrue-kt default on API 23+).
 */
object AuthManager {

    private lateinit var _supabase: SupabaseClient

    val sessionStatus: StateFlow<SessionStatus> = MutableStateFlow(SessionStatus.LoadingFromStorage)

    val currentUser: StateFlow<UserInfo?> = sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Authenticated -> status.session.user
            else -> null
        }
    }.let { flow ->
        val state = MutableStateFlow<UserInfo?>(null)
        MainScope().launch {
            flow.collect { state.value = it }
        }
        state.asStateFlow()
    }

    private val auth get() = _supabase.pluginManager.getPlugin(Auth)

    fun init(supabase: SupabaseClient) {
        _supabase = supabase
        MainScope().launch {
            auth.sessionStatus.collect { status ->
                Log.d(TAG, "sessionStatus changed: $status")
                (sessionStatus as MutableStateFlow).value = status
            }
        }
    }

    suspend fun restoreSession() {
        auth.loadFromStorage()
    }

    /**
     * Signs in with email + password.
     * Checks role = 'admin' by decoding the JWT accessToken payload directly
     * (avoids StateFlow race condition).
     *
     * @return null on success, friendly error string on failure.
     */
    suspend fun signIn(email: String, password: String): String? {
        return try {
            Log.d(TAG, "signIn: starting for $email")
            auth.signInWith(Email) {
                this.email = email
                this.password = password
            }
            // After signInWith returns, the session is already loaded internally.
            // Read app_metadata.role directly from the Auth instance's current session.
            val role = auth.currentSessionOrNull()?.let { session ->
                decodeAppMetadataRole(session.accessToken)
            }
            Log.d(TAG, "signIn: role from JWT = $role")
            if (role != "admin") {
                Log.d(TAG, "signIn: not admin, signing out")
                signOut()
                return "This account is not authorized to access the Admin App."
            }
            Log.d(TAG, "signIn: success")
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "signIn: error", e)
            e.message?.let { friendlyError(it) }
        }
    }

    /**
     * Decodes app_metadata.role from a JWT accessToken without verification.
     * The JWT format is: base64(header).base64(payload).base64(signature)
     */
    private fun decodeAppMetadataRole(accessToken: String): String? {
        return try {
            val parts = accessToken.split(".")
            if (parts.size < 2) return null
            val payload = String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP))
            val json = json.decodeFromString<JsonObject>(payload)
            val appMeta = json["app_metadata"] as? JsonObject ?: return null
            (appMeta["role"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        } catch (e: Exception) {
            Log.e(TAG, "decodeAppMetadataRole: error", e)
            null
        }
    }

    suspend fun signOut() {
        try {
            auth.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Ignore — sessionStatus will still update via auth.sessionStatus collector
        }
    }

    fun isLoggedIn(): Boolean =
        sessionStatus.value is SessionStatus.Authenticated

    fun isAdminUser(): Boolean {
        if (sessionStatus.value !is SessionStatus.Authenticated) return false
        val token = auth.currentSessionOrNull()?.accessToken ?: return false
        return decodeAppMetadataRole(token) == "admin"
    }
}

/** Map raw Supabase error messages to user-friendly strings. Same 7 cases as User App. */
fun friendlyError(message: String): String {
    val lower = message.lowercase()
    return when {
        lower.contains("invalid login credentials") ->
            "Incorrect email or password. Please try again."
        lower.contains("email not confirmed") ->
            "Please confirm your email address before signing in."
        lower.contains("user already registered") ->
            "An account with this email already exists."
        lower.contains("invalid email") ->
            "Please enter a valid email address."
        lower.contains("password should be at least") ||
            lower.contains("password must be at least") ->
            "Password must be at least 6 characters."
        lower.contains("network") ->
            "Network error. Please check your internet connection."
        lower.contains("too many requests") ->
            "Too many attempts. Please try again later."
        else -> "Something went wrong. Please try again."
    }
}
