package tn.taxistes.android.identity

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tn.taxistes.android.net.ApiError
import tn.taxistes.android.net.call
import tn.taxistes.api.apis.AuthApi
import tn.taxistes.api.apis.MeApi
import tn.taxistes.api.models.AuthSession
import tn.taxistes.api.models.KeyProof
import tn.taxistes.api.models.LoginRequest
import tn.taxistes.api.models.MeResponse
import tn.taxistes.api.models.RecoverRequest
import tn.taxistes.api.models.RefreshRequest
import tn.taxistes.api.models.RegisterRequest
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The optional anonymous account of this phone: a Keystore key, a device id and a rotating refresh token
 * (encrypted at rest). The access token lives in memory only.
 */
class Session(context: Context, private val auth: AuthApi, private val meApi: () -> MeApi) {

    sealed interface State {
        data object SignedOut : State
        data class SignedIn(val me: MeResponse?) : State
    }

    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var accessToken: String? = null
    private var accessExpiresAt: Instant = Instant.EPOCH

    private val _state = MutableStateFlow<State>(if (deviceId() != null) State.SignedIn(null) else State.SignedOut)
    val state: StateFlow<State> = _state.asStateFlow()

    val signedIn: Boolean get() = _state.value is State.SignedIn

    /** A valid access token, renewed with the refresh token or a fresh signature when needed; null when signed out. */
    suspend fun accessToken(): String? = mutex.withLock {
        val deviceId = deviceId() ?: return null
        accessToken?.takeIf { Instant.now().isBefore(accessExpiresAt.minusSeconds(30)) }?.let { return it }
        renew(deviceId)
    }

    /** Creates an account for a fresh device key. Returns the recovery code, to show once. */
    suspend fun register(locale: String): String {
        val key = DeviceKey.create()
        try {
            val session = call { auth.register(RegisterRequest(keyProof(key), RegisterRequest.Platform.ANDROID, locale)) }
            adopt(key, session)
            return session.recoveryCode.orEmpty()
        } catch (e: Exception) {
            key.delete()
            throw e
        }
    }

    /** Moves an existing account to this phone (every other device is signed out). */
    suspend fun recover(recoveryCode: String): String? {
        val key = DeviceKey.create()
        try {
            val session = call {
                auth.recover(RecoverRequest(keyProof(key), RecoverRequest.Platform.ANDROID, recoveryCode = recoveryCode.trim()))
            }
            adopt(key, session)
            return session.recoveryCode
        } catch (e: Exception) {
            key.delete()
            throw e
        }
    }

    suspend fun loadMe(): MeResponse? {
        if (!signedIn) return null
        return try {
            call { meApi().me() }.also { _state.value = State.SignedIn(it) }
        } catch (e: ApiError) {
            if (e.status == 401) forget()
            throw e
        }
    }

    suspend fun signOut() {
        val deviceId = deviceId()
        try {
            if (deviceId != null) call { meApi().revokeDevice(UUID.fromString(deviceId)) }
        } catch (e: ApiError) {
            if (e.status != 401 && e.status != 404) throw e // already revoked elsewhere: just forget it
        }
        forget()
    }

    suspend fun erase(withdrawReports: Boolean) {
        call { meApi().delete(withdrawReports) }
        forget()
    }

    /** Drops the local identity, e.g. after the server answered that this device is revoked. */
    fun forget() {
        prefs.getString(KEY_ALIAS, null)?.let { DeviceKey.existing(it)?.delete() }
        prefs.edit().clear().apply()
        accessToken = null
        accessExpiresAt = Instant.EPOCH
        _state.value = State.SignedOut
    }

    private suspend fun renew(deviceId: String): String? {
        val refresh = prefs.getString(KEY_REFRESH, null)?.let(SecretBox::open)
        if (refresh != null) {
            try {
                val tokens = call { auth.refresh(RefreshRequest(refresh)) }
                return store(tokens.accessToken, tokens.accessTokenExpiresAt, tokens.refreshToken)
            } catch (e: ApiError) {
                if (e.offline) throw e
            }
        }
        // refresh token expired or rotated: prove possession of the key instead
        val key = prefs.getString(KEY_ALIAS, null)?.let(DeviceKey::existing) ?: run { forget(); return null }
        return try {
            val challenge = call { auth.challenge() }.challenge!!
            val tokens = call { auth.login(LoginRequest(UUID.fromString(deviceId), challenge, key.sign(challenge))) }
            store(tokens.accessToken, tokens.accessTokenExpiresAt, tokens.refreshToken)
        } catch (e: ApiError) {
            if (e.status == 401) forget() // the device was revoked or the account erased
            if (e.offline) throw e
            null
        }
    }

    private suspend fun keyProof(key: DeviceKey): KeyProof {
        val challenge = call { auth.challenge() }.challenge!!
        return KeyProof(key.publicJwk(), challenge, key.sign(challenge))
    }

    private fun adopt(key: DeviceKey, session: AuthSession) {
        prefs.getString(KEY_ALIAS, null)?.takeIf { it != key.alias }?.let { DeviceKey.existing(it)?.delete() }
        prefs.edit()
            .putString(KEY_DEVICE, session.deviceId.toString())
            .putString(KEY_ALIAS, key.alias)
            .apply()
        store(session.accessToken, session.accessTokenExpiresAt, session.refreshToken)
        _state.value = State.SignedIn(null)
    }

    private fun store(access: String?, accessExpires: OffsetDateTime?, refresh: String?): String? {
        accessToken = access
        accessExpiresAt = accessExpires?.toInstant() ?: Instant.EPOCH
        refresh?.let { prefs.edit().putString(KEY_REFRESH, SecretBox.seal(it)).apply() }
        return access
    }

    private fun deviceId(): String? = prefs.getString(KEY_DEVICE, null)

    private companion object {
        const val KEY_DEVICE = "deviceId"
        const val KEY_ALIAS = "keyAlias"
        const val KEY_REFRESH = "refreshToken"
    }
}
