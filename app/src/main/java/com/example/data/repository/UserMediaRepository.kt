package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.example.core.security.InputValidators
import com.example.domain.model.UserFavorite
import com.example.domain.model.UserSettings
import com.example.domain.model.WatchHistoryEntry
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

private val Context.userMediaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "prime_tv_user_media_store",
)

class UserMediaRepository(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        context = context.applicationContext,
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun isCloudUserSynced(userId: String): Boolean {
        val currentUid = auth.currentUser?.uid
        return !currentUid.isNullOrBlank() && currentUid == userId && !userId.startsWith("client_")
    }

    private fun favsKey(partnerCode: String, accountNumber: String) =
        stringPreferencesKey("favs_${InputValidators.safeFirestoreDocId("${partnerCode}_$accountNumber")}")

    private fun historyKey(partnerCode: String, accountNumber: String) =
        stringPreferencesKey("hist_${InputValidators.safeFirestoreDocId("${partnerCode}_$accountNumber")}")

    private fun settingsKey(scopeId: String) =
        stringPreferencesKey("settings_${InputValidators.safeFirestoreDocId(scopeId)}")

    fun observeFavorites(userId: String, partnerCode: String, accountNumber: String): Flow<List<UserFavorite>> {
        if (!isCloudUserSynced(userId)) {
            val key = favsKey(partnerCode, accountNumber)
            return context.userMediaDataStore.data.map { prefs ->
                parseFavoritesJson(prefs[key].orEmpty(), userId, partnerCode, accountNumber)
            }
        }
        val path = "users/$userId/favorites"
        return flow {
            emitAll(
                db.collection("users").document(userId).collection("favorites")
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(UserFavorite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .filter { it.partnerCode == partnerCode && it.accountNumber == accountNumber }
                            .sortedByDescending { it.createdAt?.seconds ?: 0L }
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        if (auth.currentUser?.uid == userId) {
                            handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                        }
                        throw error
                    },
            )
        }
    }

    suspend fun toggleFavorite(
        userId: String,
        partnerCode: String,
        accountNumber: String,
        contentId: String,
        contentType: String,
        title: String,
        posterUrl: String,
        categoryName: String,
        streamUrl: String,
        currentlyFavorite: Boolean,
    ): Result<Unit> {
        val docId = InputValidators.safeFirestoreDocId("${partnerCode}_${accountNumber}_${contentType}_$contentId")
        if (!isCloudUserSynced(userId)) {
            return try {
                val key = favsKey(partnerCode, accountNumber)
                context.userMediaDataStore.edit { prefs ->
                    val current = parseFavoritesJson(prefs[key].orEmpty(), userId, partnerCode, accountNumber)
                        .filterNot { it.id == docId || (it.contentId == contentId && it.contentType == contentType) }
                        .toMutableList()
                    if (!currentlyFavorite) {
                        current.add(
                            0,
                            UserFavorite(
                                id = docId,
                                userId = userId,
                                partnerCode = partnerCode,
                                accountNumber = accountNumber,
                                contentId = contentId.take(200),
                                contentType = contentType,
                                title = title.take(250).ifBlank { "Conteúdo" },
                                posterUrl = posterUrl.take(1000),
                                categoryName = categoryName.take(120),
                                streamUrl = streamUrl.take(1500),
                                createdAt = Timestamp.now(),
                                updatedAt = Timestamp.now(),
                            ),
                        )
                    }
                    prefs[key] = serializeFavoritesJson(current)
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        val path = "users/$userId/favorites/$docId"
        return try {
            val uid = auth.currentUser?.uid ?: throw IllegalStateException("Sessão indisponível.")
            check(uid == userId) { "Usuário autenticado divergente." }
            val ref = db.collection("users").document(uid).collection("favorites").document(docId)
            if (currentlyFavorite) {
                ref.delete().await()
            } else {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("partnerCode", partnerCode)
                    put("accountNumber", accountNumber)
                    put("contentId", contentId.take(200))
                    put("contentType", contentType)
                    put("title", title.take(250).ifBlank { "Conteúdo" })
                    posterUrl.take(1000).takeIf { it.isNotBlank() }?.let { put("posterUrl", it) }
                    categoryName.take(120).takeIf { it.isNotBlank() }?.let { put("categoryName", it) }
                    streamUrl.take(1500).takeIf { it.isNotBlank() }?.let { put("streamUrl", it) }
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeWatchHistory(userId: String, partnerCode: String, accountNumber: String): Flow<List<WatchHistoryEntry>> {
        if (!isCloudUserSynced(userId)) {
            val key = historyKey(partnerCode, accountNumber)
            return context.userMediaDataStore.data.map { prefs ->
                parseHistoryJson(prefs[key].orEmpty(), userId, partnerCode, accountNumber)
            }
        }
        val path = "users/$userId/watch_history"
        return flow {
            emitAll(
                db.collection("users").document(userId).collection("watch_history")
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(WatchHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .filter { it.partnerCode == partnerCode && it.accountNumber == accountNumber }
                            .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        if (auth.currentUser?.uid == userId) {
                            handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                        }
                        throw error
                    },
            )
        }
    }

    suspend fun upsertWatchHistory(
        userId: String,
        partnerCode: String,
        accountNumber: String,
        contentId: String,
        contentType: String,
        title: String,
        subtitle: String,
        posterUrl: String,
        streamUrl: String,
        seriesId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        positionMs: Long,
        durationMs: Long,
    ): Result<Unit> {
        val docId = InputValidators.safeFirestoreDocId("${partnerCode}_${accountNumber}_${contentType}_$contentId")
        if (!isCloudUserSynced(userId)) {
            return try {
                val key = historyKey(partnerCode, accountNumber)
                context.userMediaDataStore.edit { prefs ->
                    val list = parseHistoryJson(prefs[key].orEmpty(), userId, partnerCode, accountNumber)
                        .filterNot { it.id == docId || (it.contentId == contentId && it.contentType == contentType) }
                        .toMutableList()
                    list.add(
                        0,
                        WatchHistoryEntry(
                            id = docId,
                            userId = userId,
                            partnerCode = partnerCode,
                            accountNumber = accountNumber,
                            contentId = contentId.take(200),
                            contentType = contentType,
                            title = title.take(250).ifBlank { "Reprodução" },
                            subtitle = subtitle.take(250),
                            posterUrl = posterUrl.take(1000),
                            streamUrl = streamUrl.take(1500),
                            seriesId = seriesId.take(200),
                            seasonNumber = seasonNumber.coerceIn(0, 1000).toLong(),
                            episodeNumber = episodeNumber.coerceIn(0, 10000).toLong(),
                            positionMs = positionMs.coerceAtLeast(0L),
                            durationMs = durationMs.coerceAtLeast(0L),
                            createdAt = Timestamp.now(),
                            updatedAt = Timestamp.now(),
                        ),
                    )
                    prefs[key] = serializeHistoryJson(list.take(50))
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        val path = "users/$userId/watch_history/$docId"
        return try {
            val uid = auth.currentUser?.uid ?: throw IllegalStateException("Sessão indisponível.")
            check(uid == userId) { "Usuário autenticado divergente." }
            val ref = db.collection("users").document(uid).collection("watch_history").document(docId)
            val existing = ref.get().await()
            if (!existing.exists()) {
                val createPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("partnerCode", partnerCode)
                    put("accountNumber", accountNumber)
                    put("contentId", contentId.take(200))
                    put("contentType", contentType)
                    put("title", title.take(250).ifBlank { "Reprodução" })
                    subtitle.take(250).takeIf { it.isNotBlank() }?.let { put("subtitle", it) }
                    posterUrl.take(1000).takeIf { it.isNotBlank() }?.let { put("posterUrl", it) }
                    streamUrl.take(1500).takeIf { it.isNotBlank() }?.let { put("streamUrl", it) }
                    seriesId.take(200).takeIf { it.isNotBlank() }?.let { put("seriesId", it) }
                    put("seasonNumber", seasonNumber.coerceIn(0, 1000).toLong())
                    put("episodeNumber", episodeNumber.coerceIn(0, 10000).toLong())
                    put("positionMs", positionMs.coerceAtLeast(0L))
                    put("durationMs", durationMs.coerceAtLeast(0L))
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "title" to title.take(250).ifBlank { "Reprodução" },
                    "subtitle" to subtitle.take(250),
                    "posterUrl" to posterUrl.take(1000),
                    "streamUrl" to streamUrl.take(1500),
                    "seriesId" to seriesId.take(200),
                    "seasonNumber" to seasonNumber.coerceIn(0, 1000).toLong(),
                    "episodeNumber" to episodeNumber.coerceIn(0, 10000).toLong(),
                    "positionMs" to positionMs.coerceAtLeast(0L),
                    "durationMs" to durationMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeSettings(userId: String): Flow<UserSettings> {
        if (!isCloudUserSynced(userId)) {
            val key = settingsKey(userId)
            return context.userMediaDataStore.data.map { prefs ->
                parseSettingsJson(prefs[key].orEmpty(), userId)
            }
        }
        val path = "users/$userId/settings/preferences"
        return flow {
            emitAll(
                db.collection("users").document(userId).collection("settings").document("preferences")
                    .snapshots()
                    .map { snap ->
                        snap.toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: UserSettings(userId = userId)
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        if (auth.currentUser?.uid == userId) {
                            handleFirestoreError(fsError ?: error, OperationType.GET, path)
                        }
                        throw error
                    },
            )
        }
    }

    suspend fun saveSettings(userId: String, settings: UserSettings): Result<Unit> {
        if (!isCloudUserSynced(userId)) {
            return try {
                val key = settingsKey(userId)
                val json = JSONObject().apply {
                    put("autoReconnect", settings.autoReconnect)
                    put("subtitlesEnabled", settings.subtitlesEnabled)
                    put("preferredAudioLang", settings.preferredAudioLang.take(30))
                    put("preferredSubtitleLang", settings.preferredSubtitleLang.take(30))
                }.toString()
                context.userMediaDataStore.edit { prefs -> prefs[key] = json }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        val path = "users/$userId/settings/preferences"
        return try {
            val uid = auth.currentUser?.uid ?: throw IllegalStateException("Sessão indisponível.")
            check(uid == userId) { "Usuário divergente." }
            val ref = db.collection("users").document(uid).collection("settings").document("preferences")
            val existing = ref.get().await()
            if (!existing.exists()) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "autoReconnect" to settings.autoReconnect,
                        "subtitlesEnabled" to settings.subtitlesEnabled,
                        "preferredAudioLang" to settings.preferredAudioLang.take(30),
                        "preferredSubtitleLang" to settings.preferredSubtitleLang.take(30),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "autoReconnect" to settings.autoReconnect,
                        "subtitlesEnabled" to settings.subtitlesEnabled,
                        "preferredAudioLang" to settings.preferredAudioLang.take(30),
                        "preferredSubtitleLang" to settings.preferredSubtitleLang.take(30),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun parseFavoritesJson(
        raw: String,
        userId: String,
        partnerCode: String,
        accountNumber: String,
    ): List<UserFavorite> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        UserFavorite(
                            id = o.optString("id"),
                            userId = userId,
                            partnerCode = partnerCode,
                            accountNumber = accountNumber,
                            contentId = o.optString("contentId"),
                            contentType = o.optString("contentType", "LIVE"),
                            title = o.optString("title"),
                            posterUrl = o.optString("posterUrl"),
                            categoryName = o.optString("categoryName"),
                            streamUrl = o.optString("streamUrl"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeFavoritesJson(list: List<UserFavorite>): String {
        val arr = JSONArray()
        list.forEach { fav ->
            arr.put(
                JSONObject().apply {
                    put("id", fav.id)
                    put("contentId", fav.contentId)
                    put("contentType", fav.contentType)
                    put("title", fav.title)
                    put("posterUrl", fav.posterUrl)
                    put("categoryName", fav.categoryName)
                    put("streamUrl", fav.streamUrl)
                },
            )
        }
        return arr.toString()
    }

    private fun parseHistoryJson(
        raw: String,
        userId: String,
        partnerCode: String,
        accountNumber: String,
    ): List<WatchHistoryEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        WatchHistoryEntry(
                            id = o.optString("id"),
                            userId = userId,
                            partnerCode = partnerCode,
                            accountNumber = accountNumber,
                            contentId = o.optString("contentId"),
                            contentType = o.optString("contentType", "MOVIE"),
                            title = o.optString("title"),
                            subtitle = o.optString("subtitle"),
                            posterUrl = o.optString("posterUrl"),
                            streamUrl = o.optString("streamUrl"),
                            seriesId = o.optString("seriesId"),
                            seasonNumber = o.optLong("seasonNumber", 0L),
                            episodeNumber = o.optLong("episodeNumber", 0L),
                            positionMs = o.optLong("positionMs", 0L),
                            durationMs = o.optLong("durationMs", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeHistoryJson(list: List<WatchHistoryEntry>): String {
        val arr = JSONArray()
        list.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("contentId", entry.contentId)
                    put("contentType", entry.contentType)
                    put("title", entry.title)
                    put("subtitle", entry.subtitle)
                    put("posterUrl", entry.posterUrl)
                    put("streamUrl", entry.streamUrl)
                    put("seriesId", entry.seriesId)
                    put("seasonNumber", entry.seasonNumber)
                    put("episodeNumber", entry.episodeNumber)
                    put("positionMs", entry.positionMs)
                    put("durationMs", entry.durationMs)
                },
            )
        }
        return arr.toString()
    }

    private fun parseSettingsJson(raw: String, userId: String): UserSettings {
        if (raw.isBlank()) return UserSettings(userId = userId)
        return runCatching {
            val o = JSONObject(raw)
            UserSettings(
                userId = userId,
                autoReconnect = o.optBoolean("autoReconnect", true),
                subtitlesEnabled = o.optBoolean("subtitlesEnabled", true),
                preferredAudioLang = o.optString("preferredAudioLang", "pt"),
                preferredSubtitleLang = o.optString("preferredSubtitleLang", "pt"),
            )
        }.getOrDefault(UserSettings(userId = userId))
    }
}
