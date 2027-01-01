package com.example.core.protocol

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

enum class Iso20022SeseType(
  val code: String,
  val label: String,
  val namespaceUri: String,
  val defaultMovement: String,
) {
  SESE_023_DELI(
    code = "sese.023.001.11",
    label = "sese.023 · Deliver (DELI)",
    namespaceUri = "urn:iso:std:iso:20022:tech:xsd:sese.023.001.11",
    defaultMovement = "DELI",
  ),
  SESE_023_RECE(
    code = "sese.023.001.11",
    label = "sese.023 · Receive (RECE)",
    namespaceUri = "urn:iso:std:iso:20022:tech:xsd:sese.023.001.11",
    defaultMovement = "RECE",
  ),
  SESE_025_CONF(
    code = "sese.025.001.10",
    label = "sese.025 · Confirmation",
    namespaceUri = "urn:iso:std:iso:20022:tech:xsd:sese.025.001.10",
    defaultMovement = "RECE",
  ),
}

data class Form13fFilingMeta(
  val form: String,
  val filingDate: String,
  val reportDate: String,
  val accessionNumber: String,
  val primaryDocument: String,
  val xmlInfoTableFile: String = "",
)

data class SecSubmissionSummary(
  val cik10: String,
  val entityName: String,
  val sicDescription: String,
  val tickers: List<String>,
  val recent13fFilings: List<Form13fFilingMeta>,
)

data class Form13fHolding(
  val nameOfIssuer: String,
  val titleOfClass: String,
  val cusip9: String,
  val derivedUsIsin: String?,
  val cusipValid: Boolean,
  val figi: String,
  val valueUsdThousands: Long,
  val sharesOrPrincipal: Long,
  val sharesType: String,
  val putCall: String,
  val investmentDiscretion: String,
)

enum class PositionDeltaType(val label: String) {
  NEW("NEW"),
  EXIT("EXITED"),
  INCREASED("INCREASED"),
  DECREASED("DECREASED"),
  UNCHANGED("UNCHANGED"),
}

data class Form13fPositionDelta(
  val cusip9: String,
  val titleOfClass: String,
  val issuer: String,
  val priorShares: Long,
  val currentShares: Long,
  val shareDelta: Long,
  val priorValueUsdThousands: Long,
  val currentValueUsdThousands: Long,
  val deltaType: PositionDeltaType,
)

data class Form13fDiffResult(
  val priorFilingDate: String,
  val currentFilingDate: String,
  val totalPriorHoldings: Int,
  val totalCurrentHoldings: Int,
  val totalPriorValueThousands: Long,
  val totalCurrentValueThousands: Long,
  val newPositions: List<Form13fPositionDelta>,
  val exitedPositions: List<Form13fPositionDelta>,
  val changedPositions: List<Form13fPositionDelta>,
  val unchangedCount: Int,
  val diffDigestSha256: String,
)

data class CompiledSeseMessage(
  val messageType: Iso20022SeseType,
  val cusip9: String,
  val derivedIsin: String,
  val xmlPayload: String,
  val sha256Digest: String,
  val schemaNote: String,
)

data class AdapterReadinessItem(
  val id: String,
  val railName: String,
  val statusLabel: String,
  val isLiveTokenless: Boolean,
  val requiredCredentials: String,
  val complianceBoundary: String,
)

/**
 * Form 13F Information Table XML parser, Q-o-Q position diff engine,
 * CUSIP-9 to US ISIN Luhn derivation, ISO 20022 sese.023 / sese.025 compilers,
 * and fail-closed institutional adapter readiness matrix.
 */
object Form13fAndSeseEngine {

  private val bicRegex = Regex("^[A-Z0-9]{8}([A-Z0-9]{3})?$")
  private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

  val adapterReadinessMatrix: List<AdapterReadinessItem> = listOf(
    AdapterReadinessItem(
      id = "sec-edgar-public",
      railName = "SEC EDGAR 13F Submissions & Archives",
      statusLabel = "LIVE · TOKENLESS",
      isLiveTokenless = true,
      requiredCredentials = "Declared User-Agent header only (<= 10 req/s rate limiter active)",
      complianceBoundary = "Public read-only SEC data.sec.gov JSON & archives XML inspection.",
    ),
    AdapterReadinessItem(
      id = "uk-parliament-api",
      railName = "UK Parliament Members & Seats API",
      statusLabel = "LIVE · TOKENLESS",
      isLiveTokenless = true,
      requiredCredentials = "Open Parliament Licence (public REST HTTPS, no API key)",
      complianceBoundary = "Public directory lookup & CSV manifest export.",
    ),
    AdapterReadinessItem(
      id = "iso-cusip-compiler",
      railName = "CUSIP-9 / US ISIN & ISO 20022 sese.023 / sese.025",
      statusLabel = "LIVE · DETERMINISTIC",
      isLiveTokenless = true,
      requiredCredentials = "Local ANSI X9.6 Mod-10 + Luhn validation & SHA-256 vault anchoring",
      complianceBoundary = "Staged message compiler; validate against official DTCC STM XSD prior to clearing.",
    ),
    AdapterReadinessItem(
      id = "dtcc-stm",
      railName = "DTCC Settlement & Affirmation (STM)",
      statusLabel = "GATED · MTLS REQUIRED",
      isLiveTokenless = false,
      requiredCredentials = "DTC Participant ID, institutional mTLS client cert, and DTCC STM XSD test suite",
      complianceBoundary = "Fail-closed staging only; live book-entry settlement requires accredited DTC clearing access.",
    ),
    AdapterReadinessItem(
      id = "sec-edgar-next",
      railName = "SEC EDGAR Next Filer Submission API",
      statusLabel = "GATED · OAUTH2 FILER",
      isLiveTokenless = false,
      requiredCredentials = "EDGAR Next Filer OAuth2 user token, CIK, and CCC credentials",
      complianceBoundary = "Read-only public inspection enabled; electronic SEC filing submission is strictly gated.",
    ),
    AdapterReadinessItem(
      id = "state-comptroller",
      railName = "State Unclaimed Property Claim Routing",
      statusLabel = "GATED · STATUTORY POA",
      isLiveTokenless = false,
      requiredCredentials = "Notarized statutory claimant ID, Power of Attorney, & Comptroller portal review",
      complianceBoundary = "Tracks reference IDs (e.g., MD #3-0569-00431) only; no automated asset seizure.",
    ),
    AdapterReadinessItem(
      id = "wallet-pass-issuer",
      railName = "Google Wallet & Apple .pkpass Provisioning",
      statusLabel = "GATED · SIGNING KEYS",
      isLiveTokenless = false,
      requiredCredentials = "Google Pay Issuer RS256 Service Account or Apple Pass Type ID PKCS#7 + WWDR G4",
      complianceBoundary = "Fail-closed without production signing keys.",
    ),
    AdapterReadinessItem(
      id = "bancorp-card-rail",
      railName = "Sponsored BIN & Visa VTS / MDES Card Rail",
      statusLabel = "GATED · SPONSOR BANK",
      isLiveTokenless = false,
      requiredCredentials = "The Bancorp BIN sponsorship, PCI-DSS certification, & Visa/Mastercard tokenization",
      complianceBoundary = "Compliance inspection & architectural readiness only; no simulated card issuance.",
    ),
  )

  /**
   * Derives a canonical 12-character US ISIN from a valid 9-character CUSIP
   * using standard ISIN Luhn mod-10 check digit calculation.
   */
  fun cusipToIsin(rawCusip9: String): String {
    val verification = CusipAndQuantEngine.verifyCusip(rawCusip9)
    require(verification.recordedCheckDigit != null && verification.matchesRecorded) {
      "Cannot derive US ISIN: CUSIP '${verification.normalizedInput}' failed ANSI X9.6 check digit (expected ${verification.calculatedCheckDigit})."
    }
    val payload11 = "US${verification.canonicalCusip9}"
    val expanded = buildString {
      for (ch in payload11) {
        when (ch) {
          in '0'..'9' -> append(ch)
          in 'A'..'Z' -> append((ch - 'A') + 10)
          else -> throw IllegalArgumentException("ISIN supports alphanumeric characters only; found '$ch'.")
        }
      }
    }
    var sum = 0
    var doubleNext = true
    for (i in expanded.length - 1 downTo 0) {
      val digit = expanded[i] - '0'
      val weighted = if (doubleNext) digit * 2 else digit
      sum += (weighted / 10) + (weighted % 10)
      doubleNext = !doubleNext
    }
    val checkDigit = (10 - (sum % 10)) % 10
    return "$payload11$checkDigit"
  }

  /**
   * Parses SEC Form 13F Information Table XML (namespace-aware) using standard XML DOM.
   */
  fun parse13fInformationTable(xmlText: String): List<Form13fHolding> {
    val trimmed = xmlText.trim()
    if (trimmed.isEmpty()) return emptyList()

    val factory = DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = true
      isExpandEntityReferences = false
      runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
      runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }
    val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(trimmed)))
    val allElements = doc.getElementsByTagName("*")
    val holdings = mutableListOf<Form13fHolding>()

    for (i in 0 until allElements.length) {
      val node = allElements.item(i) as? Element ?: continue
      val local = (node.localName ?: node.nodeName.substringAfter(':')).lowercase(Locale.US)
      if (local != "infotable") continue

      val issuer = childText(node, "nameOfIssuer").orEmpty()
      val title = childText(node, "titleOfClass").orEmpty()
      val rawCusip = childText(node, "cusip").orEmpty().trim().uppercase(Locale.US)
      val figi = childText(node, "figi").orEmpty()
      val value = childText(node, "value")?.replace(",", "")?.toLongOrNull() ?: 0L
      val shrsOrAmtEl = firstChildElement(node, "shrsOrPrnAmt")
      val shares = if (shrsOrAmtEl != null) {
        childText(shrsOrAmtEl, "sshPrnamt")?.replace(",", "")?.toLongOrNull() ?: 0L
      } else {
        0L
      }
      val sharesType = if (shrsOrAmtEl != null) {
        childText(shrsOrAmtEl, "sshPrnamtType").orEmpty()
      } else {
        ""
      }
      val putCall = childText(node, "putCall").orEmpty()
      val discretion = childText(node, "investmentDiscretion").orEmpty()

      val verification = runCatching { CusipAndQuantEngine.verifyCusip(rawCusip) }.getOrNull()
      val valid = verification?.matchesRecorded == true
      val isin = if (valid) runCatching { cusipToIsin(rawCusip) }.getOrNull() else null

      if (issuer.isNotBlank() || rawCusip.isNotBlank()) {
        holdings += Form13fHolding(
          nameOfIssuer = issuer.ifBlank { "UNKNOWN ISSUER" },
          titleOfClass = title.ifBlank { "COM" },
          cusip9 = verification?.canonicalCusip9 ?: rawCusip,
          derivedUsIsin = isin,
          cusipValid = valid,
          figi = figi,
          valueUsdThousands = value,
          sharesOrPrincipal = shares,
          sharesType = sharesType.ifBlank { "SH" },
          putCall = putCall,
          investmentDiscretion = discretion.ifBlank { "SOLE" },
        )
      }
    }
    return holdings
  }

  /**
   * Computes deterministic quarter-over-quarter 13F holding deltas grouped by (CUSIP, TitleOfClass).
   */
  fun diff13fQuarters(
    prior: List<Form13fHolding>,
    current: List<Form13fHolding>,
    priorFilingDate: String = "Prior Quarter",
    currentFilingDate: String = "Current Quarter",
  ): Form13fDiffResult {
    data class Key(val cusip: String, val title: String)
    data class Agg(val issuer: String, var shares: Long, var value: Long)

    val priorMap = linkedMapOf<Key, Agg>()
    prior.forEach { h ->
      val key = Key(h.cusip9, h.titleOfClass.uppercase(Locale.US))
      val agg = priorMap.getOrPut(key) { Agg(h.nameOfIssuer, 0L, 0L) }
      agg.shares += h.sharesOrPrincipal
      agg.value += h.valueUsdThousands
    }

    val currMap = linkedMapOf<Key, Agg>()
    current.forEach { h ->
      val key = Key(h.cusip9, h.titleOfClass.uppercase(Locale.US))
      val agg = currMap.getOrPut(key) { Agg(h.nameOfIssuer, 0L, 0L) }
      agg.shares += h.sharesOrPrincipal
      agg.value += h.valueUsdThousands
    }

    val allKeys = (priorMap.keys + currMap.keys).distinct()
    val newPositions = mutableListOf<Form13fPositionDelta>()
    val exitedPositions = mutableListOf<Form13fPositionDelta>()
    val changedPositions = mutableListOf<Form13fPositionDelta>()
    var unchanged = 0

    for (key in allKeys) {
      val p = priorMap[key]
      val c = currMap[key]
      when {
        p == null && c != null -> {
          newPositions += Form13fPositionDelta(
            cusip9 = key.cusip,
            titleOfClass = key.title,
            issuer = c.issuer,
            priorShares = 0L,
            currentShares = c.shares,
            shareDelta = c.shares,
            priorValueUsdThousands = 0L,
            currentValueUsdThousands = c.value,
            deltaType = PositionDeltaType.NEW,
          )
        }
        p != null && c == null -> {
          exitedPositions += Form13fPositionDelta(
            cusip9 = key.cusip,
            titleOfClass = key.title,
            issuer = p.issuer,
            priorShares = p.shares,
            currentShares = 0L,
            shareDelta = -p.shares,
            priorValueUsdThousands = p.value,
            currentValueUsdThousands = 0L,
            deltaType = PositionDeltaType.EXIT,
          )
        }
        p != null && c != null -> {
          val delta = c.shares - p.shares
          if (delta == 0L) {
            unchanged++
          } else {
            changedPositions += Form13fPositionDelta(
              cusip9 = key.cusip,
              titleOfClass = key.title,
              issuer = c.issuer,
              priorShares = p.shares,
              currentShares = c.shares,
              shareDelta = delta,
              priorValueUsdThousands = p.value,
              currentValueUsdThousands = c.value,
              deltaType = if (delta > 0L) PositionDeltaType.INCREASED else PositionDeltaType.DECREASED,
            )
          }
        }
      }
    }

    val sortedNew = newPositions.sortedByDescending { it.currentValueUsdThousands }
    val sortedExited = exitedPositions.sortedByDescending { it.priorValueUsdThousands }
    val sortedChanged = changedPositions.sortedByDescending { abs(it.currentValueUsdThousands - it.priorValueUsdThousands) }

    val canonical = buildString {
      append("$priorFilingDate->$currentFilingDate|")
      append("N:${sortedNew.size}|E:${sortedExited.size}|C:${sortedChanged.size}|U:$unchanged|")
      (sortedNew + sortedExited + sortedChanged).take(40).forEach {
        append("${it.cusip9}:${it.deltaType.name}:${it.shareDelta};")
      }
    }

    return Form13fDiffResult(
      priorFilingDate = priorFilingDate,
      currentFilingDate = currentFilingDate,
      totalPriorHoldings = prior.size,
      totalCurrentHoldings = current.size,
      totalPriorValueThousands = prior.sumOf { it.valueUsdThousands },
      totalCurrentValueThousands = current.sumOf { it.valueUsdThousands },
      newPositions = sortedNew,
      exitedPositions = sortedExited,
      changedPositions = sortedChanged,
      unchangedCount = unchanged,
      diffDigestSha256 = WireProtocolEngine.sha256Hex(canonical),
    )
  }

  /**
   * Compiles a staged ISO 20022 sese.023.001.11 (Securities Settlement Instruction) XML document.
   * Rejects malformed CUSIP-9 check digits, invalid BICs, invalid dates, or non-positive quantities.
   */
  fun compileIso20022Sese023(
    messageId: String,
    cusip9: String,
    quantity: Long,
    deliveringBic: String,
    receivingBic: String,
    settlementDateIso: String,
    movementType: Iso20022SeseType = Iso20022SeseType.SESE_023_RECE,
    safekeepingAcct: String = "DTC-0901-CUST",
  ): CompiledSeseMessage {
    require(movementType != Iso20022SeseType.SESE_025_CONF) {
      "Use compileIso20022Sese025 for sese.025 confirmations."
    }
    val cleanMsgId = messageId.trim().ifBlank { "MRD-SESE023-001" }
    val cleanDeliv = deliveringBic.trim().uppercase(Locale.US)
    val cleanRecv = receivingBic.trim().uppercase(Locale.US)
    val cleanDate = settlementDateIso.trim()
    require(quantity > 0L) { "Settlement quantity must be positive." }
    require(bicRegex.matches(cleanDeliv)) { "Invalid Delivering BIC '$cleanDeliv' (must be 8 or 11 alphanumeric chars)." }
    require(bicRegex.matches(cleanRecv)) { "Invalid Receiving BIC '$cleanRecv' (must be 8 or 11 alphanumeric chars)." }
    require(isoDateRegex.matches(cleanDate)) { "Settlement date must be YYYY-MM-DD." }

    val derivedIsin = cusipToIsin(cusip9)
    val canonicalCusip = CusipAndQuantEngine.verifyCusip(cusip9).canonicalCusip9
    val movement = movementType.defaultMovement
    val paymentType = "FREE"

    val xml = buildString {
      appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
      appendLine("""<Document xmlns="${movementType.namespaceUri}">""")
      appendLine("""  <SctiesSttlmTxInstr>""")
      appendLine("""    <TxId>${escapeXml(cleanMsgId)}</TxId>""")
      appendLine("""    <SttlmTpAndAddtlParams>""")
      appendLine("""      <SctiesMvmntTp>$movement</SctiesMvmntTp>""")
      appendLine("""      <Pmt>$paymentType</Pmt>""")
      appendLine("""    </SttlmTpAndAddtlParams>""")
      appendLine("""    <TradDtls>""")
      appendLine("""      <TradDt><Dt><Dt>$cleanDate</Dt></Dt></TradDt>""")
      appendLine("""      <SttlmDt><Dt><Dt>$cleanDate</Dt></Dt></SttlmDt>""")
      appendLine("""    </TradDtls>""")
      appendLine("""    <FinInstrmId>""")
      appendLine("""      <ISIN>$derivedIsin</ISIN>""")
      appendLine("""      <OthrId><Id>$canonicalCusip</Id><Tp><Cd>CUSP</Cd></Tp></OthrId>""")
      appendLine("""    </FinInstrmId>""")
      appendLine("""    <QtyAndAcctDtls>""")
      appendLine("""      <SttlmQty><Qty><Unit>$quantity</Unit></Qty></SttlmQty>""")
      appendLine("""      <SfkpgAcct><Id>${escapeXml(safekeepingAcct.trim().ifBlank { "DTC-0901-CUST" })}</Id></SfkpgAcct>""")
      appendLine("""    </QtyAndAcctDtls>""")
      appendLine("""    <SttlmParams><SttlmTxCond><Cd>BENE</Cd></SttlmTxCond></SttlmParams>""")
      appendLine("""    <DlvrgSttlmPties><Pty1><Id><AnyBIC>$cleanDeliv</AnyBIC></Id></Pty1></DlvrgSttlmPties>""")
      appendLine("""    <RcvgSttlmPties><Pty1><Id><AnyBIC>$cleanRecv</AnyBIC></Id></Pty1></RcvgSttlmPties>""")
      appendLine("""  </SctiesSttlmTxInstr>""")
      append("""</Document>""")
    }

    return CompiledSeseMessage(
      messageType = movementType,
      cusip9 = canonicalCusip,
      derivedIsin = derivedIsin,
      xmlPayload = xml,
      sha256Digest = WireProtocolEngine.sha256Hex(xml),
      schemaNote = "ISO 20022 ${movementType.code} ($movement) · CUSIP-9 & US ISIN verified · Staged for DTCC STM XSD validation",
    )
  }

  /**
   * Compiles a staged ISO 20022 sese.025.001.10 (Securities Settlement Transaction Confirmation) XML document.
   */
  fun compileIso20022Sese025(
    messageId: String,
    cusip9: String,
    settledQuantity: Long,
    deliveringBic: String,
    receivingBic: String,
    effectiveDateIso: String,
    statusCode: String = "SETT",
  ): CompiledSeseMessage {
    val cleanMsgId = messageId.trim().ifBlank { "MRD-SESE025-001" }
    val cleanDeliv = deliveringBic.trim().uppercase(Locale.US)
    val cleanRecv = receivingBic.trim().uppercase(Locale.US)
    val cleanDate = effectiveDateIso.trim()
    val cleanStatus = statusCode.trim().uppercase(Locale.US).takeIf { it in setOf("SETT", "PEND", "PART") } ?: "SETT"
    require(settledQuantity > 0L) { "Confirmed quantity must be positive." }
    require(bicRegex.matches(cleanDeliv)) { "Invalid Delivering BIC '$cleanDeliv'." }
    require(bicRegex.matches(cleanRecv)) { "Invalid Receiving BIC '$cleanRecv'." }
    require(isoDateRegex.matches(cleanDate)) { "Effective date must be YYYY-MM-DD." }

    val derivedIsin = cusipToIsin(cusip9)
    val canonicalCusip = CusipAndQuantEngine.verifyCusip(cusip9).canonicalCusip9

    val xml = buildString {
      appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
      appendLine("""<Document xmlns="${Iso20022SeseType.SESE_025_CONF.namespaceUri}">""")
      appendLine("""  <SctiesSttlmTxConf>""")
      appendLine("""    <TxIdDtls><AcctOwnrTxId>${escapeXml(cleanMsgId)}</AcctOwnrTxId></TxIdDtls>""")
      appendLine("""    <SttlmTpAndAddtlParams>""")
      appendLine("""      <SctiesMvmntTp>RECE</SctiesMvmntTp>""")
      appendLine("""      <Pmt>FREE</Pmt>""")
      appendLine("""      <Sts><Cd>$cleanStatus</Cd></Sts>""")
      appendLine("""    </SttlmTpAndAddtlParams>""")
      appendLine("""    <TradDtls>""")
      appendLine("""      <FctvSttlmDt><Dt><Dt>$cleanDate</Dt></Dt></FctvSttlmDt>""")
      appendLine("""    </TradDtls>""")
      appendLine("""    <FinInstrmId>""")
      appendLine("""      <ISIN>$derivedIsin</ISIN>""")
      appendLine("""      <OthrId><Id>$canonicalCusip</Id><Tp><Cd>CUSP</Cd></Tp></OthrId>""")
      appendLine("""    </FinInstrmId>""")
      appendLine("""    <QtyAndAcctDtls>""")
      appendLine("""      <SttldQty><Qty><Unit>$settledQuantity</Unit></Qty></SttldQty>""")
      appendLine("""    </QtyAndAcctDtls>""")
      appendLine("""    <DlvrgSttlmPties><Pty1><Id><AnyBIC>$cleanDeliv</AnyBIC></Id></Pty1></DlvrgSttlmPties>""")
      appendLine("""    <RcvgSttlmPties><Pty1><Id><AnyBIC>$cleanRecv</AnyBIC></Id></Pty1></RcvgSttlmPties>""")
      appendLine("""  </SctiesSttlmTxConf>""")
      append("""</Document>""")
    }

    return CompiledSeseMessage(
      messageType = Iso20022SeseType.SESE_025_CONF,
      cusip9 = canonicalCusip,
      derivedIsin = derivedIsin,
      xmlPayload = xml,
      sha256Digest = WireProtocolEngine.sha256Hex(xml),
      schemaNote = "ISO 20022 sese.025.001.10 ($cleanStatus) · CUSIP-9 & US ISIN verified · Readiness Stage",
    )
  }

  private fun firstChildElement(parent: Element, name: String): Element? {
    val target = name.lowercase(Locale.US)
    val children = parent.childNodes
    for (i in 0 until children.length) {
      val n = children.item(i)
      if (n.nodeType == Node.ELEMENT_NODE) {
        val el = n as Element
        val local = (el.localName ?: el.nodeName.substringAfter(':')).lowercase(Locale.US)
        if (local == target) return el
      }
    }
    return null
  }

  private fun childText(parent: Element, name: String): String? =
    firstChildElement(parent, name)?.textContent?.trim()

  private fun escapeXml(input: String): String = input
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")
}
