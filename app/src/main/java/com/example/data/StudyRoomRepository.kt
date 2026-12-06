package com.example.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Firestore data layer for Group Study Rooms (`rooms/{code}` and `rooms/{code}/members/{uid}`).
 * Uses atomic transactions and bounded timeouts so offline errors surface cleanly without
 * disrupting the solo timer.
 */
class StudyRoomRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private class RoomCodeCollisionException : Exception("Room code already in use")

    @Volatile
    private var serverTimeOffsetMs: Long = 0L

    fun getServerTimeOffsetMs(): Long = serverTimeOffsetMs

    private suspend fun calibrateServerTimeOffset(
        memberRef: DocumentReference,
        localTimeAtWrite: Long
    ): Long {
        return try {
            val snap = withTimeout(HEARTBEAT_TIMEOUT_MS) {
                memberRef.get(Source.SERVER).await()
            }
            val serverMillis = snap.getTimestamp("lastSeen")?.toDate()?.time
            if (serverMillis != null) {
                val offset = serverMillis - localTimeAtWrite
                serverTimeOffsetMs = offset
                offset
            } else {
                serverTimeOffsetMs
            }
        } catch (timeout: TimeoutCancellationException) {
            serverTimeOffsetMs
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            serverTimeOffsetMs
        }
    }

    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw StudyRoomException(StudyRoomErrorCode.AUTH_REQUIRED)
        if (expectedUid != null && uid != expectedUid) {
            throw StudyRoomException(StudyRoomErrorCode.AUTH_REQUIRED)
        }
        return uid
    }

    private fun mapException(error: Exception): StudyRoomException {
        if (error is StudyRoomException) return error
        val causeRoomError = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<StudyRoomException>()
            .firstOrNull()
        if (causeRoomError != null) return causeRoomError

        if (error is TimeoutCancellationException) {
            return StudyRoomException(StudyRoomErrorCode.OFFLINE, "Network request timed out", error)
        }
        val firestoreError = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError != null) {
            return when (firestoreError.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    StudyRoomException(StudyRoomErrorCode.OFFLINE, firestoreError.message, firestoreError)
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    StudyRoomException(StudyRoomErrorCode.NOT_FOUND, firestoreError.message, firestoreError)
                else ->
                    StudyRoomException(StudyRoomErrorCode.UNKNOWN, firestoreError.message, firestoreError)
            }
        }
        return StudyRoomException(StudyRoomErrorCode.UNKNOWN, error.message, error)
    }

    suspend fun createStudyRoom(
        userId: String,
        displayName: String,
        focusMinutes: Int
    ): Result<StudyRoom> {
        var docPath = "rooms"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().ifEmpty { "Scholar" }.take(80)
            val safeMinutes = focusMinutes.coerceIn(
                RoomCodeGenerator.MIN_FOCUS_MINUTES,
                RoomCodeGenerator.MAX_FOCUS_MINUTES
            ).toLong()

            var lastCollision: Exception? = null
            repeat(MAX_CODE_GENERATION_ATTEMPTS) {
                val code = RoomCodeGenerator.generate()
                val roomRef = db.collection("rooms").document(code)
                val memberRef = roomRef.collection("members").document(uid)
                docPath = roomRef.path

                try {
                    val localTimeAtWrite = System.currentTimeMillis()
                    val createdRoom = withTimeout(ROOM_OP_TIMEOUT_MS) {
                        db.runTransaction { tx ->
                            val existing = tx.get(roomRef)
                            if (existing.exists()) {
                                throw RoomCodeCollisionException()
                            }
                            val roomPayload = mapOf(
                                "hostId" to uid,
                                "hostName" to safeName,
                                "focusMinutes" to safeMinutes,
                                "status" to RoomStatus.WAITING.name,
                                "startAt" to null,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "memberUids" to listOf(uid)
                            )
                            val memberPayload = mapOf(
                                "userId" to uid,
                                "displayName" to safeName,
                                "state" to RoomMemberState.WAITING.name,
                                "lastSeen" to FieldValue.serverTimestamp(),
                                "joinedAt" to FieldValue.serverTimestamp()
                            )
                            tx.set(roomRef, roomPayload)
                            tx.set(memberRef, memberPayload)
                            StudyRoom(
                                code = code,
                                hostId = uid,
                                hostName = safeName,
                                focusMinutes = safeMinutes,
                                status = RoomStatus.WAITING.name,
                                startAt = null,
                                createdAt = Timestamp.now(),
                                memberUids = listOf(uid)
                            )
                        }.await()
                    }
                    calibrateServerTimeOffset(memberRef, localTimeAtWrite)
                    return Result.success(createdRoom)
                } catch (collision: RoomCodeCollisionException) {
                    lastCollision = collision
                }
            }
            Result.failure(
                StudyRoomException(
                    StudyRoomErrorCode.UNKNOWN,
                    "Could not allocate unique room code",
                    lastCollision
                )
            )
        } catch (timeout: TimeoutCancellationException) {
            handleFirestoreError(timeout, OperationType.CREATE, docPath)
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            val mapped = mapException(e)
            if (mapped.errorCode == StudyRoomErrorCode.UNKNOWN || mapped.errorCode == StudyRoomErrorCode.OFFLINE) {
                handleFirestoreError(e, OperationType.CREATE, docPath)
            }
            Result.failure(mapped)
        }
    }

    suspend fun joinStudyRoom(
        userId: String,
        displayName: String,
        rawCode: String
    ): Result<StudyRoom> {
        val code = RoomCodeGenerator.normalizeCode(rawCode)
        if (!RoomCodeGenerator.isValidCode(code)) {
            return Result.failure(StudyRoomException(StudyRoomErrorCode.INVALID_CODE))
        }

        val docPath = "rooms/$code"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().ifEmpty { "Scholar" }.take(80)
            val roomRef = db.collection("rooms").document(code)
            val memberRef = roomRef.collection("members").document(uid)

            val localTimeAtWrite = System.currentTimeMillis()
            val (joinedRoom, wasAlreadyMember) = withTimeout(ROOM_OP_TIMEOUT_MS) {
                db.runTransaction { tx ->
                    val roomSnap = tx.get(roomRef)
                    if (!roomSnap.exists()) {
                        throw StudyRoomException(StudyRoomErrorCode.NOT_FOUND)
                    }
                    val room = roomSnap.toObject(
                        StudyRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: throw StudyRoomException(StudyRoomErrorCode.NOT_FOUND)

                    val status = room.statusEnum()
                    if (status == RoomStatus.ENDED) {
                        throw StudyRoomException(StudyRoomErrorCode.ROOM_ENDED)
                    }

                    val alreadyMember = uid in room.memberUids
                    if (!alreadyMember && room.memberUids.size >= RoomCodeGenerator.MAX_MEMBERS) {
                        throw StudyRoomException(StudyRoomErrorCode.ROOM_FULL)
                    }

                    // Only read memberRef if user is already in memberUids (rules require membership to read members)
                    val existingMemberDoc = if (alreadyMember) tx.get(memberRef) else null

                    val updatedUids = if (alreadyMember) room.memberUids else room.memberUids + uid
                    if (!alreadyMember) {
                        tx.update(roomRef, "memberUids", updatedUids)
                    }

                    val initialState = if (status == RoomStatus.RUNNING) {
                        RoomMemberState.FOCUSING.name
                    } else {
                        RoomMemberState.WAITING.name
                    }

                    if (existingMemberDoc?.exists() == true) {
                        val existingState = RoomMemberState.fromRaw(existingMemberDoc.getString("state"))
                        if (existingState == RoomMemberState.QUIT || existingState == RoomMemberState.DONE) {
                            // Terminal states only permit updating lastSeen
                            tx.update(memberRef, mapOf("lastSeen" to FieldValue.serverTimestamp()))
                        } else {
                            tx.update(
                                memberRef,
                                mapOf(
                                    "displayName" to safeName,
                                    "state" to initialState,
                                    "lastSeen" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                    } else {
                        tx.set(
                            memberRef,
                            mapOf(
                                "userId" to uid,
                                "displayName" to safeName,
                                "state" to initialState,
                                "lastSeen" to FieldValue.serverTimestamp(),
                                "joinedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }

                    room.copy(code = code, memberUids = updatedUids) to alreadyMember
                }.await()
            }

            // Read back member's server-assigned lastSeen to compute server clock offset
            val offset = calibrateServerTimeOffset(memberRef, localTimeAtWrite)

            if (joinedRoom.statusEnum() == RoomStatus.RUNNING) {
                val adjustedNowMs = System.currentTimeMillis() + offset
                val remaining = RoomCodeGenerator.calculateRemainingSeconds(
                    focusMinutes = joinedRoom.focusMinutes.toInt(),
                    startAtMillis = joinedRoom.startAt?.toDate()?.time,
                    nowMillis = adjustedNowMs
                )
                if (remaining <= MIN_JOINABLE_REMAINING_SECONDS) {
                    if (!wasAlreadyMember) {
                        runCatching {
                            withTimeout(HEARTBEAT_TIMEOUT_MS) {
                                memberRef.delete().await()
                            }
                        }
                    }
                    return Result.failure(StudyRoomException(StudyRoomErrorCode.SESSION_EXPIRED))
                }
            }
            Result.success(joinedRoom)
        } catch (timeout: TimeoutCancellationException) {
            handleFirestoreError(timeout, OperationType.UPDATE, docPath)
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            val mapped = mapException(e)
            if (mapped.errorCode == StudyRoomErrorCode.UNKNOWN || mapped.errorCode == StudyRoomErrorCode.OFFLINE) {
                handleFirestoreError(e, OperationType.UPDATE, docPath)
            }
            Result.failure(mapped)
        }
    }

    fun observeStudyRoom(code: String): Flow<StudyRoom?> = flow {
        val uid = requireUserId()
        val normalized = RoomCodeGenerator.normalizeCode(code)
        require(RoomCodeGenerator.isValidCode(normalized)) { "Invalid study room code" }
        val docRef = db.collection("rooms").document(normalized)
        val path = docRef.path
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            StudyRoom::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoomMembers(code: String): Flow<List<RoomMember>> = flow {
        val uid = requireUserId()
        val normalized = RoomCodeGenerator.normalizeCode(code)
        require(RoomCodeGenerator.isValidCode(normalized)) { "Invalid study room code" }
        val colRef = db.collection("rooms").document(normalized).collection("members")
        val path = colRef.path
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RoomMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.joinedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun startStudyRoom(userId: String, code: String): Result<Unit> {
        val normalized = RoomCodeGenerator.normalizeCode(code)
        val docPath = "rooms/$normalized"
        return try {
            val uid = requireUserId(userId)
            val roomRef = db.collection("rooms").document(normalized)
            withTimeout(ROOM_OP_TIMEOUT_MS) {
                db.runTransaction { tx ->
                    val snap = tx.get(roomRef)
                    if (!snap.exists()) throw StudyRoomException(StudyRoomErrorCode.NOT_FOUND)
                    val room = snap.toObject(
                        StudyRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: throw StudyRoomException(StudyRoomErrorCode.NOT_FOUND)
                    if (room.hostId != uid) throw StudyRoomException(StudyRoomErrorCode.NOT_HOST)
                    if (room.statusEnum() == RoomStatus.WAITING) {
                        tx.update(
                            roomRef,
                            mapOf(
                                "status" to RoomStatus.RUNNING.name,
                                "startAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }.await()
            }
            Result.success(Unit)
        } catch (timeout: TimeoutCancellationException) {
            handleFirestoreError(timeout, OperationType.UPDATE, docPath)
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(mapException(e))
        }
    }

    suspend fun endStudyRoom(userId: String, code: String): Result<Unit> {
        val normalized = RoomCodeGenerator.normalizeCode(code)
        val docPath = "rooms/$normalized"
        return try {
            val uid = requireUserId(userId)
            val roomRef = db.collection("rooms").document(normalized)
            withTimeout(ROOM_OP_TIMEOUT_MS) {
                db.runTransaction { tx ->
                    val snap = tx.get(roomRef)
                    if (!snap.exists()) return@runTransaction
                    val room = snap.toObject(
                        StudyRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: return@runTransaction
                    if (room.hostId != uid) throw StudyRoomException(StudyRoomErrorCode.NOT_HOST)
                    if (room.statusEnum() != RoomStatus.ENDED) {
                        tx.update(roomRef, mapOf("status" to RoomStatus.ENDED.name))
                    }
                }.await()
            }
            Result.success(Unit)
        } catch (timeout: TimeoutCancellationException) {
            handleFirestoreError(timeout, OperationType.UPDATE, docPath)
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(mapException(e))
        }
    }

    suspend fun updateRoomMemberState(
        userId: String,
        code: String,
        state: RoomMemberState
    ): Result<Unit> {
        val normalized = RoomCodeGenerator.normalizeCode(code)
        val docPath = "rooms/$normalized/members/$userId"
        return try {
            val uid = requireUserId(userId)
            val memberRef = db.collection("rooms")
                .document(normalized)
                .collection("members")
                .document(uid)
            withTimeout(HEARTBEAT_TIMEOUT_MS) {
                memberRef.update(
                    mapOf(
                        "state" to state.name,
                        "lastSeen" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (timeout: TimeoutCancellationException) {
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(mapException(e))
        }
    }

    suspend fun sendRoomHeartbeat(userId: String, code: String): Result<Unit> {
        val normalized = RoomCodeGenerator.normalizeCode(code)
        val docPath = "rooms/$normalized/members/$userId"
        return try {
            val uid = requireUserId(userId)
            val memberRef = db.collection("rooms")
                .document(normalized)
                .collection("members")
                .document(uid)
            withTimeout(HEARTBEAT_TIMEOUT_MS) {
                memberRef.update(
                    mapOf("lastSeen" to FieldValue.serverTimestamp())
                ).await()
            }
            Result.success(Unit)
        } catch (timeout: TimeoutCancellationException) {
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(mapException(e))
        }
    }

    /**
     * Leaves a WAITING room without ending it (even if the host leaves, the room stays intact).
     */
    suspend fun leaveWaitingRoom(userId: String, code: String): Result<Unit> {
        val normalized = RoomCodeGenerator.normalizeCode(code)
        val docPath = "rooms/$normalized"
        return try {
            val uid = requireUserId(userId)
            val roomRef = db.collection("rooms").document(normalized)
            val memberRef = roomRef.collection("members").document(uid)
            withTimeout(HEARTBEAT_TIMEOUT_MS) {
                db.runTransaction { tx ->
                    val snap = tx.get(roomRef)
                    if (!snap.exists()) return@runTransaction
                    val room = snap.toObject(
                        StudyRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: return@runTransaction
                    if (room.statusEnum() == RoomStatus.WAITING && uid in room.memberUids) {
                        val updatedUids = room.memberUids.filterNot { it == uid }
                        tx.update(roomRef, "memberUids", updatedUids)
                        tx.delete(memberRef)
                    }
                }.await()
            }
            Result.success(Unit)
        } catch (timeout: TimeoutCancellationException) {
            Result.failure(StudyRoomException(StudyRoomErrorCode.OFFLINE, timeout.message, timeout))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(mapException(e))
        }
    }

    private companion object {
        const val MAX_CODE_GENERATION_ATTEMPTS = 3
        const val ROOM_OP_TIMEOUT_MS = 10_000L
        const val HEARTBEAT_TIMEOUT_MS = 8_000L
        const val MIN_JOINABLE_REMAINING_SECONDS = 5
    }
}
