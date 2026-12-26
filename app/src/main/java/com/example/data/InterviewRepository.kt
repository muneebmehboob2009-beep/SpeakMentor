package com.example.data

import android.content.Context
import com.example.R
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

class InterviewRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to save and view your data.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Signed-in account changed. Please try again.")
        }
        return uid
    }

    private fun userRoot(userId: String) = db.collection("users").document(userId)

    // --- Saved Q&A Bank ---

    fun observeSavedQas(userId: String): Flow<List<SavedQa>> = flow {
        val path = "users/$userId/saved_qa"
        emitAll(
            userRoot(userId).collection("saved_qa")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedQa::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addSavedQa(
        userId: String,
        question: String,
        bestAnswer: String,
        topic: String,
        source: QaSource,
        notes: String = "",
        urduSource: String = "",
    ): Result<String> {
        var path = "users/$userId/saved_qa"
        return try {
            val uid = requireUserId(userId)
            val cleanQuestion = question.trim().take(1000)
            require(cleanQuestion.isNotEmpty()) { "Question cannot be empty." }
            val docRef = userRoot(uid).collection("saved_qa").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "question" to cleanQuestion,
                "bestAnswer" to bestAnswer.trim().take(4000),
                "topic" to topic.trim().ifBlank { "General" }.take(120),
                "source" to source.name,
                "notes" to notes.trim().take(1000),
                "urduSource" to urduSource.trim().take(1000),
                "practiceCount" to 0L,
                "lastScore" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSavedQa(
        userId: String,
        qaId: String,
        question: String,
        bestAnswer: String,
        topic: String,
        notes: String,
        urduSource: String,
    ): Result<Unit> {
        val path = "users/$userId/saved_qa/$qaId"
        return try {
            val uid = requireUserId(userId)
            require(qaId.isNotBlank()) { "Q&A ID is missing." }
            val cleanQuestion = question.trim().take(1000)
            require(cleanQuestion.isNotEmpty()) { "Question cannot be empty." }
            userRoot(uid).collection("saved_qa").document(qaId).update(
                mapOf(
                    "question" to cleanQuestion,
                    "bestAnswer" to bestAnswer.trim().take(4000),
                    "topic" to topic.trim().ifBlank { "General" }.take(120),
                    "notes" to notes.trim().take(1000),
                    "urduSource" to urduSource.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordQaPractice(
        userId: String,
        qaId: String,
        newCount: Long,
        score: Long,
        updatedBestAnswer: String? = null,
    ): Result<Unit> {
        val path = "users/$userId/saved_qa/$qaId"
        return try {
            val uid = requireUserId(userId)
            require(qaId.isNotBlank()) { "Q&A ID is missing." }
            val updates = mutableMapOf<String, Any>(
                "practiceCount" to newCount.coerceIn(0L, 100000L),
                "lastScore" to score.coerceIn(0L, 10L),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!updatedBestAnswer.isNullOrBlank()) {
                updates["bestAnswer"] = updatedBestAnswer.trim().take(4000)
            }
            userRoot(uid).collection("saved_qa").document(qaId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSavedQa(userId: String, qaId: String): Result<Unit> {
        val path = "users/$userId/saved_qa/$qaId"
        return try {
            val uid = requireUserId(userId)
            require(qaId.isNotBlank()) { "Q&A ID is missing." }
            userRoot(uid).collection("saved_qa").document(qaId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Sessions & History ---

    fun observeSessions(userId: String): Flow<List<InterviewSession>> = flow {
        val path = "users/$userId/sessions"
        emitAll(
            userRoot(userId).collection("sessions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        InterviewSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createSession(
        userId: String,
        title: String,
        mode: CoachMode,
        topic: String,
        summary: String = "",
    ): Result<String> {
        var path = "users/$userId/sessions"
        return try {
            val uid = requireUserId(userId)
            val docRef = userRoot(uid).collection("sessions").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().ifBlank { mode.label }.take(160),
                "mode" to mode.name,
                "topic" to topic.trim().ifBlank { "General" }.take(120),
                "questionCount" to 0L,
                "averageScore" to 0L,
                "summary" to summary.trim().take(2000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSessionProgress(
        userId: String,
        sessionId: String,
        title: String? = null,
        topic: String? = null,
        questionCount: Long,
        averageScore: Long,
        summary: String,
    ): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId(userId)
            val updates = mutableMapOf<String, Any>(
                "questionCount" to questionCount.coerceIn(0L, 10000L),
                "averageScore" to averageScore.coerceIn(0L, 10L),
                "summary" to summary.trim().take(2000),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!title.isNullOrBlank()) updates["title"] = title.trim().take(160)
            if (!topic.isNullOrBlank()) updates["topic"] = topic.trim().take(120)
            userRoot(uid).collection("sessions").document(sessionId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(userId: String, sessionId: String): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId(userId)
            val sessionRef = userRoot(uid).collection("sessions").document(sessionId)
            val messages = sessionRef.collection("messages").get().await()
            val batch = db.batch()
            for (doc in messages.documents) {
                batch.delete(doc.reference)
            }
            batch.delete(sessionRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Chat Messages ---

    fun observeMessages(userId: String, sessionId: String): Flow<List<ChatMessage>> = flow {
        val path = "users/$userId/sessions/$sessionId/messages"
        emitAll(
            userRoot(userId).collection("sessions").document(sessionId).collection("messages")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMessage(
        userId: String,
        sessionId: String,
        role: MessageRole,
        text: String,
        correctedText: String = "",
        mistakes: List<String> = emptyList(),
        improvementTip: String = "",
        bestAnswer: String = "",
        nextQuestion: String = "",
        urduTranslation: String = "",
        score: Long = 0L,
        groundingSources: List<String> = emptyList(),
    ): Result<String> {
        var path = "users/$userId/sessions/$sessionId/messages"
        return try {
            val uid = requireUserId(userId)
            val cleanText = text.trim().take(8000)
            require(cleanText.isNotEmpty()) { "Message text cannot be empty." }
            val docRef = userRoot(uid).collection("sessions").document(sessionId)
                .collection("messages").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to role.name,
                "text" to cleanText,
                "correctedText" to correctedText.trim().take(4000),
                "mistakes" to mistakes.map { it.trim().take(400) }.filter { it.isNotEmpty() }.take(15),
                "improvementTip" to improvementTip.trim().take(2000),
                "bestAnswer" to bestAnswer.trim().take(4000),
                "nextQuestion" to nextQuestion.trim().take(1500),
                "urduTranslation" to urduTranslation.trim().take(4000),
                "score" to score.coerceIn(0L, 10L),
                "groundingSources" to groundingSources.map { it.trim().take(480) }
                    .filter { it.isNotEmpty() }.take(10),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
