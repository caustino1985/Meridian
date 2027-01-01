package com.example

import com.example.core.network.SecArchiveDirectory
import com.example.core.network.SecArchiveIndexResponse
import com.example.core.network.SecArchiveItem
import com.example.core.network.SecArchivesApi
import com.example.core.network.SecDataApi
import com.example.core.network.SecEdgarClient
import com.example.core.network.SecFilingsWrapper
import com.example.core.network.SecRecentFilings
import com.example.core.network.SecSubmissionsResponse
import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.EnvelopeProtocol
import com.example.core.protocol.Form13fAndSeseEngine
import com.example.core.protocol.Iso20022SeseType
import com.example.core.protocol.PositionDeltaType
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.ProtocolBlockStandard
import com.example.core.protocol.WireProtocolEngine
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProtocolEngineTest {

  @Test
  fun cusipMod10_reconcilesUsecSeriesAAndB_andValidatesExactAppleCusip() {
    val seriesA = CusipAndQuantEngine.verifyCusip("917300AA1")
    assertEquals("917300AA", seriesA.base8)
    assertEquals(1, seriesA.recordedCheckDigit)
    assertEquals(3, seriesA.calculatedCheckDigit)
    assertEquals(27, seriesA.totalWeightedDigitSum)
    assertFalse(seriesA.matchesRecorded)

    val seriesB = CusipAndQuantEngine.verifyCusip("917300AB9")
    assertEquals(9, seriesB.recordedCheckDigit)
    assertEquals(1, seriesB.calculatedCheckDigit)
    assertEquals(29, seriesB.totalWeightedDigitSum)
    assertFalse(seriesB.matchesRecorded)

    val apple = CusipAndQuantEngine.verifyCusip("037833100")
    assertTrue(apple.matchesRecorded)
    assertEquals(0, apple.calculatedCheckDigit)
  }

  @Test
  fun all31Algorithms_executeDeterministicallyWith64HexSha256Digest() {
    val suite = CusipAndQuantEngine.runAll31Algorithms(
      instrumentLabel = "USEC-SRN-A",
      principalUsd = 350_000_000.0,
      couponRatePct = 6.625,
      annualizedVolPct = 24.0,
    )
    assertEquals(31, suite.results.size)
    assertEquals(64, suite.suiteDigestSha256.length)
    assertTrue(suite.results.all { it.status == "PASS" })
    // Module I Algo 04: Debt-to-Equity conversion 350M * 0.0917 = 32,095,000 shares
    assertEquals(32_095_000.0, suite.results[3].rawValue, 0.5)
  }

  @Test
  fun dyreoAllocation_enforcesHousingBandAndExcludesSolarAndQgr() {
    val dyreo = CusipAndQuantEngine.computeDyreoAllocation(
      corpusUsd = 500_000_000.0,
      housingPct = 44.0,
      microgridBaseloadPct = 22.0,
      sovereignTipsPct = 24.0,
    )
    assertEquals(4, dyreo.tranches.size)
    val weightSum = dyreo.tranches.sumOf { it.weightPct }
    assertTrue(abs(weightSum - 100.0) < 0.001)
    val joinedText = dyreo.tranches.joinToString(" ") { "${it.title} ${it.statutoryAnchor}" }.lowercase()
    assertFalse(joinedText.contains("solar"))
    assertFalse(joinedText.contains("qgr"))
  }

  @Test
  fun mortarPriority_enforces365DayAntiStarvationCeiling() {
    val belowCeiling = CusipAndQuantEngine.computeMortarPriority(
      charlsonIndex = 4,
      ageYears = 50,
      areaDeprivationIndex = 60,
      uninsured = false,
      daysWaiting = 120,
    )
    assertFalse(belowCeiling.antiStarvationTriggered)
    assertTrue(belowCeiling.priorityScore < 100.0)

    val ceiling = CusipAndQuantEngine.computeMortarPriority(
      charlsonIndex = 2,
      ageYears = 45,
      areaDeprivationIndex = 40,
      uninsured = false,
      daysWaiting = 400,
    )
    assertTrue(ceiling.antiStarvationTriggered)
    assertEquals(100.0, ceiling.priorityScore, 0.0001)
  }

  @Test
  fun fixBuilderAndValidator_verifyBodyLengthAndMod256Checksum_andRejectTampering() {
    val (msg, _) = WireProtocolEngine.buildFixMessage(
      version = EnvelopeProtocol.FIX_5_0,
      symbol = "LEU",
      cusipOrId = "917300AA1",
      sideCode = "1",
      quantity = 1000.0,
      price = 52.40,
      currency = "USD",
      venueCode = "XNYS",
    )
    val (valid, _) = WireProtocolEngine.validateFixMessage(msg)
    assertTrue(valid)

    val tampered = msg.replace("55=LEU", "55=BAD")
    val (tamperedValid, _) = WireProtocolEngine.validateFixMessage(tampered)
    assertFalse(tamperedValid)
  }

  @Test
  fun protocolChainVerification_acceptsValidChainAndDetectsTamperedHash() {
    val digest1 = WireProtocolEngine.sha256Hex("payload-1")
    val hash1 = WireProtocolEngine.computeBlockHash(
      prevHash = CusipAndQuantEngine.GENESIS_HASH,
      blockIndex = 1L,
      symbol = "LEU",
      standard = ProtocolBlockStandard.CUSIP_P1,
      payloadDigest = digest1,
    )
    val block1 = ProtocolBlock(
      id = "b1",
      ownerId = "u1",
      ownerName = "Alice",
      blockIndex = 1L,
      eventType = "CUSIP_VERIFIED",
      protocolStandard = ProtocolBlockStandard.CUSIP_P1.name,
      instrumentSymbol = "LEU",
      prevHash = CusipAndQuantEngine.GENESIS_HASH,
      payloadDigest = digest1,
      blockHash = hash1,
      summary = "Block 1",
    )

    val digest2 = WireProtocolEngine.sha256Hex("payload-2")
    val hash2 = WireProtocolEngine.computeBlockHash(
      prevHash = hash1,
      blockIndex = 2L,
      symbol = "LEU",
      standard = ProtocolBlockStandard.FIX_5_0,
      payloadDigest = digest2,
    )
    val block2 = ProtocolBlock(
      id = "b2",
      ownerId = "u1",
      ownerName = "Alice",
      blockIndex = 2L,
      eventType = "WIRE_ATTESTATION",
      protocolStandard = ProtocolBlockStandard.FIX_5_0.name,
      instrumentSymbol = "LEU",
      prevHash = hash1,
      payloadDigest = digest2,
      blockHash = hash2,
      summary = "Block 2",
    )

    val okReport = WireProtocolEngine.verifyProtocolChain(listOf(block1, block2))
    assertTrue(okReport.chainIntact)
    assertEquals(2, okReport.totalBlocks)

    val tamperedReport = WireProtocolEngine.verifyProtocolChain(
      listOf(block1, block2.copy(payloadDigest = WireProtocolEngine.sha256Hex("forged")))
    )
    assertFalse(tamperedReport.chainIntact)
    assertEquals(2L, tamperedReport.brokenBlockIndex)
  }

  @Test
  fun cusipToIsin_derivesCanonicalUsIsins_andRejectsInvalidCheckDigit() {
    assertEquals("US0378331005", Form13fAndSeseEngine.cusipToIsin("037833100"))
    assertEquals("US5949181045", Form13fAndSeseEngine.cusipToIsin("594918104"))
    assertEquals("US4592001014", Form13fAndSeseEngine.cusipToIsin("459200101"))
    val failed = runCatching { Form13fAndSeseEngine.cusipToIsin("917300AA1") }
    assertTrue(failed.isFailure)
  }

  @Test
  fun parse13fAndDiff_handlesNamespacedXmlAndComputesQuarterDeltas() {
    val q1Xml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <informationTable xmlns="http://www.sec.gov/edgar/document/thirteenf/informationtable">
        <infoTable>
          <nameOfIssuer>APPLE INC</nameOfIssuer>
          <titleOfClass>COM</titleOfClass>
          <cusip>037833100</cusip>
          <value>100000</value>
          <shrsOrPrnAmt><sshPrnamt>500000</sshPrnamt><sshPrnamtType>SH</sshPrnamtType></shrsOrPrnAmt>
          <investmentDiscretion>SOLE</investmentDiscretion>
        </infoTable>
        <infoTable>
          <nameOfIssuer>MICROSOFT CORP</nameOfIssuer>
          <titleOfClass>COM</titleOfClass>
          <cusip>594918104</cusip>
          <value>80000</value>
          <shrsOrPrnAmt><sshPrnamt>200000</sshPrnamt><sshPrnamtType>SH</sshPrnamtType></shrsOrPrnAmt>
          <investmentDiscretion>SOLE</investmentDiscretion>
        </infoTable>
      </informationTable>
    """.trimIndent()

    val q2Xml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ns1:informationTable xmlns:ns1="http://www.sec.gov/edgar/document/thirteenf/informationtable">
        <ns1:infoTable>
          <ns1:nameOfIssuer>APPLE INC</ns1:nameOfIssuer>
          <ns1:titleOfClass>COM</ns1:titleOfClass>
          <ns1:cusip>037833100</ns1:cusip>
          <ns1:value>75000</ns1:value>
          <ns1:shrsOrPrnAmt><ns1:sshPrnamt>350000</ns1:sshPrnamt><ns1:sshPrnamtType>SH</ns1:sshPrnamtType></ns1:shrsOrPrnAmt>
        </ns1:infoTable>
        <ns1:infoTable>
          <ns1:nameOfIssuer>INTL BUSINESS MACHS</ns1:nameOfIssuer>
          <ns1:titleOfClass>COM</ns1:titleOfClass>
          <ns1:cusip>459200101</ns1:cusip>
          <ns1:value>50000</ns1:value>
          <ns1:shrsOrPrnAmt><ns1:sshPrnamt>250000</ns1:sshPrnamt><ns1:sshPrnamtType>SH</ns1:sshPrnamtType></ns1:shrsOrPrnAmt>
        </ns1:infoTable>
      </ns1:informationTable>
    """.trimIndent()

    val prior = Form13fAndSeseEngine.parse13fInformationTable(q1Xml)
    val current = Form13fAndSeseEngine.parse13fInformationTable(q2Xml)
    assertEquals(2, prior.size)
    assertEquals(2, current.size)
    assertTrue(prior.all { it.cusipValid })
    assertEquals("US0378331005", prior[0].derivedUsIsin)

    val diff = Form13fAndSeseEngine.diff13fQuarters(prior, current, "2026-08-14", "2026-11-14")
    assertEquals(1, diff.newPositions.size)
    assertEquals("459200101", diff.newPositions.first().cusip9)
    assertEquals(1, diff.exitedPositions.size)
    assertEquals("594918104", diff.exitedPositions.first().cusip9)
    assertEquals(1, diff.changedPositions.size)
    assertEquals(PositionDeltaType.DECREASED, diff.changedPositions.first().deltaType)
    assertEquals(-150_000L, diff.changedPositions.first().shareDelta)
    assertEquals(64, diff.diffDigestSha256.length)
  }

  @Test
  fun compileIso20022Sese023And025_emitsValidXmlAndRejectsBadCusip() {
    val msg23 = Form13fAndSeseEngine.compileIso20022Sese023(
      messageId = "TX-023",
      cusip9 = "037833100",
      quantity = 2500L,
      deliveringBic = "BKTRUS33XXX",
      receivingBic = "DTCYUS33XXX",
      settlementDateIso = "2027-01-05",
      movementType = Iso20022SeseType.SESE_023_DELI,
    )
    assertTrue(msg23.xmlPayload.contains("urn:iso:std:iso:20022:tech:xsd:sese.023.001.11"))
    assertTrue(msg23.xmlPayload.contains("<ISIN>US0378331005</ISIN>"))
    assertTrue(msg23.xmlPayload.contains("<SctiesMvmntTp>DELI</SctiesMvmntTp>"))

    val msg25 = Form13fAndSeseEngine.compileIso20022Sese025(
      messageId = "TX-025",
      cusip9 = "594918104",
      settledQuantity = 400L,
      deliveringBic = "BKTRUS33XXX",
      receivingBic = "DTCYUS33XXX",
      effectiveDateIso = "2027-01-05",
      statusCode = "SETT",
    )
    assertTrue(msg25.xmlPayload.contains("urn:iso:std:iso:20022:tech:xsd:sese.025.001.10"))
    assertTrue(msg25.xmlPayload.contains("<ISIN>US5949181045</ISIN>"))
    assertTrue(msg25.xmlPayload.contains("<Sts><Cd>SETT</Cd></Sts>"))

    val invalidCusip = runCatching {
      Form13fAndSeseEngine.compileIso20022Sese023(
        messageId = "TX-BAD",
        cusip9 = "917300AA1",
        quantity = 100L,
        deliveringBic = "BKTRUS33XXX",
        receivingBic = "DTCYUS33XXX",
        settlementDateIso = "2027-01-05",
      )
    }
    assertTrue(invalidCusip.isFailure)
  }

  @Test
  fun secEdgarClient_fetchesSubmissionsAndArchivesWithRateLimiting() = runBlocking {
    val fakeDataApi = object : SecDataApi {
      override suspend fun getSubmissions(cik10: String): SecSubmissionsResponse {
        assertEquals("0001067983", cik10)
        return SecSubmissionsResponse(
          cik = cik10,
          name = "BERKSHIRE HATHAWAY INC",
          tickers = listOf("BRK-B"),
          filings = SecFilingsWrapper(
            recent = SecRecentFilings(
              accessionNumber = listOf("0000950123-26-000200", "0000950123-26-000100"),
              filingDate = listOf("2026-11-14", "2026-08-14"),
              reportDate = listOf("2026-09-30", "2026-06-30"),
              form = listOf("13F-HR", "13F-HR"),
              primaryDocument = listOf("primary_doc.xml", "primary_doc.xml"),
            )
          ),
        )
      }
    }
    val fakeArchivesApi = object : SecArchivesApi {
      override suspend fun getFilingIndex(cikInt: String, accNoDash: String): SecArchiveIndexResponse {
        return SecArchiveIndexResponse(
          directory = SecArchiveDirectory(
            item = listOf(
              SecArchiveItem(name = "primary_doc.xml"),
              SecArchiveItem(name = "infotable.xml"),
            )
          )
        )
      }

      override suspend fun downloadTextFile(cikInt: String, accNoDash: String, fileName: String) =
        if (accNoDash.endsWith("200")) {
          """
          <informationTable xmlns="http://www.sec.gov/edgar/document/thirteenf/informationtable">
            <infoTable><nameOfIssuer>APPLE INC</nameOfIssuer><titleOfClass>COM</titleOfClass><cusip>037833100</cusip><value>90000</value><shrsOrPrnAmt><sshPrnamt>400000</sshPrnamt><sshPrnamtType>SH</sshPrnamtType></shrsOrPrnAmt></infoTable>
          </informationTable>
          """.trimIndent().toResponseBody("application/xml".toMediaType())
        } else {
          """
          <informationTable xmlns="http://www.sec.gov/edgar/document/thirteenf/informationtable">
            <infoTable><nameOfIssuer>APPLE INC</nameOfIssuer><titleOfClass>COM</titleOfClass><cusip>037833100</cusip><value>80000</value><shrsOrPrnAmt><sshPrnamt>300000</sshPrnamt><sshPrnamtType>SH</sshPrnamtType></shrsOrPrnAmt></infoTable>
          </informationTable>
          """.trimIndent().toResponseBody("application/xml".toMediaType())
        }
    }

    val client = SecEdgarClient(
      minRequestIntervalMs = 20L,
      dataApi = fakeDataApi,
      archivesApi = fakeArchivesApi,
    )
    val result = client.fetch13fSnapshotAndDiff("1067983")
    assertTrue(result.isSuccess)
    val snap = result.getOrThrow()
    assertEquals("BERKSHIRE HATHAWAY INC", snap.summary.entityName)
    assertEquals(1, snap.currentHoldings.size)
    assertEquals(100_000L, snap.diffResult?.changedPositions?.firstOrNull()?.shareDelta)

    val boundaryText = Form13fAndSeseEngine.adapterReadinessMatrix
      .joinToString(" ") { "${it.railName} ${it.complianceBoundary}" }.lowercase()
    assertFalse(boundaryText.contains("solar"))
    assertFalse(boundaryText.contains("qgr"))
  }
}
