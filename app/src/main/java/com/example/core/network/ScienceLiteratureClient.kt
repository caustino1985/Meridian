package com.example.core.network

import com.example.core.security.I2pTransportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.StringReader
import java.util.Locale

enum class LiteratureSource(val label: String) {
  NIH_PUBMED("NIH PubMed"),
  ARXIV("arXiv"),
}

enum class LiteratureSearchScope(val label: String) {
  BOTH("NIH PubMed + arXiv"),
  NIH_PUBMED_ONLY("NIH PubMed Only"),
  ARXIV_ONLY("arXiv Only"),
}

data class ScienceArticle(
  val source: LiteratureSource,
  val identifier: String,
  val canonicalUrl: String,
  val title: String,
  val authorsSummary: String,
  val venueOrCategory: String,
  val publishedDate: String,
  val abstractText: String,
) {
  val formattedExcerptForAi: String
    get() = buildString {
      append("[${source.name} | $identifier] $title")
      if (venueOrCategory.isNotBlank() || publishedDate.isNotBlank()) {
        append(" (${listOf(venueOrCategory, publishedDate).filter { it.isNotBlank() }.joinToString(", ")})")
      }
      appendLine()
      appendLine("Canonical URL: $canonicalUrl")
      append(abstractText.trim())
    }.take(2000)
}

/**
 * Live scientific literature retrieval client strictly locked to:
 * 1) NIH PubMed E-utilities (https://eutils.ncbi.nlm.nih.gov/entrez/eutils/)
 * 2) arXiv Atom API (https://export.arxiv.org/api/query)
 * Routed exclusively through I2pTransportManager's TLS 1.3 / PQC / I2P-guarded OkHttpClient.
 */
class ScienceLiteratureClient(
  private val clientProvider: () -> OkHttpClient = {
    I2pTransportManager.buildGuardedOkHttpClient(
      connectTimeoutSec = 14L,
      readTimeoutSec = 22L,
    )
  },
) {

  suspend fun searchAuthorizedLiterature(
    query: String,
    scope: LiteratureSearchScope = LiteratureSearchScope.BOTH,
    maxPerSource: Int = 4,
  ): Result<List<ScienceArticle>> = withContext(Dispatchers.IO) {
    runCatching {
      val cleanQuery = query.trim()
      require(cleanQuery.length >= 2) { "Enter at least 2 characters to search NIH PubMed or arXiv." }
      val limit = maxPerSource.coerceIn(1, 8)
      val results = mutableListOf<ScienceArticle>()
      val failures = mutableListOf<String>()

      if (scope == LiteratureSearchScope.BOTH || scope == LiteratureSearchScope.NIH_PUBMED_ONLY) {
        runCatching { fetchPubMedArticles(cleanQuery, limit) }
          .onSuccess { results += it }
          .onFailure { failures += "NIH PubMed: ${it.localizedMessage ?: "fetch error"}" }
      }

      if (scope == LiteratureSearchScope.BOTH || scope == LiteratureSearchScope.ARXIV_ONLY) {
        runCatching { fetchArxivArticles(cleanQuery, limit) }
          .onSuccess { results += it }
          .onFailure { failures += "arXiv: ${it.localizedMessage ?: "fetch error"}" }
      }

      if (results.isEmpty() && failures.isNotEmpty()) {
        throw IOException(failures.joinToString(" | "))
      }

      results.filter { isAuthorizedScienceArticle(it) }
    }
  }

  private fun fetchPubMedArticles(query: String, maxResults: Int): List<ScienceArticle> {
    val searchUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi".toHttpUrl().newBuilder()
      .addQueryParameter("db", "pubmed")
      .addQueryParameter("term", query)
      .addQueryParameter("retmax", maxResults.toString())
      .addQueryParameter("retmode", "xml")
      .addQueryParameter("sort", "relevance")
      .build()

    val searchXml = executeGet(searchUrl.toString())
    val pmids = parsePubMedEsearchXml(searchXml)
    if (pmids.isEmpty()) return emptyList()

    val fetchUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi".toHttpUrl().newBuilder()
      .addQueryParameter("db", "pubmed")
      .addQueryParameter("id", pmids.joinToString(","))
      .addQueryParameter("retmode", "xml")
      .build()

    val fetchXml = executeGet(fetchUrl.toString())
    return parsePubMedEfetchXml(fetchXml)
  }

  private fun fetchArxivArticles(query: String, maxResults: Int): List<ScienceArticle> {
    val arxivUrl = "https://export.arxiv.org/api/query".toHttpUrl().newBuilder()
      .addQueryParameter("search_query", "all:$query")
      .addQueryParameter("start", "0")
      .addQueryParameter("max_results", maxResults.toString())
      .addQueryParameter("sortBy", "relevance")
      .addQueryParameter("sortOrder", "descending")
      .build()

    val atomXml = executeGet(arxivUrl.toString())
    return parseArxivAtomXml(atomXml)
  }

  private fun executeGet(url: String): String {
    require(isAuthorizedEndpointUrl(url)) {
      "Blocked unauthorized knowledge endpoint: only NIH PubMed and arXiv endpoints are permitted."
    }
    val req = Request.Builder()
      .url(url)
      .header("User-Agent", SecEdgarClient.DEFAULT_USER_AGENT)
      .header("Accept", "application/xml, application/atom+xml, text/xml")
      .get()
      .build()

    clientProvider().newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) {
        throw IOException("HTTP ${resp.code} from ${req.url.host}")
      }
      return resp.body?.string().orEmpty()
    }
  }

  companion object {
    private val ALLOWED_API_HOSTS = setOf(
      "eutils.ncbi.nlm.nih.gov",
      "export.arxiv.org",
    )

    private val ALLOWED_CANONICAL_PREFIXES = listOf(
      "https://pubmed.ncbi.nlm.nih.gov/",
      "https://pmc.ncbi.nlm.nih.gov/",
      "https://arxiv.org/abs/",
    )

    fun isAuthorizedEndpointUrl(url: String): Boolean = runCatching {
      val parsed = url.trim().toHttpUrl()
      parsed.scheme == "https" && parsed.host.lowercase(Locale.US) in ALLOWED_API_HOSTS
    }.getOrDefault(false)

    fun isAuthorizedScienceArticle(article: ScienceArticle): Boolean {
      val cleanUrl = article.canonicalUrl.trim()
      val hasValidPrefix = ALLOWED_CANONICAL_PREFIXES.any { cleanUrl.startsWith(it, ignoreCase = true) }
      val hasValidId = when (article.source) {
        LiteratureSource.NIH_PUBMED -> article.identifier.startsWith("PMID:") && article.identifier.removePrefix("PMID:").all { it.isDigit() }
        LiteratureSource.ARXIV -> article.identifier.startsWith("arXiv:") && article.identifier.length > 6
      }
      return hasValidPrefix && hasValidId && article.title.isNotBlank() && article.abstractText.isNotBlank()
    }

    fun parsePubMedEsearchXml(xml: String): List<String> {
      if (xml.isBlank()) return emptyList()
      val ids = mutableListOf<String>()
      val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
      val parser = factory.newPullParser()
      parser.setInput(StringReader(xml))
      var inIdList = false
      var currentTag = ""
      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> {
            currentTag = parser.name.orEmpty()
            if (currentTag == "IdList") inIdList = true
          }
          XmlPullParser.TEXT -> {
            if (inIdList && currentTag == "Id") {
              val id = parser.text?.trim().orEmpty()
              if (id.isNotBlank() && id.all { it.isDigit() }) ids += id
            }
          }
          XmlPullParser.END_TAG -> {
            if (parser.name == "IdList") inIdList = false
            currentTag = ""
          }
        }
        event = parser.next()
      }
      return ids.distinct()
    }

    fun parsePubMedEfetchXml(xml: String): List<ScienceArticle> {
      if (xml.isBlank()) return emptyList()
      val articles = mutableListOf<ScienceArticle>()
      val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
      val parser = factory.newPullParser()
      parser.setInput(StringReader(xml))

      var inArticle = false
      var inJournal = false
      var inPubDate = false
      var inAuthor = false

      var pmid = ""
      var title = StringBuilder()
      var abstractBuf = StringBuilder()
      var journalTitle = ""
      var pubYear = ""
      val authors = mutableListOf<String>()
      var currentLastName = ""
      var tagStack = ArrayDeque<String>()

      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> {
            val tag = parser.name.orEmpty()
            tagStack.addLast(tag)
            when (tag) {
              "PubmedArticle" -> {
                inArticle = true
                pmid = ""
                title = StringBuilder()
                abstractBuf = StringBuilder()
                journalTitle = ""
                pubYear = ""
                authors.clear()
              }
              "Journal" -> if (inArticle) inJournal = true
              "PubDate" -> if (inJournal) inPubDate = true
              "Author" -> if (inArticle) {
                inAuthor = true
                currentLastName = ""
              }
              "AbstractText" -> if (inArticle && abstractBuf.isNotEmpty()) {
                abstractBuf.append(" ")
              }
            }
          }
          XmlPullParser.TEXT -> {
            if (inArticle) {
              val txt = parser.text.orEmpty()
              val parent = tagStack.getOrNull(tagStack.size - 2).orEmpty()
              when (tagStack.lastOrNull()) {
                "PMID" -> if (pmid.isBlank() && parent == "MedlineCitation") pmid = txt.trim()
                "ArticleTitle" -> title.append(txt)
                "AbstractText" -> abstractBuf.append(txt)
                "Title" -> if (inJournal && journalTitle.isBlank()) journalTitle = txt.trim()
                "ISOAbbreviation" -> if (inJournal && journalTitle.isBlank()) journalTitle = txt.trim()
                "Year" -> if (inPubDate && pubYear.isBlank()) pubYear = txt.trim()
                "LastName" -> if (inAuthor) currentLastName = txt.trim()
              }
            }
          }
          XmlPullParser.END_TAG -> {
            val tag = parser.name.orEmpty()
            when (tag) {
              "Author" -> {
                if (inAuthor && currentLastName.isNotBlank()) authors += currentLastName
                inAuthor = false
              }
              "PubDate" -> inPubDate = false
              "Journal" -> inJournal = false
              "PubmedArticle" -> {
                if (inArticle && pmid.isNotBlank() && title.isNotBlank()) {
                  val cleanAbstract = abstractBuf.toString().replace(Regex("\\s+"), " ").trim()
                    .ifBlank { "Indexed in NIH PubMed (PMID:$pmid). Abstract text omitted by publisher." }
                  articles += ScienceArticle(
                    source = LiteratureSource.NIH_PUBMED,
                    identifier = "PMID:$pmid",
                    canonicalUrl = "https://pubmed.ncbi.nlm.nih.gov/$pmid/",
                    title = title.toString().replace(Regex("\\s+"), " ").trim(),
                    authorsSummary = authors.take(3).joinToString(", ").let {
                      if (authors.size > 3) "$it et al." else it
                    }.ifBlank { "NIH PubMed Authors" },
                    venueOrCategory = journalTitle.ifBlank { "PubMed MEDLINE" },
                    publishedDate = pubYear,
                    abstractText = cleanAbstract,
                  )
                }
                inArticle = false
              }
            }
            if (tagStack.isNotEmpty()) tagStack.removeLast()
          }
        }
        event = parser.next()
      }
      return articles
    }

    fun parseArxivAtomXml(xml: String): List<ScienceArticle> {
      if (xml.isBlank()) return emptyList()
      val articles = mutableListOf<ScienceArticle>()
      val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
      val parser = factory.newPullParser()
      parser.setInput(StringReader(xml))

      var inEntry = false
      var inAuthor = false
      var rawId = ""
      var title = StringBuilder()
      var summary = StringBuilder()
      var published = ""
      var primaryCategory = ""
      val authors = mutableListOf<String>()
      var currentTag = ""

      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> {
            currentTag = parser.name.orEmpty()
            when (currentTag) {
              "entry" -> {
                inEntry = true
                rawId = ""
                title = StringBuilder()
                summary = StringBuilder()
                published = ""
                primaryCategory = ""
                authors.clear()
              }
              "author" -> if (inEntry) inAuthor = true
              "arxiv:primary_category", "primary_category" -> if (inEntry && primaryCategory.isBlank()) {
                primaryCategory = parser.getAttributeValue(null, "term").orEmpty()
              }
              "category" -> if (inEntry && primaryCategory.isBlank()) {
                primaryCategory = parser.getAttributeValue(null, "term").orEmpty()
              }
            }
          }
          XmlPullParser.TEXT -> {
            if (inEntry) {
              val txt = parser.text.orEmpty()
              when (currentTag) {
                "id" -> rawId += txt.trim()
                "title" -> title.append(txt)
                "summary" -> summary.append(txt)
                "published" -> if (published.isBlank()) published = txt.trim().take(10)
                "name" -> if (inAuthor) {
                  val name = txt.trim()
                  if (name.isNotBlank()) authors += name
                }
              }
            }
          }
          XmlPullParser.END_TAG -> {
            val tag = parser.name.orEmpty()
            when (tag) {
              "author" -> inAuthor = false
              "entry" -> {
                if (inEntry && rawId.isNotBlank() && title.isNotBlank()) {
                  val arxivId = rawId.substringAfter("/abs/").trim()
                  val cleanUrl = if (arxivId.isNotBlank()) {
                    "https://arxiv.org/abs/$arxivId"
                  } else {
                    rawId.replace("http://", "https://")
                  }
                  articles += ScienceArticle(
                    source = LiteratureSource.ARXIV,
                    identifier = "arXiv:$arxivId",
                    canonicalUrl = cleanUrl,
                    title = title.toString().replace(Regex("\\s+"), " ").trim(),
                    authorsSummary = authors.take(3).joinToString(", ").let {
                      if (authors.size > 3) "$it et al." else it
                    }.ifBlank { "arXiv Preprint Authors" },
                    venueOrCategory = primaryCategory.ifBlank { "arXiv Preprint" },
                    publishedDate = published,
                    abstractText = summary.toString().replace(Regex("\\s+"), " ").trim(),
                  )
                }
                inEntry = false
              }
            }
            currentTag = ""
          }
        }
        event = parser.next()
      }
      return articles
    }
  }
}
