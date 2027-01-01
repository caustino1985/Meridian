package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.AiStreamState
import com.example.core.data.AutoTradeProposalResult
import com.example.core.data.FinancialInstrument
import com.example.core.data.ScienceAssimilationRecord
import com.example.core.data.ScienceDomain
import com.example.core.data.ScienceDossierCatalog
import com.example.core.data.UiState
import com.example.core.data.VaultAutoAccount
import com.example.core.data.VaultRiskTier
import com.example.core.data.VaultTrancheCode
import com.example.core.network.LiteratureSearchScope
import com.example.core.network.ScienceArticle
import com.example.core.protocol.ProtocolBlock
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.MetricCard
import com.example.ui.AutonomousRunStatus
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusIndigo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiVaultScreen(
  scienceAssimilationsState: UiState<List<ScienceAssimilationRecord>>,
  vaultAccountsState: UiState<List<VaultAutoAccount>>,
  instrumentsState: UiState<List<FinancialInstrument>>,
  protocolBlocksState: UiState<List<ProtocolBlock>>,
  literatureResultsState: UiState<List<ScienceArticle>>,
  isSearchingLiterature: Boolean,
  scienceAiState: AiStreamState<ScienceAssimilationRecord>,
  autoTradeAiState: AiStreamState<AutoTradeProposalResult>,
  copilotHistory: List<Pair<String, String>>,
  copilotAiState: AiStreamState<String>,
  autonomousStatus: AutonomousRunStatus,
  isBusy: Boolean,
  onNavigateBack: () -> Unit,
  onEnsureDefaultAccounts: (List<VaultAutoAccount>) -> Unit,
  onToggleContinuousAuto: (Boolean) -> Unit,
  onRunAutonomousCycle: () -> Unit,
  onSearchLiterature: (String, LiteratureSearchScope) -> Unit,
  onAssimilateArticle: (ScienceArticle, ScienceDomain) -> Unit,
  onDeleteAssimilation: (String) -> Unit,
  onCreateVaultAccount: (String, String, VaultTrancheCode, Double, VaultRiskTier, Double, Double, String) -> Unit,
  onToggleAutoTrade: (VaultAutoAccount, Boolean) -> Unit,
  onEvaluateAccount: (VaultAutoAccount) -> Unit,
  onStageTicket: (VaultAutoAccount) -> Unit,
  onDeleteVaultAccount: (String) -> Unit,
  onAskCopilot: (String) -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var showCreateAccountDialog by remember { mutableStateOf(false) }

  var litQuery by remember { mutableStateOf("uranium enrichment cascade thermal") }
  var litScope by remember { mutableStateOf(LiteratureSearchScope.BOTH) }
  var domainHint by remember { mutableStateOf(ScienceDomain.NUCLEAR_ENERGY) }
  var copilotPrompt by remember { mutableStateOf("") }

  val accounts = (vaultAccountsState as? UiState.Success)?.data.orEmpty()
  val briefs = (scienceAssimilationsState as? UiState.Success)?.data.orEmpty()
  val litArticles = (literatureResultsState as? UiState.Success)?.data.orEmpty()

  LaunchedEffect(vaultAccountsState) {
    if (vaultAccountsState is UiState.Success) {
      onEnsureDefaultAccounts(vaultAccountsState.data)
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Science & .acct AI Engine") },
      navigationIcon = {
        IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("gemini_vault_back_button")) {
          Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
        }
      },
    )

    Box(modifier = Modifier.fillMaxSize()) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 840.dp)
          .align(Alignment.TopCenter),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          AutonomousPipelineBanner(
            status = autonomousStatus,
            onToggleContinuous = onToggleContinuousAuto,
            onRunCycleNow = onRunAutonomousCycle,
          )
        }

        item {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
              label = "ACTIVE .ACCT VAULTS",
              value = "${accounts.count { it.autoTradeEnabled }}/${accounts.size}",
              subtitle = "Risk-bounded AI mandates",
              icon = Icons.Outlined.AutoAwesome,
              accentColor = StatusGreen,
              modifier = Modifier.weight(1f),
            )
            MetricCard(
              label = "NIH / ARXIV BRIEFS",
              value = briefs.size.toString(),
              subtitle = "Source-locked citations",
              icon = Icons.Outlined.Science,
              accentColor = StatusIndigo,
              modifier = Modifier.weight(1f),
            )
          }
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(
              ".acct Auto-Trading (${accounts.size})",
              "NIH PubMed & arXiv (${briefs.size})",
              "Autonomous Log & Copilot",
            ).forEachIndexed { idx, label ->
              FilterChip(
                selected = selectedTab == idx,
                onClick = { selectedTab = idx },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("ai_vault_tab_$idx"),
              )
            }
          }
        }

        when (selectedTab) {
          0 -> {
            item {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Per-Vault .acct Auto-Trade Policies", style = MaterialTheme.typography.titleMedium)
                Button(
                  onClick = { showCreateAccountDialog = true },
                  enabled = !isBusy,
                  modifier = Modifier.testTag("open_create_acct_button"),
                ) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.size(4.dp))
                  Text("New .acct")
                }
              }
            }
            item {
              AiStreamStatusCard(
                title = "Gemini Per-Vault Evaluation Stream",
                state = autoTradeAiState,
              )
            }
            if (vaultAccountsState is UiState.Error) {
              item { ErrorBannerCard(vaultAccountsState.message) }
            }
            if (accounts.isEmpty()) {
              item {
                EmptyStateCard(
                  icon = Icons.Outlined.AutoAwesome,
                  title = "Initializing .acct Vault Policies",
                  body = "Default DYREO tranches (vault-a-tips.acct through vault-d-reserve.acct) are provisioned automatically.",
                )
              }
            } else {
              items(accounts, key = { it.id }) { acct ->
                VaultAutoAccountCard(
                  account = acct,
                  isBusy = isBusy || autonomousStatus.isRunning,
                  onToggleEnabled = { enabled -> onToggleAutoTrade(acct, enabled) },
                  onEvaluateWithGemini = { onEvaluateAccount(acct) },
                  onStageTicket = { onStageTicket(acct) },
                  onDelete = { onDeleteVaultAccount(acct.id) },
                )
              }
            }
          }

          1 -> {
            item {
              Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text(
                    "NIH PubMed & arXiv Source-Locked Retrieval",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    "Knowledge is fetched live exclusively from eutils.ncbi.nlm.nih.gov and export.arxiv.org over TLS 1.3.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    LiteratureSearchScope.entries.forEach { scope ->
                      FilterChip(
                        selected = litScope == scope,
                        onClick = { litScope = scope },
                        label = { Text(scope.label) },
                      )
                    }
                  }
                  Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    ScienceDossierCatalog.queryPresets.forEach { preset ->
                      OutlinedButton(
                        onClick = {
                          litQuery = preset.searchQuery
                          domainHint = preset.domain
                          onSearchLiterature(preset.searchQuery, litScope)
                        },
                      ) {
                        Text(preset.label, maxLines = 1)
                      }
                    }
                  }
                  OutlinedTextField(
                    value = litQuery,
                    onValueChange = { litQuery = it },
                    label = { Text("NIH PubMed / arXiv Search Query") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("literature_query_input"),
                  )
                  Button(
                    onClick = { onSearchLiterature(litQuery, litScope) },
                    enabled = !isSearchingLiterature && litQuery.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("search_literature_button"),
                  ) {
                    Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (isSearchingLiterature) "Fetching NIH PubMed / arXiv…" else "Fetch Verified Papers")
                  }
                }
              }
            }

            item {
              AiStreamStatusCard(
                title = "Gemini Knowledge Assimilation Stream",
                state = scienceAiState,
              )
            }

            if (literatureResultsState is UiState.Error) {
              item { ErrorBannerCard(literatureResultsState.message) }
            }

            if (litArticles.isNotEmpty()) {
              item {
                Text("Fetched Verified Papers (${litArticles.size})", style = MaterialTheme.typography.titleMedium)
              }
              items(litArticles, key = { it.identifier }) { article ->
                ScienceArticleSearchResultCard(
                  article = article,
                  isBusy = isBusy || autonomousStatus.isRunning,
                  onAssimilate = { onAssimilateArticle(article, domainHint) },
                )
              }
            }

            item {
              Text("Assimilated Knowledge Vault (${briefs.size})", style = MaterialTheme.typography.titleMedium)
            }
            if (scienceAssimilationsState is UiState.Error) {
              item { ErrorBannerCard(scienceAssimilationsState.message) }
            }
            if (briefs.isEmpty()) {
              item {
                EmptyStateCard(
                  icon = Icons.Outlined.Science,
                  title = "No NIH PubMed / arXiv briefs assimilated yet",
                  body = "Tap 'Fetch Verified Papers' or 'Run Full Autonomous Cycle' above to assimilate live literature with Gemini.",
                )
              }
            } else {
              items(briefs, key = { it.id }) { rec ->
                ScienceAssimilationCard(
                  record = rec,
                  isBusy = isBusy,
                  onDelete = { onDeleteAssimilation(rec.id) },
                )
              }
            }
          }

          else -> {
            item {
              Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    "Autonomous Pipeline Execution Telemetry",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  if (autonomousStatus.cycleLogs.isEmpty()) {
                    Text(
                      "No autonomous steps logged yet. Tap 'Run Full Autonomous Cycle' or enable Auto-Loop above.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  } else {
                    autonomousStatus.cycleLogs.forEach { logLine ->
                      Text(logLine, style = MaterialTheme.typography.labelSmall)
                    }
                  }
                }
              }
            }

            item {
              Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Gemini Science & .acct Analyst Copilot", style = MaterialTheme.typography.titleSmall)
                  }
                  OutlinedTextField(
                    value = copilotPrompt,
                    onValueChange = { copilotPrompt = it },
                    label = { Text("Ask about NIH PubMed/arXiv findings or .acct exposure") },
                    modifier = Modifier.fillMaxWidth().testTag("copilot_query_input"),
                  )
                  Button(
                    onClick = {
                      val q = copilotPrompt
                      copilotPrompt = ""
                      onAskCopilot(q)
                    },
                    enabled = copilotPrompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("copilot_send_button"),
                  ) {
                    Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Query Gemini Analyst")
                  }
                  AiStreamStatusCard(title = "Copilot Live Stream", state = copilotAiState)
                }
              }
            }

            items(copilotHistory.reversed()) { (role, text) ->
              Surface(
                color = if (role == "user") {
                  MaterialTheme.colorScheme.secondaryContainer
                } else {
                  MaterialTheme.colorScheme.surfaceContainerLow
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    if (role == "user") "YOU" else "GEMINI ANALYST",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(text, style = MaterialTheme.typography.bodySmall)
                }
              }
            }
          }
        }

        item { Spacer(Modifier.height(16.dp)) }
      }
    }
  }

  if (showCreateAccountDialog) {
    CreateVaultAccountDialog(
      onDismiss = { showCreateAccountDialog = false },
      onCreate = { code, label, tranche, cap, risk, maxOrd, stopDd, focus ->
        onCreateVaultAccount(code, label, tranche, cap, risk, maxOrd, stopDd, focus)
        showCreateAccountDialog = false
      },
    )
  }
}

@Composable
private fun <T> AiStreamStatusCard(
  title: String,
  state: AiStreamState<T>,
) {
  when (state) {
    AiStreamState.Idle -> Unit
    AiStreamState.Loading -> {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("$title · Connecting to Gemini…", style = MaterialTheme.typography.labelMedium)
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
      }
    }
    is AiStreamState.Streaming -> {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("$title · Streaming…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          Text(state.partialText.take(600), style = MaterialTheme.typography.bodySmall)
        }
      }
    }
    is AiStreamState.Error -> ErrorBannerCard(message = state.message)
    is AiStreamState.Success -> {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, StatusGreen.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          "$title · Completed via ${state.modelUsed}",
          style = MaterialTheme.typography.labelMedium,
          color = StatusGreen,
          modifier = Modifier.padding(12.dp),
        )
      }
    }
  }
}
