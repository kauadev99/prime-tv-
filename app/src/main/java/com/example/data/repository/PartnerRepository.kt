package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.core.security.InputValidators
import com.example.domain.model.AuthLog
import com.example.domain.model.Partner
import com.example.domain.model.PartnerSecret
import com.example.domain.model.PartnerStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class PartnerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Autenticação Google necessária para acessar o servidor.")
    }

    suspend fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (user.isEmailVerified && user.email.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)) {
            return true
        }
        return try {
            db.collection("admins").document(user.uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admins/${user.uid}")
            false
        }
    }

    suspend fun findActivePartnerByCode(partnerCode: String): Result<Partner?> {
        return try {
            require(InputValidators.isValidPartnerCode(partnerCode)) {
                "Código do parceiro deve conter entre 4 e 12 dígitos."
            }
            val querySnap = db.collection("partners")
                .whereEqualTo("partnerCode", partnerCode)
                .whereEqualTo("status", PartnerStatus.ACTIVE.name)
                .limit(1)
                .get()
                .await()
            val partner = querySnap.documents.firstOrNull()
                ?.toObject(Partner::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(partner)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "partners")
            Result.failure(e)
        }
    }

    fun observeAllPartners(): Flow<List<Partner>> {
        val uid = auth.currentUser?.uid.orEmpty()
        return db.collection("partners")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Partner::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt?.seconds ?: 0L }
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsError ?: error, OperationType.LIST, "partners")
                }
                throw error
            }
    }

    fun observeAuthLogs(): Flow<List<AuthLog>> {
        val uid = auth.currentUser?.uid.orEmpty()
        return db.collection("auth_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(AuthLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsError ?: error, OperationType.LIST, "auth_logs")
                }
                throw error
            }
    }

    suspend fun getPartnerSecret(partnerId: String): Result<PartnerSecret?> {
        return try {
            requireUserId()
            val snap = db.collection("partner_secrets").document(partnerId).get().await()
            Result.success(snap.toObject(PartnerSecret::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "partner_secrets/$partnerId")
            Result.failure(e)
        }
    }

    suspend fun generateUniquePartnerCode(existingPartners: List<Partner>): String {
        val used = existingPartners.map { it.partnerCode }.toSet()
        repeat(50) {
            val candidate = Random.nextInt(100_000, 999_999).toString()
            if (candidate !in used) return candidate
        }
        return (System.currentTimeMillis() % 900_000 + 100_000).toString()
    }

    suspend fun savePartner(
        partner: Partner,
        technicalUsername: String,
        technicalPassword: String,
        authToken: String,
        existingPartners: List<Partner>,
    ): Result<String> {
        var path = "partners"
        return try {
            requireUserId()
            require(InputValidators.isValidPartnerCode(partner.partnerCode)) {
                "Código de parceria deve ter entre 4 e 12 dígitos numéricos."
            }
            require(partner.partnerName.trim().length in 2..120) {
                "Nome do parceiro deve ter entre 2 e 120 caracteres."
            }
            require(partner.tradeName.trim().length in 2..120) {
                "Nome comercial deve ter entre 2 e 120 caracteres."
            }
            val trimmedCode = partner.partnerCode.trim()
            val duplicateInMemory = existingPartners.any {
                it.partnerCode == trimmedCode && it.id != partner.id
            }
            require(!duplicateInMemory) {
                "Código de parceria $trimmedCode já está em uso por outro fornecedor."
            }
            val remoteMatches = db.collection("partners")
                .whereEqualTo("partnerCode", trimmedCode)
                .limit(2)
                .get()
                .await()
            val duplicateRemote = remoteMatches.documents.any { it.id != partner.id }
            require(!duplicateRemote) {
                "Código de parceria $trimmedCode já está cadastrado no servidor por outro fornecedor."
            }

            val docRef = if (partner.id.isBlank()) {
                db.collection("partners").document()
            } else {
                db.collection("partners").document(partner.id)
            }
            path = docRef.path

            val cleanCustomConfig = partner.customConfig
                .filterKeys { it.isNotBlank() }
                .filterValues { it.isNotBlank() }

            if (partner.id.isBlank()) {
                val createPayload = mapOf(
                    "partnerCode" to partner.partnerCode.trim(),
                    "partnerName" to partner.partnerName.trim(),
                    "tradeName" to partner.tradeName.trim(),
                    "panelType" to partner.panelType,
                    "apiType" to partner.apiType,
                    "serverHost" to partner.serverHost.trim(),
                    "port" to partner.port,
                    "apiPath" to partner.apiPath.trim(),
                    "authMethod" to partner.authMethod,
                    "requiresTechnicalAuth" to partner.requiresTechnicalAuth,
                    "status" to partner.status,
                    "ownerUid" to partner.ownerUid.takeIf { it.isNotBlank() },
                    "customConfig" to cleanCustomConfig,
                    "lastTestStatus" to partner.lastTestStatus.takeIf { it.isNotBlank() },
                    "lastTestMessage" to partner.lastTestMessage.takeIf { it.isNotBlank() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mutableMapOf<String, Any>(
                    "partnerCode" to partner.partnerCode.trim(),
                    "partnerName" to partner.partnerName.trim(),
                    "tradeName" to partner.tradeName.trim(),
                    "panelType" to partner.panelType,
                    "apiType" to partner.apiType,
                    "serverHost" to partner.serverHost.trim(),
                    "port" to partner.port,
                    "apiPath" to partner.apiPath.trim(),
                    "authMethod" to partner.authMethod,
                    "requiresTechnicalAuth" to partner.requiresTechnicalAuth,
                    "status" to partner.status,
                    "ownerUid" to partner.ownerUid,
                    "customConfig" to cleanCustomConfig,
                    "lastTestStatus" to partner.lastTestStatus,
                    "lastTestMessage" to partner.lastTestMessage,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }

            if (technicalUsername.isNotBlank() || technicalPassword.isNotBlank() || authToken.isNotBlank()) {
                val secretRef = db.collection("partner_secrets").document(docRef.id)
                val existingSecret = secretRef.get().await()
                if (!existingSecret.exists()) {
                    val secretPayload = mapOf(
                        "partnerId" to docRef.id,
                        "technicalUsername" to technicalUsername.takeIf { it.isNotBlank() },
                        "technicalPassword" to technicalPassword.takeIf { it.isNotBlank() },
                        "authToken" to authToken.takeIf { it.isNotBlank() },
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null } as Map<String, Any>
                    secretRef.set(secretPayload).await()
                } else {
                    val updateSecret = mutableMapOf<String, Any>(
                        "technicalUsername" to technicalUsername,
                        "technicalPassword" to technicalPassword,
                        "authToken" to authToken,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    secretRef.update(updateSecret).await()
                }
            }

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePartnerStatus(partnerId: String, status: PartnerStatus): Result<Unit> {
        return try {
            requireUserId()
            db.collection("partners").document(partnerId)
                .update(
                    mapOf(
                        "status" to status.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "partners/$partnerId")
            Result.failure(e)
        }
    }

    suspend fun updatePartnerTestResult(
        partnerId: String,
        testStatus: String,
        testMessage: String,
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("partners").document(partnerId)
                .update(
                    mapOf(
                        "lastTestStatus" to testStatus.take(100),
                        "lastTestMessage" to testMessage.take(500),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "partners/$partnerId")
            Result.failure(e)
        }
    }

    suspend fun deletePartner(partnerId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("partners").document(partnerId).delete().await()
            runCatching { db.collection("partner_secrets").document(partnerId).delete().await() }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "partners/$partnerId")
            Result.failure(e)
        }
    }

    suspend fun logAuthEvent(
        partnerId: String,
        partnerCode: String,
        partnerName: String,
        apiType: String,
        outcome: String,
        diagnosticSummary: String,
        latencyMs: Long,
    ): Result<Unit> {
        return try {
            val uid = auth.currentUser?.uid
            if (uid.isNullOrBlank()) {
                Log.i(
                    "PrimeAuthLog",
                    "partner=$partnerCode ($partnerName) api=$apiType outcome=$outcome latency=${latencyMs}ms summary=$diagnosticSummary",
                )
                return Result.success(Unit)
            }
            val ref = db.collection("auth_logs").document()
            val payload = mapOf(
                "userId" to uid,
                "partnerId" to partnerId.ifBlank { "unknown" },
                "partnerCode" to partnerCode.ifBlank { "0" },
                "partnerName" to partnerName.ifBlank { "Desconhecido" },
                "apiType" to apiType.ifBlank { "UNKNOWN" },
                "outcome" to outcome,
                "diagnosticSummary" to diagnosticSummary.take(300),
                "latencyMs" to latencyMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "auth_logs")
            Result.failure(e)
        }
    }

    companion object {
        const val BOOTSTRAPPED_ADMIN_EMAIL = "carvalhocauan71@gmail.com"
    }
}
