package com.example.data

import androidx.annotation.Keep
import com.example.model.ComponentType
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.Wire
import com.example.model.WirePoint
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class CircuitDocument(
  @DocumentId val id: String = "",
  val userId: String = "",
  val title: String = "",
  val phaseSystem: String = PhaseSystem.THREE_PHASE_380V.name,
  val components: List<Map<String, Any>> = emptyList(),
  val wires: List<Map<String, Any>> = emptyList(),
  val componentCount: Long = 0L,
  val wireCount: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toPhaseSystem(): PhaseSystem =
    enumValues<PhaseSystem>().firstOrNull { it.name == phaseSystem } ?: PhaseSystem.THREE_PHASE_380V

  fun toPlacedComponents(): List<PlacedComponent> = components.mapNotNull { m ->
    val id = m["id"] as? String ?: return@mapNotNull null
    val typeName = m["type"] as? String ?: return@mapNotNull null
    val type = enumValues<ComponentType>().firstOrNull { it.name == typeName } ?: return@mapNotNull null
    PlacedComponent(
      id = id,
      type = type,
      x = (m["x"] as? Number)?.toFloat() ?: 120f,
      y = (m["y"] as? Number)?.toFloat() ?: 220f,
      rotation = (m["rotation"] as? Number)?.toInt() ?: 0,
      label = (m["label"] as? String)?.ifBlank { type.shortPrefix } ?: type.shortPrefix,
      isOn = m["activeOn"] as? Boolean ?: false,
      selectorPosition = (m["selectorPos"] as? Number)?.toInt() ?: 0,
      timerSeconds = (m["timerSec"] as? Number)?.toFloat() ?: 3.0f,
      customDefId = (m["customDefId"] as? String)?.takeIf { it.isNotBlank() },
    )
  }

  fun toWires(): List<Wire> = wires.mapNotNull { m ->
    val id = m["id"] as? String ?: return@mapNotNull null
    val fromComp = m["fromCompId"] as? String ?: return@mapNotNull null
    val fromTerm = m["fromTermId"] as? String ?: return@mapNotNull null
    val toComp = m["toCompId"] as? String ?: return@mapNotNull null
    val toTerm = m["toTermId"] as? String ?: return@mapNotNull null
    val rawPoints = m["waypoints"] as? List<*>
    val points = rawPoints?.mapNotNull { pt ->
      val pMap = pt as? Map<*, *> ?: return@mapNotNull null
      val px = (pMap["x"] as? Number)?.toFloat() ?: return@mapNotNull null
      val py = (pMap["y"] as? Number)?.toFloat() ?: return@mapNotNull null
      WirePoint(px, py)
    }.orEmpty()
    Wire(
      id = id,
      fromComponentId = fromComp,
      fromTerminalId = fromTerm,
      toComponentId = toComp,
      toTerminalId = toTerm,
      colorHex = (m["colorHex"] as? Number)?.toLong() ?: 0xFFF21616L,
      isPeStripe = m["peStripe"] as? Boolean ?: false,
      waypoints = points,
    )
  }
}

class CircuitRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google Email before syncing.")

  fun observeCircuits(userId: String): Flow<List<CircuitDocument>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch." }
    val path = "users/$uid/circuits"
    emitAll(
      db.collection("users").document(uid).collection("circuits")
        .orderBy("updatedAt", Query.Direction.DESCENDING)
        .snapshots()
        .map { snap ->
          snap.toObjects(
            CircuitDocument::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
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
        },
    )
  }

  suspend fun ensureUserProfile(
    userId: String,
    email: String,
    displayName: String,
  ): Result<Unit> {
    val path = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val safeEmail = email.trim().ifBlank { "user@simulub.app" }.take(254)
      val safeName = displayName.trim().take(100)
      val docRef = db.collection("users").document(uid)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        docRef.set(
          mapOf(
            "userId" to uid,
            "email" to safeEmail,
            "displayName" to safeName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      } else {
        docRef.update(
          mapOf(
            "email" to safeEmail,
            "displayName" to safeName,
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

  suspend fun saveCircuit(
    userId: String,
    circuitId: String?,
    title: String,
    phaseSystem: PhaseSystem,
    components: List<PlacedComponent>,
    wires: List<Wire>,
  ): Result<String> {
    val safeTitle = title.trim().ifBlank { "Untitled Circuit" }.take(80)
    val safeComps = components.take(150).map { c ->
      buildMap<String, Any> {
        put("id", c.id)
        put("type", c.type.name)
        put("x", c.x.toDouble())
        put("y", c.y.toDouble())
        put("rotation", c.rotation.toLong())
        put("label", c.label.take(24))
        put("activeOn", c.isOn)
        put("selectorPos", c.selectorPosition.toLong())
        put("timerSec", c.timerSeconds.toDouble())
        if (!c.customDefId.isNullOrBlank()) {
          put("customDefId", c.customDefId.take(64))
        }
      }
    }
    val safeWires = wires.take(300).map { w ->
      mapOf(
        "id" to w.id,
        "fromCompId" to w.fromComponentId,
        "fromTermId" to w.fromTerminalId,
        "toCompId" to w.toComponentId,
        "toTermId" to w.toTerminalId,
        "colorHex" to w.colorHex,
        "peStripe" to w.isPeStripe,
        "waypoints" to w.waypoints.take(24).map { pt ->
          mapOf("x" to pt.x.toDouble(), "y" to pt.y.toDouble())
        },
      )
    }

    var docPath = "users/$userId/circuits"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val collection = db.collection("users").document(uid).collection("circuits")
      val sanitizedId = circuitId?.takeIf { it.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")) }

      if (sanitizedId != null) {
        val docRef = collection.document(sanitizedId)
        docPath = docRef.path
        val exists = docRef.get().await().exists()
        if (exists) {
          docRef.update(
            mapOf(
              "title" to safeTitle,
              "phaseSystem" to phaseSystem.name,
              "components" to safeComps,
              "wires" to safeWires,
              "componentCount" to safeComps.size.toLong(),
              "wireCount" to safeWires.size.toLong(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
        } else {
          docRef.set(
            mapOf(
              "userId" to uid,
              "title" to safeTitle,
              "phaseSystem" to phaseSystem.name,
              "components" to safeComps,
              "wires" to safeWires,
              "componentCount" to safeComps.size.toLong(),
              "wireCount" to safeWires.size.toLong(),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
        }
        Result.success(docRef.id)
      } else {
        val docRef = collection.document()
        docPath = docRef.path
        docRef.set(
          mapOf(
            "userId" to uid,
            "title" to safeTitle,
            "phaseSystem" to phaseSystem.name,
            "components" to safeComps,
            "wires" to safeWires,
            "componentCount" to safeComps.size.toLong(),
            "wireCount" to safeWires.size.toLong(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
        Result.success(docRef.id)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteCircuit(userId: String, circuitId: String): Result<Unit> {
    var docPath = "users/$userId/circuits/$circuitId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      require(circuitId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) { "Invalid circuit ID" }
      val docRef = db.collection("users").document(uid).collection("circuits").document(circuitId)
      docPath = docRef.path
      docRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }
}
