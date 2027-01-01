package com.example.core.network

import com.example.core.protocol.Form13fDiffResult
import com.example.core.protocol.Form13fFilingMeta
import com.example.core.protocol.Form13fHolding
import com.example.core.protocol.Form13fAndSeseEngine
import com.example.core.protocol.SecSubmissionSummary
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

data class SecSubmissionsResponse(
  val cik: String? = null,
  val name: String? = null,
  val sicDescription: String? = null,
  val tickers: List<String> = emptyList(),
  val filings: SecFilingsWrapper? = null,
)

data class SecFilingsWrapper(
  val recent: SecRecentFilings? = null,
)

data class SecRecentFilings(
  val accessionNumber: List<String> = emptyList(),
  val filingDate: List<String> = emptyList(),
  val reportDate: List<String> = emptyList(),
  val form: List<String> = emptyList(),
  val primaryDocument: List<String> = emptyList(),
)

data class SecArchiveIndexResponse(
  val directory: SecArchiveDirectory? = null,
)

data class SecArchiveDirectory(
  val item: List<SecArchiveItem> = emptyList(),
)

data class SecArchiveItem(
  val name: String? = null,
  val size: String? = null,
  @Json(name = "last-modified") val lastModified: String? = null,
)

interface SecDataApi {
  @GET("submissions/CIK{cik10}.json")
  suspend fun getSubmissions(@Path("cik10") cik10: String): SecSubmissionsResponse
}

interface SecArchivesApi {
  @GET("Archives/edgar/data/{cikInt}/{accNoDash}/index.json")
  suspend fun getFilingIndex(
    @Path("cikInt") cikInt: String,
    @Path("accNoDash") accNoDash: String,
  ): SecArchiveIndexResponse

  @GET("Archives/edgar/data/{cikInt}/{accNoDash}/{fileName}")
  suspend fun downloadTextFile(
    @Path("cikInt") cikInt: String,
    @Path("accNoDash") accNoDash: String,
    @Path("fileName") fileName: String,
  ): ResponseBody
}

data class Sec13fSnapshotResult(
  val summary: SecSubmissionSummary,
  val latestFiling: Form13fFilingMeta?,
  val priorFiling: Form13fFilingMeta?,
  val currentHoldings: List<Form13fHolding>,
  val priorHoldings: List<Form13fHolding>,
  val diffResult: Form13fDiffResult?,
)

/**
 * Tokenless public SEC EDGAR client (`data.sec.gov` and `www.sec.gov/Archives`)
 * with declared User-Agent compliance and coroutine mutex rate-limiting
 * (minimum 120 ms interval between outbound requests, staying below SEC's 10 req/s ceiling).
 */
class SecEdgarClient(
  val userAgent: String = DEFAULT_USER_AGENT,
  private val minRequestIntervalMs: Long = 120L,
  private val dataApi: SecDataApi = createDataApi(userAgent),
  private val archivesApi: SecArchivesApi = createArchivesApi(userAgent),
  private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
  init {
    require(userAgent.isNotBlank() && userAgent.contains("@")) {
      "SEC EDGAR requires a declared User-Agent with contact email (e.g., MeridianProtocolEngine/2.0 (contact@domain))."
    }
  }

  private val rateMutex = Mutex()
  private var lastRequestAtMs = 0L

  private suspend fun <T> rateLimited(block: suspend () -> T): T {
    rateMutex.withLock {
      val elapsed = nowMs() - lastRequestAtMs
      if (lastRequestAtMs > 0L && elapsed < minRequestIntervalMs) {
        delay(minRequestIntervalMs - elapsed)
      }
      lastRequestAtMs = nowMs()
    }
    return block()
  }

  suspend fun fetch13fSnapshotAndDiff(rawCik: String): Result<Sec13fSnapshotResult> = runCatching {
    val cik10 = normalizeCik10(rawCik)
    val cikInt = cik10.trimStart('0').ifEmpty { "0" }
    val sub = rateLimited { dataApi.getSubmissions(cik10) }

    val recent = sub.filings?.recent
    val forms = recent?.form.orEmpty()
    val filings = mutableListOf<Form13fFilingMeta>()
    for (idx in forms.indices) {
      val form = forms[idx]
      if (form.equals("13F-HR", ignoreCase = true) || form.equals("13F-HR/A", ignoreCase = true)) {
        val acc = recent?.accessionNumber?.getOrNull(idx).orEmpty()
        val fDate = recent?.filingDate?.getOrNull(idx).orEmpty()
        val rDate = recent?.reportDate?.getOrNull(idx).orEmpty()
        val pDoc = recent?.primaryDocument?.getOrNull(idx).orEmpty()
        if (acc.isNotBlank()) {
          filings += Form13fFilingMeta(
            form = form,
            filingDate = fDate,
            reportDate = rDate,
            accessionNumber = acc,
            primaryDocument = pDoc,
          )
        }
      }
      if (filings.size >= 6) break
    }

    val summary = SecSubmissionSummary(
      cik10 = cik10,
      entityName = sub.name.orEmpty().ifBlank { "CIK $cik10" },
      sicDescription = sub.sicDescription.orEmpty(),
      tickers = sub.tickers,
      recent13fFilings = filings,
    )

    val latest = filings.getOrNull(0)
    val prior = filings.getOrNull(1)

    val currentPair = if (latest != null) {
      loadHoldingsForFiling(cikInt, latest)
    } else {
      latest to emptyList()
    }
    val priorPair = if (prior != null) {
      loadHoldingsForFiling(cikInt, prior)
    } else {
      prior to emptyList()
    }

    val currentHoldings = currentPair.second
    val priorHoldings = priorPair.second
    val diff = if (currentHoldings.isNotEmpty() && priorHoldings.isNotEmpty()) {
      Form13fAndSeseEngine.diff13fQuarters(
        prior = priorHoldings,
        current = currentHoldings,
        priorFilingDate = prior?.filingDate.orEmpty().ifBlank { "Prior 13F" },
        currentFilingDate = latest?.filingDate.orEmpty().ifBlank { "Latest 13F" },
      )
    } else {
      null
    }

    Sec13fSnapshotResult(
      summary = summary,
      latestFiling = currentPair.first,
      priorFiling = priorPair.first,
      currentHoldings = currentHoldings,
      priorHoldings = priorHoldings,
      diffResult = diff,
    )
  }

  private suspend fun loadHoldingsForFiling(
    cikInt: String,
    filing: Form13fFilingMeta,
  ): Pair<Form13fFilingMeta, List<Form13fHolding>> {
    val accNoDash = filing.accessionNumber.replace("-", "")
    val index = rateLimited { archivesApi.getFilingIndex(cikInt, accNoDash) }
    val candidates = selectXmlInfoTableCandidates(
      items = index.directory?.item.orEmpty(),
      primaryDoc = filing.primaryDocument,
    )
    for (fileName in candidates) {
      val xmlText = rateLimited {
        archivesApi.downloadTextFile(cikInt, accNoDash, fileName).use { it.string() }
      }
      val parsed = Form13fAndSeseEngine.parse13fInformationTable(xmlText)
      if (parsed.isNotEmpty()) {
        return filing.copy(xmlInfoTableFile = fileName) to parsed
      }
    }
    return filing to emptyList()
  }

  companion object {
    const val DEFAULT_USER_AGENT = "MeridianProtocolEngine/2.0 (compliance@coinexchange.studio.ai)"
    private const val DATA_SEC_URL = "https://data.sec.gov/"
    private const val ARCHIVES_SEC_URL = "https://www.sec.gov/"

    fun normalizeCik10(raw: String): String {
      val digits = raw.filter { it.isDigit() }
      require(digits.isNotEmpty() && digits.length <= 10) {
        "CIK must contain 1 to 10 numeric digits."
      }
      return digits.padStart(10, '0')
    }

    fun selectXmlInfoTableCandidates(
      items: List<SecArchiveItem>,
      primaryDoc: String,
    ): List<String> {
      val primaryFile = primaryDoc.substringAfterLast('/').lowercase()
      val xmlNames = items.mapNotNull { it.name?.trim() }
        .filter { name ->
          val lower = name.lowercase()
          lower.endsWith(".xml") &&
            lower != primaryFile &&
            !lower.endsWith("xslform13f_x02.xml") &&
            !lower.contains("xslt")
        }
      return xmlNames.sortedByDescending { name ->
        val lower = name.lowercase()
        var score = 0
        if (lower.contains("infotable") || lower.contains("informationtable")) score += 10
        if (lower.contains("13f")) score += 4
        if (lower.contains("primary_doc")) score -= 8
        score
      }
    }

    private fun buildClient(userAgent: String): OkHttpClient {
      val uaInterceptor = Interceptor { chain ->
        val req = chain.request().newBuilder()
          .header("User-Agent", userAgent)
          .header("Accept", "application/json, application/xml, text/xml, */*")
          .build()
        chain.proceed(req)
      }
      return com.example.core.security.I2pTransportManager.buildGuardedOkHttpClient(
        connectTimeoutSec = 12L,
        readTimeoutSec = 20L,
        extraInterceptors = listOf(
          uaInterceptor,
          HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC },
        ),
      )
    }

    fun createDataApi(userAgent: String): SecDataApi {
      val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
      return Retrofit.Builder()
        .baseUrl(DATA_SEC_URL)
        .client(buildClient(userAgent))
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(SecDataApi::class.java)
    }

    fun createArchivesApi(userAgent: String): SecArchivesApi {
      val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
      return Retrofit.Builder()
        .baseUrl(ARCHIVES_SEC_URL)
        .client(buildClient(userAgent))
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(SecArchivesApi::class.java)
    }
  }
}
