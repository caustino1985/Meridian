package com.example.core.data

import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.EnvelopeProtocol
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.ProtocolBlockStandard
import com.example.core.protocol.ProtocolEnvelope
import com.example.core.protocol.WireProtocolEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class ProtocolRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  private val blocksCol get() = db.collection("protocolBlocks")
  private val envelopesCol get() = db.collection("protocolEnvelopes")

  fun observeProtocolBlocks(uid: String, isAdmin: Boolean): Flow<List<ProtocolBlock>> {
    val query: Query = if (isAdmin) {
      blocksCol.orderBy("blockIndex", Query.Direction.ASCENDING)
    } else {
      blocksCol.whereEqualTo("ownerId", uid)
    }
    return query.snapshots().map { snap ->
      snap.documents.mapNotNull { doc ->
        doc.toObject(ProtocolBlock::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      }.sortedBy { it.blockIndex }
    }
  }

  fun observeProtocolEnvelopes(uid: String, isAdmin: Boolean): Flow<List<ProtocolEnvelope>> {
    val query: Query = if (isAdmin) {
      envelopesCol.orderBy("createdAt", Query.Direction.DESCENDING)
    } else {
      envelopesCol.whereEqualTo("ownerId", uid)
    }
    return query.snapshots().map { snap ->
      snap.documents.mapNotNull { doc ->
        doc.toObject(ProtocolEnvelope::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      }.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }
  }

  suspend fun sealProtocolBlock(
    ownerName: String,
    existingBlocks: List<ProtocolBlock>,
    eventType: String,
    standard: ProtocolBlockStandard,
    instrumentSymbol: String,
    payloadCanonical: String,
    summary: String,
  ): Result<ProtocolBlock> = runCatching {
    val uid = auth.currentUser?.uid ?: error("Not authenticated.")
    val sorted = existingBlocks.filter { it.ownerId == uid || it.blockIndex > 0 }.sortedBy { it.blockIndex }
    val nextIndex = (sorted.maxOfOrNull { it.blockIndex } ?: 0L) + 1L
    val prevHash = sorted.lastOrNull()?.blockHash?.takeIf { it.length == 64 } ?: CusipAndQuantEngine.GENESIS_HASH
    val cleanSym = instrumentSymbol.trim().ifBlank { "ADR" }.uppercase(Locale.US).take(32)
    val cleanEvent = eventType.trim().ifBlank { "PROTOCOL_EVENT" }.take(64)
    val cleanSummary = summary.trim().ifBlank { "Sealed protocol attestation" }.take(240)
    val payloadDigest = WireProtocolEngine.sha256Hex(payloadCanonical)
    val blockHash = WireProtocolEngine.computeBlockHash(
      prevHash = prevHash,
      blockIndex = nextIndex,
      symbol = cleanSym,
      standard = standard,
      payloadDigest = payloadDigest,
    )

    val ref = blocksCol.document()
    val data = mapOf(
      "ownerId" to uid,
      "ownerName" to ownerName.trim().ifBlank { "Executive" }.take(80),
      "blockIndex" to nextIndex,
      "eventType" to cleanEvent,
      "protocolStandard" to standard.name,
      "instrumentSymbol" to cleanSym,
      "prevHash" to prevHash,
      "payloadDigest" to payloadDigest,
      "blockHash" to blockHash,
      "summary" to cleanSummary,
      "createdAt" to FieldValue.serverTimestamp(),
    )
    ref.set(data).await()
    ProtocolBlock(
      id = ref.id,
      ownerId = uid,
      ownerName = ownerName,
      blockIndex = nextIndex,
      eventType = cleanEvent,
      protocolStandard = standard.name,
      instrumentSymbol = cleanSym,
      prevHash = prevHash,
      payloadDigest = payloadDigest,
      blockHash = blockHash,
      summary = cleanSummary,
    )
  }

  suspend fun saveProtocolEnvelope(
    instrumentSymbol: String,
    sourceProtocol: EnvelopeProtocol,
    targetProtocol: EnvelopeProtocol,
    wirePayload: String,
    checksumStatus: String,
    cidDigest: String,
  ): Result<String> = runCatching {
    val uid = auth.currentUser?.uid ?: error("Not authenticated.")
    val ref = envelopesCol.document()
    val data = mapOf(
      "ownerId" to uid,
      "instrumentSymbol" to instrumentSymbol.trim().ifBlank { "LEU" }.uppercase(Locale.US).take(32),
      "sourceProtocol" to sourceProtocol.name,
      "targetProtocol" to targetProtocol.name,
      "wirePayload" to wirePayload.take(8000),
      "checksumStatus" to checksumStatus.take(60),
      "cidDigest" to cidDigest,
      "createdAt" to FieldValue.serverTimestamp(),
    )
    ref.set(data).await()
    ref.id
  }

  suspend fun deleteProtocolEnvelope(envelopeId: String): Result<Unit> = runCatching {
    envelopesCol.document(envelopeId).delete().await()
  }
}
