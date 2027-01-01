package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.CounterpartyManifestCatalog
import com.example.core.protocol.ChainVerificationReport
import com.example.core.protocol.CusipAndQuantEngine
import com.example.core.protocol.DyreoAllocationSummary
import com.example.core.protocol.MortarPriorityResult
import com.example.core.protocol.ParliamentContact
import com.example.core.protocol.ProtocolBlock
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.StatusPill
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusIndigo
import com.example.ui.theme.StatusIndigoContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import java.util.Locale

internal fun LazyListScope.osipDyreoMortarTabContent(
  dyreoAllocation: DyreoAllocationSummary,
  mortarResult: MortarPriorityResult,
  blocks: List<ProtocolBlock>,
  chainReport: ChainVerificationReport?,
  isBusy: Boolean,
  onUpdateDyreo: (corpusUsd: Double, housingPct: Double) -> Unit,
  onSealDyreoBlock: () -> Unit,
  onEvaluateMortar: (charlson: Int, age: Int, adi: Int, uninsured: Boolean, daysWaiting: Int) -> Unit,
  onVerifyChain: () -> Unit,
) {
  item {
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("OSI-P Knowledge Graph & Protocol Topology", style = MaterialTheme.typography.titleMedium)
        Text(
          "141 structural entities · 228 verifiable directed edges bridging USEC CUSIPs, DYREO sub-accounts (A–D), MORTAR O(n log m) triage, and R1–R9 Merkle nodes.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Image(
          painter = painterResource(id = R.drawable.img_adr_knowledge_graph),
          contentDescription = stringResource(R.string.cd_knowledge_graph),
          contentScale = ContentScale.FillWidth,
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp)),
        )
      }
    }
  }

  item {
    DyreoAllocationCard(
      dyreo = dyreoAllocation,
      isBusy = isBusy,
      onUpdateDyreo = onUpdateDyreo,
      onSealDyreoBlock = onSealDyreoBlock,
    )
  }

  item {
    MortarTriageCard(
      mortar = mortarResult,
      onEvaluateMortar = onEvaluateMortar,
    )
  }

  item {
    Text("OSI-P Nine-Report Integrity Layer (R1–R9)", style = MaterialTheme.typography.titleMedium)
  }

  item {
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CusipAndQuantEngine.osipNineReports.forEachIndexed { idx, rep ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            StatusPill(rep.code, StatusIndigoContainer, StatusIndigo)
            Column(modifier = Modifier.weight(1f)) {
              Text(rep.title, style = MaterialTheme.typography.labelLarge)
              Text(rep.function, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
          if (idx < CusipAndQuantEngine.osipNineReports.lastIndex) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          }
        }
      }
    }
  }

  item {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Immutable SHA-256 Protocol Vault (${blocks.size})", style = MaterialTheme.typography.titleMedium)
      Button(
        onClick = onVerifyChain,
        modifier = Modifier.testTag("verify_sha256_chain_button"),
      ) {
        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("Verify Chain")
      }
    }
  }

  chainReport?.let { rep ->
    item {
      Surface(
        color = if (rep.chainIntact) StatusGreenContainer else StatusRedContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            if (rep.chainIntact) "CRYPTOGRAPHIC CHAIN INTACT (${rep.totalBlocks} BLOCKS)" else "CHAIN ANOMALY AT BLOCK #${rep.brokenBlockIndex}",
            style = MaterialTheme.typography.labelMedium,
            color = if (rep.chainIntact) StatusGreen else StatusRed,
          )
          Text(rep.details, style = MaterialTheme.typography.bodySmall)
          Text(
            "Head: ${rep.headHash}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
          )
        }
      }
    }
  }

  if (blocks.isEmpty()) {
    item {
      EmptyStateCard(
        icon = Icons.Outlined.Security,
        title = "No protocol vault blocks sealed",
        body = "Seal a wire envelope, 31-algorithm digest, or DYREO rebalance snapshot to anchor an append-only SHA-256 hash chain in Firestore.",
      )
    }
  } else {
    items(blocks.sortedByDescending { it.blockIndex }, key = { it.id }) { block ->
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              "Block #${block.blockIndex} · ${block.instrumentSymbol} · ${block.eventType}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            StatusPill(block.parsedStandard.label, StatusIndigoContainer, StatusIndigo)
          }
          Text(block.summary, style = MaterialTheme.typography.bodySmall)
          Text(
            "Prev: ${block.prevHash.take(16)}… | Hash: ${block.blockHash.take(16)}…",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

@Composable
private fun DyreoAllocationCard(
  dyreo: DyreoAllocationSummary,
  isBusy: Boolean,
  onUpdateDyreo: (corpusUsd: Double, housingPct: Double) -> Unit,
  onSealDyreoBlock: () -> Unit,
) {
  var sliderHousing by remember { mutableFloatStateOf(45f) }
  val primaryCol = MaterialTheme.colorScheme.primary
  val secondaryCol = StatusGreen
  val tertiaryCol = StatusIndigo
  val quaternaryCol = StatusAmber
  val swatchColors = listOf(primaryCol, secondaryCol, tertiaryCol, quaternaryCol)

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Algorithm P-2 · DYREO 4-Account Waterfall", style = MaterialTheme.typography.titleMedium)
      Text(
        "Revised Trust Allocation: Industrial Microgrid PPAs, Municipal Rowhome NOI, Sovereign TIPS, and Perpetual Reserve.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      StatusPill(dyreo.housingWeightBand, StatusGreenContainer, StatusGreen)

      // Proportional bar chart drawn cleanly with Compose Canvas
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(22.dp)
          .clip(RoundedCornerShape(8.dp)),
      ) {
        var offsetX = 0f
        dyreo.tranches.forEachIndexed { idx, tranche ->
          val segWidth = (tranche.weightPct.toFloat() / 100f) * size.width
          drawRect(
            color = swatchColors[idx % swatchColors.size],
            topLeft = Offset(offsetX, 0f),
            size = Size(segWidth, size.height),
          )
          offsetX += segWidth
        }
      }

      Text("Municipal Rowhome Housing Weight: ${String.format(Locale.US, "%.1f", sliderHousing)}%", style = MaterialTheme.typography.labelMedium)
      Slider(
        value = sliderHousing,
        onValueChange = {
          sliderHousing = it
          onUpdateDyreo(dyreo.corpusUsd, it.toDouble())
        },
        valueRange = 40f..50f,
      )

      dyreo.tranches.forEach { t ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "Sub-Acct ${t.code}: ${t.title}",
              style = MaterialTheme.typography.labelLarge,
            )
            Text(
              "${t.statutoryAnchor} · Yield ${CusipAndQuantEngine.fmtPct(t.expectedYieldPct, 2)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            "${CusipAndQuantEngine.fmtPct(t.weightPct, 1)}\n${CusipAndQuantEngine.fmtUsd(t.allocatedUsd)}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
          )
        }
      }

      Text(
        "P-3 Reference: ${dyreo.p3MarylandClaimRef} · Net Annual NOI ${CusipAndQuantEngine.fmtUsd(dyreo.netAnnualIncomeUsd)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
      )

      Button(
        onClick = onSealDyreoBlock,
        enabled = !isBusy,
        modifier = Modifier.testTag("seal_dyreo_block_button"),
      ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("Seal DYREO State to Vault")
      }
    }
  }
}

@Composable
private fun MortarTriageCard(
  mortar: MortarPriorityResult,
  onEvaluateMortar: (charlson: Int, age: Int, adi: Int, uninsured: Boolean, daysWaiting: Int) -> Unit,
) {
  var charlson by remember { mutableStateOf("8") }
  var age by remember { mutableStateOf("62") }
  var adi by remember { mutableStateOf("84") }
  var daysWaiting by remember { mutableStateOf("240") }
  var uninsured by remember { mutableStateOf(true) }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("MORTAR O(n log m) Disability Triage Engine", style = MaterialTheme.typography.titleMedium)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = charlson,
          onValueChange = { charlson = it },
          label = { Text("Charlson") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = age,
          onValueChange = { age = it },
          label = { Text("Age") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(0.8f),
        )
        OutlinedTextField(
          value = adi,
          onValueChange = { adi = it },
          label = { Text("ADI (1-100)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = daysWaiting,
          onValueChange = { daysWaiting = it },
          label = { Text("Wait Days") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(checked = uninsured, onCheckedChange = { uninsured = it })
          Text("Uninsured / Hardship", style = MaterialTheme.typography.bodySmall)
        }
        Button(
          onClick = {
            onEvaluateMortar(
              charlson.toIntOrNull() ?: 6,
              age.toIntOrNull() ?: 58,
              adi.toIntOrNull() ?: 75,
              uninsured,
              daysWaiting.toIntOrNull() ?: 180,
            )
          },
          modifier = Modifier.testTag("evaluate_mortar_button"),
        ) {
          Text("Score Claimant")
        }
      }

      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              "Priority Score P(c): ${CusipAndQuantEngine.fmtNum(mortar.priorityScore, 2)}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            StatusPill(
              label = mortar.tierLabel,
              containerColor = if (mortar.antiStarvationTriggered) StatusRedContainer else StatusAmberContainer,
              contentColor = if (mortar.antiStarvationTriggered) StatusRed else StatusAmber,
            )
          }
          Text(
            "Rm=${CusipAndQuantEngine.fmtNum(mortar.medicalMortalityRiskRm, 3)} · Rv=${CusipAndQuantEngine.fmtNum(mortar.socioeconomicVulnerabilityRv, 3)} · WaitPenalty=${CusipAndQuantEngine.fmtNum(mortar.waitPenalty, 2)}",
            style = MaterialTheme.typography.bodySmall,
          )
          Text(
            "LSH Cluster: ${mortar.lshClusterBucket}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

internal fun LazyListScope.counterpartiesAndParliamentTabContent(
  parliamentContacts: List<ParliamentContact>,
  isFetchingParliament: Boolean,
  onSearchParliament: (query: String, houseFilter: Int?) -> Unit,
  onExportCsv: () -> Unit,
) {
  item {
    ParliamentHubHeaderCard(
      isFetching = isFetchingParliament,
      onSearchParliament = onSearchParliament,
    )
  }

  items(parliamentContacts, key = { it.id }) { contact ->
    ParliamentContactCard(contact = contact)
  }

  item {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        "Verified 13F / Court / Custody Manifest (${CounterpartyManifestCatalog.sec13fCounterparties.size})",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.weight(1f),
      )
      OutlinedButton(onClick = onExportCsv, modifier = Modifier.testTag("export_13f_csv_button")) {
        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("CSV")
      }
    }
  }

  items(CounterpartyManifestCatalog.sec13fCounterparties, key = { it.id }) { cp ->
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            cp.entityName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
          StatusPill(cp.filingNumber, StatusIndigoContainer, StatusIndigo)
        }
        Text("${cp.category} · ${cp.individualName} (${cp.titleRole})", style = MaterialTheme.typography.bodySmall)
        val contactLine = listOf(cp.email, cp.phone, cp.address).filter { it.isNotBlank() }.joinToString(" · ")
        if (contactLine.isNotBlank()) {
          Text(contactLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}

@Composable
private fun ParliamentHubHeaderCard(
  isFetching: Boolean,
  onSearchParliament: (query: String, houseFilter: Int?) -> Unit,
) {
  var query by remember { mutableStateOf("") }
  var houseFilter by remember { mutableStateOf<Int?>(null) }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("UK Parliament Live API Hub", style = MaterialTheme.typography.titleMedium)
      }
      Text(
        "Queries live official https://members-api.parliament.uk/api/ endpoints (Open Parliament Licence, no API key required) alongside verified Houses/Committees baselines.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          label = { Text("MP name, Peer, or UK Constituency") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("parliament_query_input"),
        )
        Button(
          onClick = { onSearchParliament(query, houseFilter) },
          enabled = !isFetching,
          modifier = Modifier.testTag("parliament_lookup_button"),
        ) {
          Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text(if (isFetching) "Sync…" else "Fetch")
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(null to "All Houses", 1 to "Commons", 2 to "Lords").forEach { (id, label) ->
          FilterChip(
            selected = houseFilter == id,
            onClick = { houseFilter = id },
            label = { Text(label) },
          )
        }
      }
    }
  }
}

@Composable
private fun ParliamentContactCard(contact: ParliamentContact) {
  val uriHandler = LocalUriHandler.current
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(contact.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text(
            "${contact.house} · ${contact.party} · ${contact.seat}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(contact.source, StatusGreenContainer, StatusGreen)
      }
      val details = listOf(contact.email, contact.phone, contact.address).filter { it.isNotBlank() }.joinToString(" · ")
      if (details.isNotBlank()) {
        Text(details, style = MaterialTheme.typography.labelSmall)
      }
      if (contact.profileUrl.startsWith("https://")) {
        OutlinedButton(onClick = { runCatching { uriHandler.openUri(contact.profileUrl) } }) {
          Icon(Icons.Outlined.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Open Official Profile")
        }
      }
    }
  }
}
