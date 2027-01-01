package com.example

import com.example.core.ai.GeminiVaultAiService
import com.example.core.data.AutoTradeAction
import com.example.core.data.ScienceDomain
import com.example.core.data.SignalBias
import com.example.core.data.VaultAutoAccount
import com.example.core.data.VaultRiskGuard
import com.example.core.data.VaultRiskTier
import com.example.core.network.LiteratureSource
import com.example.core.network.ScienceArticle
import com.example.core.network.ScienceLiteratureClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiVaultLogicTest {

  @Test
  fun authorizedEndpointUrlAllowsOnlyNihPubMedAndArxivHttps() {
    assertTrue(
      ScienceLiteratureClient.isAuthorizedEndpointUrl(
        "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&term=haleu"
      )
    )
    assertTrue(
      ScienceLiteratureClient.isAuthorizedEndpointUrl(
        "https://export.arxiv.org/api/query?search_query=all:kalman"
      )
    )
    // Reject non-NIH/non-arXiv and insecure http URLs
    assertFalse(ScienceLiteratureClient.isAuthorizedEndpointUrl("https://en.wikipedia.org/wiki/Uranium"))
    assertFalse(ScienceLiteratureClient.isAuthorizedEndpointUrl("http://export.arxiv.org/api/query"))
    assertFalse(ScienceLiteratureClient.isAuthorizedEndpointUrl("https://news.example.com/feed"))
  }

  @Test
  fun pubMedXmlParsersExtractPmidsAndStructuredArticles() {
    val searchXml = """
      <eSearchResult>
        <IdList>
          <Id>39012345</Id>
          <Id>39067890</Id>
        </IdList>
      </eSearchResult>
    """.trimIndent()
    assertEquals(listOf("39012345", "39067890"), ScienceLiteratureClient.parsePubMedEsearchXml(searchXml))

    val fetchXml = """
      <PubmedArticleSet>
        <PubmedArticle>
          <MedlineCitation>
            <PMID>39012345</PMID>
            <Article>
              <Journal>
                <Title>Critical Care Telemetry</Title>
                <JournalIssue><PubDate><Year>2026</Year></PubDate></JournalIssue>
              </Journal>
              <ArticleTitle>Charlson Comorbidity Stratification in ICU Admissions</ArticleTitle>
              <Abstract>
                <AbstractText>Reduced 30-day adverse escalation by 18.6% across multi-center cohorts.</AbstractText>
              </Abstract>
              <AuthorList>
                <Author><LastName>Fernandez</LastName></Author>
                <Author><LastName>Lee</LastName></Author>
              </AuthorList>
            </Article>
          </MedlineCitation>
        </PubmedArticle>
      </PubmedArticleSet>
    """.trimIndent()

    val parsed = ScienceLiteratureClient.parsePubMedEfetchXml(fetchXml)
    assertEquals(1, parsed.size)
    val article = parsed.first()
    assertEquals(LiteratureSource.NIH_PUBMED, article.source)
    assertEquals("PMID:39012345", article.identifier)
    assertEquals("https://pubmed.ncbi.nlm.nih.gov/39012345/", article.canonicalUrl)
    assertTrue(article.abstractText.contains("18.6%"))
    assertTrue(ScienceLiteratureClient.isAuthorizedScienceArticle(article))
  }

  @Test
  fun arxivAtomParserExtractsMetadataAndEnforcesAuthorizedValidation() {
    val atomXml = """
      <feed xmlns="http://www.w3.org/2005/Atom" xmlns:arxiv="http://arxiv.org/schemas/atom">
        <entry>
          <id>http://arxiv.org/abs/2601.04421v1</id>
          <published>2026-01-12T00:00:00Z</published>
          <title>Adaptive Kalman Covariance Shrinkage in Yield Regimes</title>
          <summary>Reduces tail drawdown by 310 bps during sovereign curve shifts.</summary>
          <author><name>A. Quantitative</name></author>
          <arxiv:primary_category term="q-fin.PM"/>
        </entry>
      </feed>
    """.trimIndent()

    val parsed = ScienceLiteratureClient.parseArxivAtomXml(atomXml)
    assertEquals(1, parsed.size)
    val article = parsed.first()
    assertEquals(LiteratureSource.ARXIV, article.source)
    assertEquals("arXiv:2601.04421v1", article.identifier)
    assertEquals("https://arxiv.org/abs/2601.04421v1", article.canonicalUrl)
    assertEquals("q-fin.PM", article.venueOrCategory)
    assertTrue(ScienceLiteratureClient.isAuthorizedScienceArticle(article))

    // Forged article with non-arXiv URL must fail validation
    val forged = ScienceArticle(
      source = LiteratureSource.ARXIV,
      identifier = "arXiv:0000.0000",
      canonicalUrl = "https://untrusted-blog.org/paper",
      title = "Forged",
      authorsSummary = "Unknown",
      venueOrCategory = "blog",
      publishedDate = "2026",
      abstractText = "Unverified.",
    )
    assertFalse(ScienceLiteratureClient.isAuthorizedScienceArticle(forged))
  }

  @Test
  fun geminiJsonParsersAndVaultRiskGuardEnforceSchemaAndPerAcctCaps() {
    val sciJson = """
      {
        "title": "[PMID:39012345] ICU Charlson Stratification",
        "domainCategory": "CLINICAL_TRIAGE",
        "assimilatedSummary": "PMID:39012345 demonstrates 18.6% lower ICU escalation.",
        "keyFindings": ["-18.6% escalation risk"],
        "mappedSymbols": ["ADR", "TIPS"],
        "signalBias": "BULLISH",
        "confidenceScore": 88,
        "recommendedVaultAcct": "vault-a-tips.acct"
      }
    """.trimIndent()

    val draft = GeminiVaultAiService.parseScienceAssimilationJson(sciJson)
    assertEquals(ScienceDomain.CLINICAL_TRIAGE, draft.domainCategory)
    assertEquals(SignalBias.BULLISH, draft.signalBias)
    assertEquals(88, draft.confidenceScore)
    assertEquals("vault-a-tips.acct", draft.recommendedVaultAcct)

    val acct = VaultAutoAccount(
      id = "acct_a",
      accountCode = "vault-a-tips.acct",
      vaultLabel = "TIPS Anchor",
      baseCapitalUsd = 100_000.0,
      riskTier = VaultRiskTier.CONSERVATIVE.name, // maxSingleOrderPct = 12% -> $12,000
      maxOrderNotionalUsd = 20_000.0,
      stopDrawdownPct = 4.0,
      autoTradeEnabled = true,
      scienceFocus = "Sovereign TIPS",
    )

    val withinCapJson = """
      {
        "action": "BUY",
        "symbol": "TIPS",
        "quantity": 100,
        "referencePrice": 105.0,
        "rationale": "Grounded in PMID:39012345 within 12% cap",
        "scienceCitation": "PMID:39012345"
      }
    """.trimIndent()
    val okProposal = GeminiVaultAiService.parseAutoTradeProposalJson(withinCapJson, acct, "gemini-4-hydrogen")
    assertTrue(okProposal.riskCheckPassed)
    assertEquals(10_500.0, okProposal.notionalUsd, 0.01)

    val overCapEval = VaultRiskGuard.validateProposalRisk(
      account = acct,
      action = AutoTradeAction.BUY,
      quantity = 200.0,
      referencePrice = 105.0, // $21,000 > $12,000 conservative cap
    )
    assertFalse(overCapEval.passed)
  }
}
