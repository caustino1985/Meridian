package com.example

import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.EnvelopeProtocol
import com.example.core.protocol.ProtocolBlock
import com.example.core.protocol.ProtocolBlockStandard
import com.example.core.protocol.WireProtocolEngine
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
}
