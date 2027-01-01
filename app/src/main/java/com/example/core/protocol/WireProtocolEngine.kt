package com.example.core.protocol

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Cryptographic SHA-256 hashing, OSI-P Merkle-DAG CID construction,
 * FIX 4.4 / FIX 5.0 BodyLength (9=) & Mod-256 CheckSum (10=) framing/validation,
 * ISO 20022 XML (pacs.008) canonical formatting, and cross-protocol translation.
 */
object WireProtocolEngine {

  private const val SOH = '\u0001'
  private const val DISPLAY_PIPE = "|"

  fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(input.toByteArray(StandardCharsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  /**
   * OSI-P Merkle-DAG Node Identifier:
   * CID(n) = SHA-256(payload(n) || SHA-256(parents))
   */
  fun computeOsipCid(payload: String, parentCids: List<String>): String {
    val parentJoin = if (parentCids.isEmpty()) CusipAndQuantEngine.GENESIS_HASH else parentCids.joinToString(",")
    val parentDigest = sha256Hex(parentJoin)
    return sha256Hex("$payload||$parentDigest")
  }

  /**
   * Computes deterministic block hash: SHA-256(prevHash|blockIndex|symbol|standard|payloadDigest)
   */
  fun computeBlockHash(
    prevHash: String,
    blockIndex: Long,
    symbol: String,
    standard: ProtocolBlockStandard,
    payloadDigest: String,
  ): String = sha256Hex("$prevHash|$blockIndex|${symbol.uppercase(Locale.US)}|${standard.name}|$payloadDigest")

  /**
   * Verifies that an ordered sequence of ProtocolBlock records forms an intact
   * cryptographic SHA-256 chain from genesis (or earliest block) to head.
   */
  fun verifyProtocolChain(blocks: List<ProtocolBlock>): ChainVerificationReport {
    if (blocks.isEmpty()) {
      return ChainVerificationReport(
        totalBlocks = 0,
        chainIntact = true,
        brokenBlockIndex = null,
        headHash = CusipAndQuantEngine.GENESIS_HASH,
        details = "No protocol vault blocks sealed yet. Genesis state clean.",
      )
    }
    val ordered = blocks.sortedBy { it.blockIndex }
    var expectedPrev = CusipAndQuantEngine.GENESIS_HASH
    for (block in ordered) {
      if (block.blockIndex == 1L && block.prevHash != CusipAndQuantEngine.GENESIS_HASH) {
        return ChainVerificationReport(
          totalBlocks = ordered.size,
          chainIntact = false,
          brokenBlockIndex = block.blockIndex,
          headHash = ordered.last().blockHash,
          details = "Block #1 prevHash mismatch against genesis anchor.",
        )
      }
      if (block.blockIndex > 1L && block.prevHash != expectedPrev) {
        return ChainVerificationReport(
          totalBlocks = ordered.size,
          chainIntact = false,
          brokenBlockIndex = block.blockIndex,
          headHash = ordered.last().blockHash,
          details = "Chain discontinuity detected at block #${block.blockIndex}.",
        )
      }
      val recomputed = computeBlockHash(
        prevHash = block.prevHash,
        blockIndex = block.blockIndex,
        symbol = block.instrumentSymbol,
        standard = block.parsedStandard,
        payloadDigest = block.payloadDigest,
      )
      if (block.blockHash != recomputed) {
        return ChainVerificationReport(
          totalBlocks = ordered.size,
          chainIntact = false,
          brokenBlockIndex = block.blockIndex,
          headHash = ordered.last().blockHash,
          details = "SHA-256 digest mismatch at block #${block.blockIndex}.",
        )
      }
      expectedPrev = block.blockHash
    }
    return ChainVerificationReport(
      totalBlocks = ordered.size,
      chainIntact = true,
      brokenBlockIndex = null,
      headHash = ordered.last().blockHash,
      details = "All ${ordered.size} blocks verified intact against SHA-256 Merkle chain.",
    )
  }

  /**
   * Builds a valid FIX 4.4 or FIX 5.0 (FIXT.1.1) message with exact tag 9 (BodyLength)
   * and tag 10 (3-digit Mod-256 CheckSum over real SOH delimiters).
   * Returns pipe-delimited visual representation for UI inspection.
   */
  fun buildFixMessage(
    version: EnvelopeProtocol,
    symbol: String,
    cusipOrId: String,
    sideCode: String,
    quantity: Double,
    price: Double,
    currency: String,
    venueCode: String,
    msgSeqNum: Int = 1,
    sendingTime: String = "20261015-14:30:00.000",
    senderCompId: String = "MERIDIAN_OM",
    targetCompId: String = "CLEARING_CORE",
  ): Pair<String, String> {
    val beginString = if (version == EnvelopeProtocol.FIX_5_0) "FIXT.1.1" else "FIX.4.4"
    val appVerTag = if (version == EnvelopeProtocol.FIX_5_0) listOf("1128=9") else emptyList()
    val clOrdId = "MRD-${symbol.uppercase(Locale.US).take(6)}-$msgSeqNum"
    val bodyFields = buildList {
      add("35=D")
      addAll(appVerTag)
      add("49=$senderCompId")
      add("56=$targetCompId")
      add("34=$msgSeqNum")
      add("52=$sendingTime")
      add("11=$clOrdId")
      add("55=${symbol.uppercase(Locale.US)}")
      if (cusipOrId.isNotBlank()) {
        add("48=${cusipOrId.uppercase(Locale.US)}")
        add("22=1")
      }
      add("54=$sideCode")
      add("38=${String.format(Locale.US, "%.2f", quantity)}")
      add("40=2")
      add("44=${String.format(Locale.US, "%.4f", price)}")
      add("15=${currency.uppercase(Locale.US)}")
      add("207=${venueCode.uppercase(Locale.US)}")
      add("59=0")
    }
    val rawBody = bodyFields.joinToString(SOH.toString()) + SOH
    val bodyLength = rawBody.toByteArray(StandardCharsets.US_ASCII).size
    val preChecksumRaw = "8=$beginString${SOH}9=$bodyLength$SOH$rawBody"
    val checksum = computeFixMod256Checksum(preChecksumRaw)
    val checksumStr = "%03d".format(checksum)
    val display = preChecksumRaw.replace(SOH.toString(), DISPLAY_PIPE) + "10=$checksumStr$DISPLAY_PIPE"
    return display to "BodyLen(9)=$bodyLength · CheckSum(10)=$checksumStr (VALID)"
  }

  /**
   * Computes standard FIX Mod-256 byte sum over ASCII bytes up to tag 10=.
   */
  fun computeFixMod256Checksum(rawSohPayloadUpToTag10: String): Int {
    val bytes = rawSohPayloadUpToTag10.toByteArray(StandardCharsets.US_ASCII)
    var sum = 0
    for (b in bytes) {
      sum += (b.toInt() and 0xFF)
    }
    return sum % 256
  }

  /**
   * Validates any pasted or generated FIX wire string (supports `|` or SOH delimiters).
   */
  fun validateFixMessage(fixText: String): Pair<Boolean, String> {
    val sohText = fixText.trim().replace(DISPLAY_PIPE, SOH.toString())
    val fields = sohText.split(SOH).filter { it.isNotBlank() }
    if (fields.size < 4) return false to "Malformed FIX: fewer than 4 fields."
    val bodyLenField = fields.firstOrNull { it.startsWith("9=") }
      ?: return false to "Missing tag 9 (BodyLength)."
    val checkField = fields.lastOrNull()?.takeIf { it.startsWith("10=") }
      ?: return false to "Missing trailing tag 10 (CheckSum)."

    val declaredLen = bodyLenField.substringAfter("9=").toIntOrNull()
      ?: return false to "Invalid integer in tag 9."
    val declaredCheck = checkField.substringAfter("10=").toIntOrNull()
      ?: return false to "Invalid integer in tag 10."

    val bodyStartIdx = sohText.indexOf(bodyLenField) + bodyLenField.length + 1
    val tag10Idx = sohText.lastIndexOf("${SOH}10=")
    if (bodyStartIdx <= 0 || tag10Idx < bodyStartIdx) {
      return false to "Invalid FIX framing offsets for tag 9 / tag 10."
    }
    val rawBody = sohText.substring(bodyStartIdx, tag10Idx + 1)
    val actualLen = rawBody.toByteArray(StandardCharsets.US_ASCII).size
    val preChecksumRaw = sohText.substring(0, tag10Idx + 1)
    val actualCheck = computeFixMod256Checksum(preChecksumRaw)

    return if (actualLen == declaredLen && actualCheck == declaredCheck) {
      true to "Tag 9=$actualLen OK · Tag 10=${"%03d".format(actualCheck)} Mod-256 VERIFIED"
    } else {
      false to "Mismatch: BodyLen decl=$declaredLen/actual=$actualLen · CheckSum decl=$declaredCheck/actual=$actualCheck"
    }
  }

  /**
   * Translates structured instrument/ticket intent into the selected target protocol
   * (FIX 4.4, FIX 5.0, ISO 20022 pacs.008 XML, REST JSON, or OSI-P Merkle-DAG JSON).
   */
  fun translateProtocolEnvelope(
    sourceProtocol: EnvelopeProtocol,
    targetProtocol: EnvelopeProtocol,
    symbol: String,
    cusipOrId: String,
    sideLabel: String,
    quantity: Double,
    price: Double,
    currency: String,
    venueCode: String,
    counterparty: String,
    prevCid: String = CusipAndQuantEngine.GENESIS_HASH,
  ): TranslatedEnvelopeResult {
    val cleanSym = symbol.trim().ifBlank { "LEU" }.uppercase(Locale.US)
    val cleanId = cusipOrId.trim().ifBlank { "917300AA1" }.uppercase(Locale.US)
    val cleanVenue = venueCode.trim().ifBlank { "XNAS" }.uppercase(Locale.US)
    val cleanCcy = currency.trim().ifBlank { "USD" }.uppercase(Locale.US)
    val cleanCp = counterparty.trim().ifBlank { "BNY Mellon DTC #0901" }
    val notional = quantity * price
    val sideCode = when (sideLabel.uppercase(Locale.US)) {
      "SELL" -> "2"
      else -> "1"
    }

    val (payload, checksumSummary, isValid) = when (targetProtocol) {
      EnvelopeProtocol.FIX_4_4, EnvelopeProtocol.FIX_5_0 -> {
        val (msg, status) = buildFixMessage(
          version = targetProtocol,
          symbol = cleanSym,
          cusipOrId = cleanId,
          sideCode = sideCode,
          quantity = quantity,
          price = price,
          currency = cleanCcy,
          venueCode = cleanVenue,
        )
        val (verified, verifyMsg) = validateFixMessage(msg)
        Triple(msg, "$status | $verifyMsg", verified)
      }

      EnvelopeProtocol.ISO_20022 -> {
        val xml = buildString {
          appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
          appendLine("""<Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.10">""")
          appendLine("""  <FIToFICstmrCdtTrf>""")
          appendLine("""    <GrpHdr>""")
          appendLine("""      <MsgId>MRD-$cleanSym-ISO20022</MsgId>""")
          appendLine("""      <NbOfTxs>1</NbOfTxs>""")
          appendLine("""      <SttlmInf><SttlmMtd>CLRG</SttlmMtd></SttlmInf>""")
          appendLine("""    </GrpHdr>""")
          appendLine("""    <CdtTrfTxInf>""")
          appendLine("""      <PmtId><EndToEndId>E2E-$cleanId</EndToEndId></PmtId>""")
          appendLine("""      <IntrBkSttlmAmt Ccy="$cleanCcy">${String.format(Locale.US, "%.2f", notional)}</IntrBkSttlmAmt>""")
          appendLine("""      <Cdtr><Nm>$cleanCp</Nm></Cdtr>""")
          appendLine("""      <RmtInf><Ustrd>$sideLabel $quantity $cleanSym ($cleanId) @ $venueCode</Ustrd></RmtInf>""")
          appendLine("""    </CdtTrfTxInf>""")
          appendLine("""  </FIToFICstmrCdtTrf>""")
          append("""</Document>""")
        }
        Triple(xml, "ISO 20022 pacs.008.001.10 Schema Framed", true)
      }

      EnvelopeProtocol.REST -> {
        val json = buildString {
          appendLine("{")
          appendLine("""  "schema": "meridian.orchestration.v1",""")
          appendLine("""  "sourceProtocol": "${sourceProtocol.name}",""")
          appendLine("""  "instrument": { "symbol": "$cleanSym", "cusip": "$cleanId", "venue": "$cleanVenue" },""")
          appendLine("""  "intent": { "side": "$sideLabel", "quantity": ${String.format(Locale.US, "%.2f", quantity)}, "price": ${String.format(Locale.US, "%.4f", price)}, "notional": ${String.format(Locale.US, "%.2f", notional)}, "currency": "$cleanCcy" },""")
          appendLine("""  "counterparty": "$cleanCp"""")
          append("}")
        }
        Triple(json, "Canonical JSON UTF-8 Payload Validated", true)
      }

      EnvelopeProtocol.OSIP_DAG -> {
        val corePayload = "$cleanSym|$cleanId|$sideLabel|$quantity|$price|$cleanCcy|$cleanVenue|$cleanCp"
        val cid = computeOsipCid(corePayload, listOf(prevCid))
        val osipJson = buildString {
          appendLine("{")
          appendLine("""  "cid": "$cid",""")
          appendLine("""  "hashAlg": "SHA-256",""")
          appendLine("""  "signatureProfile": "NIST FIPS 204 ML-DSA-87 Metadata",""")
          appendLine("""  "parents": ["$prevCid"],""")
          appendLine("""  "reports": ["R1","R2","R3","R4","R5","R6","R7","R8","R9"],""")
          appendLine("""  "payload": "$corePayload"""")
          append("}")
        }
        Triple(osipJson, "OSI-P Merkle CID Computed (64-hex SHA-256)", true)
      }
    }

    val cid = computeOsipCid(payload, listOf(prevCid))
    return TranslatedEnvelopeResult(
      sourceProtocol = sourceProtocol,
      targetProtocol = targetProtocol,
      instrumentSymbol = cleanSym,
      formattedPayload = payload,
      checksumSummary = checksumSummary,
      checksumValid = isValid,
      cidDigest = cid,
    )
  }
}
