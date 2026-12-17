package com.example.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.ApiType
import com.example.domain.model.ProviderSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.primeSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "prime_tv_secure_session",
)

class SessionStore(private val context: Context) {
    private object Keys {
        val PARTNER_ID = stringPreferencesKey("partner_id")
        val PARTNER_CODE = stringPreferencesKey("partner_code")
        val PARTNER_NAME = stringPreferencesKey("partner_name")
        val API_TYPE = stringPreferencesKey("api_type")
        val ACCOUNT_NUMBER = stringPreferencesKey("account_number")
        val ENCRYPTED_SECRET = stringPreferencesKey("encrypted_secret")
        val ENCRYPTED_TOKEN = stringPreferencesKey("encrypted_token")
        val ACCOUNT_STATUS = stringPreferencesKey("account_status")
        val EXPIRATION_DATE = stringPreferencesKey("expiration_date")
        val MAX_CONNECTIONS = stringPreferencesKey("max_connections")
        val ACTIVE_CONNECTIONS = stringPreferencesKey("active_connections")
        val BASE_URL = stringPreferencesKey("base_url")
        val SESSION_CREATED_AT = longPreferencesKey("session_created_at")
    }

    suspend fun saveSession(session: ProviderSession, rawPassword: String) {
        val encryptedSecret = CryptoManager.encrypt(rawPassword)
        val encryptedToken = CryptoManager.encrypt(session.authToken)
        context.primeSessionDataStore.edit { prefs ->
            prefs[Keys.PARTNER_ID] = session.partnerId
            prefs[Keys.PARTNER_CODE] = session.partnerCode
            prefs[Keys.PARTNER_NAME] = session.partnerName
            prefs[Keys.API_TYPE] = session.apiType.name
            prefs[Keys.ACCOUNT_NUMBER] = session.accountNumber
            prefs[Keys.ENCRYPTED_SECRET] = encryptedSecret
            prefs[Keys.ENCRYPTED_TOKEN] = encryptedToken
            prefs[Keys.ACCOUNT_STATUS] = session.accountStatus
            prefs[Keys.EXPIRATION_DATE] = session.expirationDate
            prefs[Keys.MAX_CONNECTIONS] = session.maxConnections
            prefs[Keys.ACTIVE_CONNECTIONS] = session.activeConnections
            prefs[Keys.BASE_URL] = session.resolvedBaseUrl
            prefs[Keys.SESSION_CREATED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun loadSavedSession(): Pair<ProviderSession, String>? {
        val prefs = context.primeSessionDataStore.data.map { it }.first()
        val partnerCode = prefs[Keys.PARTNER_CODE].orEmpty()
        val accountNumber = prefs[Keys.ACCOUNT_NUMBER].orEmpty()
        if (partnerCode.isBlank() || accountNumber.isBlank()) return null

        val createdAt = prefs[Keys.SESSION_CREATED_AT] ?: 0L
        val maxSessionAgeMs = 7L * 24L * 60L * 60L * 1000L
        if (createdAt > 0L && System.currentTimeMillis() - createdAt > maxSessionAgeMs) {
            clearSession()
            return null
        }

        val secret = CryptoManager.decrypt(prefs[Keys.ENCRYPTED_SECRET].orEmpty())
        val token = CryptoManager.decrypt(prefs[Keys.ENCRYPTED_TOKEN].orEmpty())
        val apiType = ApiType.fromString(prefs[Keys.API_TYPE].orEmpty())
        val session = ProviderSession(
            partnerId = prefs[Keys.PARTNER_ID].orEmpty(),
            partnerCode = partnerCode,
            partnerName = prefs[Keys.PARTNER_NAME].orEmpty(),
            apiType = apiType,
            accountNumber = accountNumber,
            accountStatus = prefs[Keys.ACCOUNT_STATUS].orEmpty(),
            expirationDate = prefs[Keys.EXPIRATION_DATE].orEmpty(),
            maxConnections = prefs[Keys.MAX_CONNECTIONS].orEmpty(),
            activeConnections = prefs[Keys.ACTIVE_CONNECTIONS].orEmpty(),
            authToken = token,
            resolvedBaseUrl = prefs[Keys.BASE_URL].orEmpty(),
        )
        return session to secret
    }

    suspend fun clearSession() {
        context.primeSessionDataStore.edit { it.clear() }
    }
}
