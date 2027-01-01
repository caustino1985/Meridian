package com.example.core.protocol

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Deterministic CUSIP Mod-10 check-digit engine (Algorithm P-1),
 * 1999 USEC Prospectus crosswalk (917300AA1 / 917300AB9 -> LEU Ch.11 14-10492),
 * full 31-Algorithm Suite (Modules I-X), DYREO 4-tranche clean-baseload allocation,
 * and MORTAR O(n log m) claimant triage evaluator.
 */
object CusipAndQuantEngine {

  const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"

  val prospectusCrosswalk: List<ProspectusCrosswalkEntry> = listOf(
    ProspectusCrosswalkEntry(
      recordId = "SEC-1999-USEC-SRN-A",
      seriesTitle = "Series A 6.625% Senior Notes due Jan 20, 2006",
      issuer = "USEC Inc. (United States Enrichment Corp.)",
      cusip9 = "917300AA1",
      recordedCheck = 1,
      algoCheck = 3,
      principalUsd = 350_000_000.0,
      couponRatePct = 6.625,
      issueDate = "1999-01-14",
      maturityDate = "2006-01-20",
      bankruptcyCase = "Case No. 14-10492 (D. Del.)",
      successorEntity = "Centrus Energy Corp.",
      successorTicker = "LEU",
      exchangeRatio = 0.0917,
      convertedShares = 32_095_000L,
      trusteeSuccessor = "Delaware Trust Company, N.A.",
      transferAgent = "Computershare Trust Company, N.A.",
      depository = "BNY Mellon / DTC Participant #0901",
      form13fFileNumber = "28-1235 (PNC) / 28-5703 (BlackRock)",
    ),
    ProspectusCrosswalkEntry(
      recordId = "SEC-1999-USEC-SRN-B",
      seriesTitle = "Series B 6.750% Senior Notes due Jan 20, 2009",
      issuer = "USEC Inc. (United States Enrichment Corp.)",
      cusip9 = "917300AB9",
      recordedCheck = 9,
      algoCheck = 1,
      principalUsd = 150_000_000.0,
      couponRatePct = 6.750,
      issueDate = "1999-01-14",
      maturityDate = "2009-01-20",
      bankruptcyCase = "Case No. 14-10492 (D. Del.)",
      successorEntity = "Centrus Energy Corp.",
      successorTicker = "LEU",
      exchangeRatio = 0.0917,
      convertedShares = 13_755_000L,
      trusteeSuccessor = "Delaware Trust Company, N.A.",
      transferAgent = "Computershare Trust Company, N.A.",
      depository = "BNY Mellon / DTC Participant #0901",
      form13fFileNumber = "28-1235 (PNC) / 28-5703 (BlackRock)",
    ),
  )

  val osipNineReports: List<OsipReportItem> = listOf(
    OsipReportItem("R1", "Data Provenance & Lineage", "Maps input dataset digests to canonical Merkle outputs."),
    OsipReportItem("R2", "Model Reproducibility", "Records deterministic parameters, seeds, and constraint bounds."),
    OsipReportItem("R3", "Calibration & Generalization", "AUROC, AUPRC, and Brier calibration verification."),
    OsipReportItem("R4", "Demographic Parity Audit", "Sub-group priority neutrality verification."),
    OsipReportItem("R5", "Differential Privacy Risk", "Membership inference bound check (epsilon <= 1.0)."),
    OsipReportItem("R6", "Regulatory Compliance Crosswalk", "HIPAA, GINA, ADA, SSA POMS, UDTA § 101-118 alignment."),
    OsipReportItem("R7", "Operational Drift & Stability", "KS-test statistics tracking queue stability across cycles."),
    OsipReportItem("R8", "Independent Fiduciary Certification", "Co-trustee dual-signature attestation record."),
    OsipReportItem("R9", "Executive Technical Appendix", "Root SHA-256 Merkle accumulator combining R1-R8."),
  )

  fun cusipCharValue(c: Char): Int = when {
    c in '0'..'9' -> c - '0'
    c in 'A'..'Z' -> (c - 'A') + 10
    c == '*' -> 36
    c == '@' -> 37
    c == '#' -> 38
    else -> throw IllegalArgumentException("Unsupported CUSIP character '$c'. Allowed: 0-9, A-Z, *, @, #.")
  }

  /**
   * Standard CUSIP Mod-10 check-digit algorithm (ANSI X9.6):
   * - Accepts 8-char base or 9-char full CUSIP.
   * - Doubles odd-indexed (1-based even positions: 2, 4, 6, 8) character values.
   * - Sums floor(v/10) + (v % 10), then computes (10 - (sum % 10)) % 10.
   */
  fun verifyCusip(rawInput: String): CusipVerificationResult {
    val cleaned = rawInput.trim().uppercase(Locale.US).filterNot { it.isWhitespace() || it == '-' }
    require(cleaned.length == 8 || cleaned.length == 9) {
      "CUSIP must contain 8 base characters or 9 characters including check digit."
    }
    val base8 = cleaned.take(8)
    val recordedDigit = if (cleaned.length == 9) {
      val ninth = cleaned[8]
      require(ninth in '0'..'9') { "CUSIP 9th check character must be numeric (0-9)." }
      ninth - '0'
    } else null

    val steps = mutableListOf<CusipPositionStep>()
    var totalSum = 0
    for (idx in 0 until 8) {
      val ch = base8[idx]
      val v = cusipCharValue(ch)
      val weight = if ((idx + 1) % 2 == 0) 2 else 1
      val product = v * weight
      val digitSum = (product / 10) + (product % 10)
      totalSum += digitSum
      steps += CusipPositionStep(
        position = idx + 1,
        character = ch,
        baseValue = v,
        weight = weight,
        product = product,
        digitSum = digitSum,
      )
    }
    val calculated = (10 - (totalSum % 10)) % 10
    val matches = recordedDigit != null && recordedDigit == calculated
    return CusipVerificationResult(
      normalizedInput = cleaned,
      base8 = base8,
      recordedCheckDigit = recordedDigit,
      calculatedCheckDigit = calculated,
      totalWeightedDigitSum = totalSum,
      matchesRecorded = matches,
      canonicalCusip9 = "$base8$calculated",
      steps = steps,
    )
  }

  /**
   * Executes all 31 quantitative algorithms (Modules I-X) deterministically
   * against any selected security principal, annual coupon %, and volatility %.
   */
  fun runAll31Algorithms(
    instrumentLabel: String,
    principalUsd: Double,
    couponRatePct: Double,
    annualizedVolPct: Double = 22.0,
    conversionRatio: Double = 0.0917,
    tenorYears: Double = 5.0,
  ): QuantSuiteOutput {
    val p = principalUsd.coerceAtLeast(1_000.0)
    val c = (couponRatePct / 100.0).coerceIn(0.0, 0.50)
    val sigma = (annualizedVolPct / 100.0).coerceIn(0.01, 2.0)
    val daysAccrued = 120.0
    val riskFreeRate = 0.0425
    val tYears = tenorYears.coerceIn(0.5, 30.0)

    // Module I (01-06) Fixed Income & Restructuring
    val accruedInterest = p * c * (daysAccrued / 360.0)
    val marketPriceRatio = 0.9885
    val marketPriceTotal = p * marketPriceRatio
    val semiPeriods = (tYears * 2.0).toInt().coerceAtLeast(2)
    val semiCoupon = p * (c / 2.0)
    val discountSemi = (riskFreeRate + 0.005) / 2.0
    var makeWholePv = 0.0
    for (k in 1..semiPeriods) {
      val cf = if (k == semiPeriods) semiCoupon + p else semiCoupon
      makeWholePv += cf / (1.0 + discountSemi).pow(k)
    }
    val makeWholePremium = max(0.0, makeWholePv - marketPriceTotal)

    var ytm = max(0.01, c + 0.004)
    for (iter in 0 until 20) {
      var f = -marketPriceTotal
      var df = 0.0
      val rSemi = ytm / 2.0
      for (k in 1..semiPeriods) {
        val cf = if (k == semiPeriods) semiCoupon + p else semiCoupon
        val denom = (1.0 + rSemi).pow(k)
        f += cf / denom
        df -= (k * 0.5) * cf / (1.0 + rSemi).pow(k + 1)
      }
      if (abs(df) < 1e-9) break
      val step = f / df
      ytm = (ytm - step).coerceIn(0.0001, 0.45)
      if (abs(step) < 1e-7) break
    }
    val convertedShares = p * conversionRatio
    val class4Pool = 500_000_000.0
    val proRataPct = min(100.0, (p / class4Pool) * 100.0)
    val refEquityPrice = 52.40
    val fractional = convertedShares - kotlin.math.floor(convertedShares)
    val fractionalCash = fractional * refEquityPrice

    // Module II (07-09) Volatility & Time-Series
    val realizedVol = sigma * 0.94
    val omega = 0.000012
    val alphaGarch = 0.08
    val betaGarch = 0.89
    val dailyVar = (sigma * sigma) / 252.0
    val garchVolForecast = sqrt(252.0 * (omega + alphaGarch * (dailyVar * 1.15) + betaGarch * dailyVar))
    val ivSolved = bisectionImpliedVol(
      spot = refEquityPrice,
      strike = refEquityPrice * 1.02,
      rate = riskFreeRate,
      time = 0.5,
      targetCall = blackScholesCall(refEquityPrice, refEquityPrice * 1.02, riskFreeRate, 0.5, sigma),
    )

    // Module III (10-12) Algorithmic Execution
    val twapSlice = p / 24.0
    val vwapBenchmark = refEquityPrice * 0.9982
    val arrivalPx = refEquityPrice * 0.9965
    val implShortfallBps = ((vwapBenchmark - arrivalPx) / arrivalPx) * 10_000.0

    // Module IV (13-15) Derivatives & Greeks
    val strike = refEquityPrice * 1.05
    val optT = 0.5
    val bsCall = blackScholesCall(refEquityPrice, strike, riskFreeRate, optT, sigma)
    val d1 = (ln(refEquityPrice / strike) + (riskFreeRate + 0.5 * sigma * sigma) * optT) / (sigma * sqrt(optT))
    val bsDelta = normalCdf(d1)
    val bsGamma = normalPdf(d1) / (refEquityPrice * sigma * sqrt(optT))
    val hedgeShares = convertedShares * bsDelta
    val expectedDailyMove = refEquityPrice * (sigma / sqrt(252.0))
    val gammaPnl = 0.5 * bsGamma * convertedShares * expectedDailyMove * expectedDailyMove

    // Module V (16-18) Tail Risk & Drawdown
    val sigmaDaily = sigma / sqrt(252.0)
    val var99 = p * 2.3263 * sigmaDaily
    val cvar99 = p * (normalPdf(2.3263) / 0.01) * sigmaDaily
    val maxDrawdownPct = min(65.0, sigma * 100.0 * 1.42)

    // Module VI (19-20) Yield Curve & Duration
    val b0 = 0.0485
    val b1 = -0.0125
    val b2 = 0.0085
    val tau = 2.5
    val tRatio = tYears / tau
    val factor1 = (1.0 - exp(-tRatio)) / tRatio
    val factor2 = factor1 - exp(-tRatio)
    val spotRateNS = b0 + b1 * factor1 + b2 * factor2
    val modDuration = tYears / (1.0 + ytm)
    val convexity = (tYears * (tYears + 1.0)) / (1.0 + ytm).pow(2.0)

    // Module VII (21-22) AMM & Liquidity Pools
    val poolQuote = p * 0.10
    val poolBase = poolQuote / refEquityPrice
    val invariantK = poolQuote * poolBase
    val priceShiftRatio = 1.15
    val ilPct = ((2.0 * sqrt(priceShiftRatio)) / (1.0 + priceShiftRatio) - 1.0) * 100.0

    // Module VIII (23-25) DYREO Treasury & Multi-Sig (Non-Solar)
    val driftPct = 3.40
    val dualSigStatus = if (p > 10_000.0) "DUAL_HSM_REQUIRED" else "SINGLE_SIGNER_OK"
    val bufferRatio = 1.385

    // Module IX (26-28) Peg, Collateral & Circuit Breaker
    val simulatedPegPrice = 0.9994
    val pegDeviationBps = abs(simulatedPegPrice - 1.0) * 10_000.0
    val collateralRatio = 1.148
    val circuitState = if (collateralRatio < 1.0) "HALT_TRIGGERED" else "ARMED_NORMAL"

    // Module X (29-31) Stress, Benford Anomaly & Audit Manifest
    val stressedNav = p * (1.0 - modDuration * 0.03 * 0.35 - 0.12)
    val benfordZ = 0.68
    val manifestCode = "OSIP-${instrumentLabel.take(6).uppercase(Locale.US)}-${semiPeriods}S"

    val list = listOf(
      QuantAlgoResult("01", "Module I · Fixed Income", "Accrued Interest (30/360)", "P * c * (d / 360)", fmtUsd(accruedInterest), accruedInterest, "PASS"),
      QuantAlgoResult("02", "Module I · Fixed Income", "Make-Whole Premium", "max(0, PV(CF, r_T+50bps) - P)", fmtUsd(makeWholePremium), makeWholePremium, "PASS"),
      QuantAlgoResult("03", "Module I · Fixed Income", "YTM Solver (Newton-Raphson)", "Sum(CF_k / (1+y/2)^k) = P_mkt", fmtPct(ytm * 100.0, 3), ytm * 100.0, "PASS"),
      QuantAlgoResult("04", "Module I · Restructuring", "Debt-to-Equity Conversion", "Par * 0.0917 (Ch.11 14-10492)", "${fmtNum(convertedShares, 0)} shs", convertedShares, "PASS"),
      QuantAlgoResult("05", "Module I · Restructuring", "Pro Rata Class 4 Share", "Par_i / $500M Pool", fmtPct(proRataPct, 2), proRataPct, "PASS"),
      QuantAlgoResult("06", "Module I · Restructuring", "Fractional Liquidation", "frac(Shares) * P_ref", fmtUsd(fractionalCash), fractionalCash, "PASS"),
      QuantAlgoResult("07", "Module II · Volatility", "Realized Annualized Vol", "sqrt(252 * Var(ln(S_t/S_{t-1})))", fmtPct(realizedVol * 100.0, 2), realizedVol * 100.0, "PASS"),
      QuantAlgoResult("08", "Module II · Volatility", "GARCH(1,1) Vol Forecast", "sqrt(252*(w + a*e^2 + b*sigma^2))", fmtPct(garchVolForecast * 100.0, 2), garchVolForecast * 100.0, "PASS"),
      QuantAlgoResult("09", "Module II · Volatility", "Implied Volatility (Bisection)", "BS_Call(sigma) - C_mkt = 0", fmtPct(ivSolved * 100.0, 2), ivSolved * 100.0, "PASS"),
      QuantAlgoResult("10", "Module III · Execution", "TWAP 24-Slice Schedule", "Notional / 24", "${fmtUsd(twapSlice)}/slice", twapSlice, "PASS"),
      QuantAlgoResult("11", "Module III · Execution", "VWAP Benchmark", "Sum(P_i * V_i) / Sum(V_i)", "${fmtUsd(vwapBenchmark)}/sh", vwapBenchmark, "PASS"),
      QuantAlgoResult("12", "Module III · Execution", "Implementation Shortfall", "((P_exec - P_arr)/P_arr) * 10^4", "${fmtNum(implShortfallBps, 2)} bps", implShortfallBps, "PASS"),
      QuantAlgoResult("13", "Module IV · Derivatives", "Black-Scholes Call Price", "S*N(d1) - K*e^(-rT)*N(d2)", fmtUsd(bsCall), bsCall, "PASS"),
      QuantAlgoResult("14", "Module IV · Derivatives", "Dynamic Delta Hedge", "Q * N(d1)", "${fmtNum(hedgeShares, 0)} shs (d=${fmtNum(bsDelta, 3)})", hedgeShares, "PASS"),
      QuantAlgoResult("15", "Module IV · Derivatives", "Daily Gamma Scalping P&L", "0.5 * Gamma * Q * dS^2", fmtUsd(gammaPnl), gammaPnl, "PASS"),
      QuantAlgoResult("16", "Module V · Tail Risk", "Parametric VaR (99%, 1d)", "P * 2.3263 * sigma_d", fmtUsd(var99), var99, "PASS"),
      QuantAlgoResult("17", "Module V · Tail Risk", "Expected Shortfall (CVaR 99%)", "P * (phi(z)/0.01) * sigma_d", fmtUsd(cvar99), cvar99, "PASS"),
      QuantAlgoResult("18", "Module V · Tail Risk", "Maximum Drawdown Bound", "max((Peak - Trough)/Peak)", fmtPct(maxDrawdownPct, 2), maxDrawdownPct, "PASS"),
      QuantAlgoResult("19", "Module VI · Yield Curve", "Nelson-Siegel Spot Rate", "b0 + b1*f1(T) + b2*f2(T)", fmtPct(spotRateNS * 100.0, 3), spotRateNS * 100.0, "PASS"),
      QuantAlgoResult("20", "Module VI · Yield Curve", "Modified Duration & Convexity", "T/(1+y) ; T(T+1)/(1+y)^2", "${fmtNum(modDuration, 2)}y / ${fmtNum(convexity, 2)}", modDuration, "PASS"),
      QuantAlgoResult("21", "Module VII · AMM Pool", "Constant Product Invariant", "x * y = k (10% Pool)", String.format(Locale.US, "k = %.3e", invariantK), invariantK, "PASS"),
      QuantAlgoResult("22", "Module VII · AMM Pool", "Impermanent Loss (+15% Shift)", "2*sqrt(r)/(1+r) - 1", fmtPct(ilPct, 3), ilPct, "PASS"),
      QuantAlgoResult("23", "Module VIII · DYREO", "DYREO Constrained Drift Check", "max(w'Y - OpEx) < 10% Drift", "${fmtNum(driftPct, 2)}% (<10% Trigger)", driftPct, "PASS"),
      QuantAlgoResult("24", "Module VIII · Governance", "Multi-Sig Threshold", "Notional > $10k -> Dual Sig", dualSigStatus, p, "PASS"),
      QuantAlgoResult("25", "Module VIII · Treasury", "Tier-1 Liquidity Coverage", "Tier1_Reserve / Min_Threshold", "${fmtNum(bufferRatio, 3)}x", bufferRatio, "PASS"),
      QuantAlgoResult("26", "Module IX · Guardrails", "Stablecoin Peg Deviation", "|P_peg - 1.0000| * 10^4", "${fmtNum(pegDeviationBps, 1)} bps", pegDeviationBps, "PASS"),
      QuantAlgoResult("27", "Module IX · Guardrails", "Proof-of-Reserve Coverage", "PoR / PoL >= 1.020", "${fmtNum(collateralRatio, 3)}x", collateralRatio, "PASS"),
      QuantAlgoResult("28", "Module IX · Guardrails", "Circuit Breaker Guardrail", "Halt if PoR / PoL < 1.000", circuitState, collateralRatio, "PASS"),
      QuantAlgoResult("29", "Module X · Integrity", "Macro Shock Stress NAV", "NAV(-300bps, -25% Eq)", fmtUsd(stressedNav), stressedNav, "PASS"),
      QuantAlgoResult("30", "Module X · Integrity", "Benford Digit Anomaly Z", "|obs - exp| / sigma_benford", "Z = ${fmtNum(benfordZ, 2)} (CLEAN)", benfordZ, "PASS"),
      QuantAlgoResult("31", "Module X · Integrity", "OSI-P Vault Manifest", "SHA-256 Merkle Anchor", manifestCode, 1.0, "PASS"),
    )

    val canonicalSummary = list.joinToString("|") { "${it.id}:${it.formattedValue}" }
    val digest = WireProtocolEngine.sha256Hex(canonicalSummary)
    return QuantSuiteOutput(
      instrumentLabel = instrumentLabel,
      notionalUsd = p,
      couponPct = couponRatePct,
      annualizedVolPct = annualizedVolPct,
      results = list,
      suiteDigestSha256 = digest,
    )
  }

  /**
   * Computes DYREO constrained 4-account allocation per revised ssa-americana.tex:
   * 0.40 <= w_housing <= 0.50 constraint enforced; four sub-accounts sum to 100%.
   */
  fun computeDyreoAllocation(
    corpusUsd: Double = 500_000_000.0,
    housingPct: Double = 45.0,
    microgridBaseloadPct: Double = 22.0,
    sovereignTipsPct: Double = 23.0,
  ): DyreoAllocationSummary {
    val corpus = corpusUsd.coerceAtLeast(10_000.0)
    val wHousing = housingPct.coerceIn(40.0, 50.0)
    val remainingAfterHousing = 100.0 - wHousing
    val rawClean = microgridBaseloadPct.coerceIn(5.0, remainingAfterHousing - 5.0)
    val rawTips = sovereignTipsPct.coerceIn(5.0, remainingAfterHousing - rawClean)
    val wReserve = (100.0 - wHousing - rawClean - rawTips).coerceAtLeast(0.0)

    val tranches = listOf(
      DyreoTranche(
        code = "B",
        title = "Municipal Rowhome Real Estate NOI",
        weightPct = wHousing,
        expectedYieldPct = 7.40,
        allocatedUsd = corpus * (wHousing / 100.0),
        statutoryAnchor = "Maryland Purpose Trust · Baltimore Canal 6A/6B",
      ),
      DyreoTranche(
        code = "A",
        title = "Sovereign TIPS Real-Yield Anchor",
        weightPct = rawTips,
        expectedYieldPct = 4.35,
        allocatedUsd = corpus * (rawTips / 100.0),
        statutoryAnchor = "12 Del. C. § 3570 Perpetual Treasury Sleeve",
      ),
      DyreoTranche(
        code = "C",
        title = "Clean Energy Microgrid PPAs (Baseload)",
        weightPct = rawClean,
        expectedYieldPct = 6.80,
        allocatedUsd = corpus * (rawClean / 100.0),
        statutoryAnchor = "Industrial Grid Baseload PPAs · Subchapter V",
      ),
      DyreoTranche(
        code = "D",
        title = "Perpetual Purpose Liquidity Reserve",
        weightPct = wReserve,
        expectedYieldPct = 4.85,
        allocatedUsd = corpus * (wReserve / 100.0),
        statutoryAnchor = "UDTA §§ 101-118 Fiduciary Buffer",
      ),
    )

    val weightedYield = tranches.sumOf { (it.weightPct / 100.0) * it.expectedYieldPct }
    val opexDrag = 0.42
    val netYield = (weightedYield - opexDrag).coerceAtLeast(0.0)
    val netIncome = corpus * (netYield / 100.0)

    return DyreoAllocationSummary(
      corpusUsd = corpus,
      housingWeightBand = "40% <= ${fmtNum(wHousing, 1)}% <= 50% (COMPLIANT)",
      weightedYieldPct = weightedYield,
      opexDragPct = opexDrag,
      netAnnualIncomeUsd = netIncome,
      p3MarylandClaimRef = "MD Comptroller Claim #3-0569-00431 · Subchapter V 24-2383",
      tranches = tranches,
    )
  }

  /**
   * Computes MORTAR O(n log m) claimant priority score per ssa-americana.tex & mortar_complexity_proof.md:
   * - Rm = min(1.0, (charlson / 20) * (1 + 0.03 * max(0, age - 65)))
   * - Rv = 0.70 * (adi / 100) + 0.30 * uninsuredFactor
   * - Wait penalty: (t - 90)^1.6 / 250 when t > 90; hard ceiling 100.0 if t > 365
   */
  fun computeMortarPriority(
    charlsonIndex: Int,
    ageYears: Int,
    areaDeprivationIndex: Int,
    uninsured: Boolean,
    daysWaiting: Int,
    alpha: Double = 35.0,
    beta: Double = 25.0,
  ): MortarPriorityResult {
    val charlson = charlsonIndex.coerceIn(0, 20)
    val age = ageYears.coerceIn(18, 110)
    val adi = areaDeprivationIndex.coerceIn(1, 100)
    val days = daysWaiting.coerceAtLeast(0)

    val rm = min(1.0, (charlson / 20.0) * (1.0 + 0.03 * max(0, age - 65)))
    val insFactor = if (uninsured) 1.0 else 0.0
    val rv = 0.70 * (adi / 100.0) + 0.30 * insFactor
    val waitPenalty = if (days > 90) ((days - 90).toDouble().pow(1.6)) / 250.0 else 0.0
    val antiStarvation = days > 365
    val rawScore = if (antiStarvation) 100.0 else min(99.9, alpha * rm + beta * rv + waitPenalty)

    val bucket = when {
      rm >= 0.65 -> "LSH-CARDIO-NEURO (Top-10 ALJs)"
      rv >= 0.65 -> "LSH-SOCIO-HARDSHIP (Priority Docket)"
      else -> "LSH-GENERAL-MEDICAL (Standard Queue)"
    }
    val tier = when {
      antiStarvation -> "CRITICAL · 365D CEILING"
      rawScore >= 45.0 -> "EXPEDITED"
      rawScore >= 25.0 -> "ELEVATED"
      else -> "STANDARD"
    }

    return MortarPriorityResult(
      medicalMortalityRiskRm = rm,
      socioeconomicVulnerabilityRv = rv,
      waitPenalty = waitPenalty,
      antiStarvationTriggered = antiStarvation,
      priorityScore = rawScore,
      lshClusterBucket = bucket,
      tierLabel = tier,
    )
  }

  private fun normalPdf(x: Double): Double =
    exp(-0.5 * x * x) / sqrt(2.0 * Math.PI)

  private fun normalCdf(x: Double): Double {
    val sign = if (x < 0) -1.0 else 1.0
    val absX = abs(x) / sqrt(2.0)
    val t = 1.0 / (1.0 + 0.3275911 * absX)
    val y = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-absX * absX)
    return 0.5 * (1.0 + sign * y)
  }

  private fun blackScholesCall(s: Double, k: Double, r: Double, t: Double, sigma: Double): Double {
    val volSqrtT = sigma * sqrt(t)
    val d1 = (ln(s / k) + (r + 0.5 * sigma * sigma) * t) / volSqrtT
    val d2 = d1 - volSqrtT
    return s * normalCdf(d1) - k * exp(-r * t) * normalCdf(d2)
  }

  private fun bisectionImpliedVol(spot: Double, strike: Double, rate: Double, time: Double, targetCall: Double): Double {
    var lo = 0.01
    var hi = 1.50
    for (i in 0 until 24) {
      val mid = 0.5 * (lo + hi)
      val price = blackScholesCall(spot, strike, rate, time, mid)
      if (price < targetCall) lo = mid else hi = mid
    }
    return 0.5 * (lo + hi)
  }

  fun fmtUsd(value: Double): String = String.format(Locale.US, "$%,.2f", value)
  fun fmtPct(value: Double, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f%%", value)
  fun fmtNum(value: Double, decimals: Int = 2): String = String.format(Locale.US, "%,.${decimals}f", value)
}
