package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.core.auth.EnterpriseRole
import com.example.core.data.AssetClass
import com.example.core.data.FinancialInstrument
import com.example.core.data.InstrumentLifecycle
import com.example.core.data.OrderTicket
import com.example.core.data.SettlementCycle
import com.example.core.data.TicketOrderType
import com.example.core.data.TicketSide
import com.example.core.data.TicketStatus
import com.example.core.data.UiState
import com.example.core.data.VenueConnection
import com.example.core.data.VenueEnvironment
import com.example.core.data.VenueProtocol
import com.example.core.data.VenueStatus
import com.example.core.ui.EmptyStateCard
import com.example.core.ui.ErrorBannerCard
import com.example.core.ui.MetricCard
import com.example.core.ui.StatusPill
import com.example.core.ui.formatTimestampShort
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusIndigo
import com.example.ui.theme.StatusIndigoContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import java.util.Locale

@Composable
fun OrchestrationScreen(
  currentUserId: String,
  activeRole: EnterpriseRole,
  instrumentsState: UiState<List<FinancialInstrument>>,
  orderTicketsState: UiState<List<OrderTicket>>,
  venueConnectionsState: UiState<List<VenueConnection>>,
  isBusy: Boolean,
  onRegisterInstrument: (
    symbol: String, name: String, assetClass: AssetClass, identifier: String,
    venueCode: String, currency: String, settlementCycle: SettlementCycle,
    custodianLabel: String, notionalLimit: Double, initialStatus: InstrumentLifecycle,
    minRole: EnterpriseRole, notes: String,
  ) -> Unit,
  onTransitionInstrument: (FinancialInstrument, InstrumentLifecycle) -> Unit,
  onDeleteInstrument: (FinancialInstrument) -> Unit,
  onSubmitTicket: (
    instrument: FinancialInstrument, side: TicketSide, orderType: TicketOrderType,
    quantity: Double, referencePrice: Double, counterparty: String,
    settlementDate: String, rationale: String,
  ) -> Unit,
  onCancelTicket: (OrderTicket) -> Unit,
  onDecideTicket: (OrderTicket, Boolean, String) -> Unit,
  onMarkTicketRouted: (OrderTicket, String, String) -> Unit,
  onRegisterVenue: (
    name: String, protocol: VenueProtocol, environment: VenueEnvironment,
    endpointUrl: String, secretKeyAlias: String, status: VenueStatus, notes: String,
  ) -> Unit,
  onDeleteVenue: (VenueConnection) -> Unit,
  onNavigateProtocol: () -> Unit,
  onNavigateAiVault: () -> Unit,
) {
  val isAdmin = activeRole == EnterpriseRole.ADMIN
  var selectedTab by remember { mutableIntStateOf(0) }
  var showRegisterInstrument by remember { mutableStateOf(false) }
  var showNewTicket by remember { mutableStateOf(false) }
  var showRegisterVenue by remember { mutableStateOf(false) }
  var pendingTicketAction by remember { mutableStateOf<Pair<OrderTicket, String>?>(null) }

  val instruments = (instrumentsState as? UiState.Success)?.data.orEmpty()
  val tickets = (orderTicketsState as? UiState.Success)?.data.orEmpty()
  val venues = (venueConnectionsState as? UiState.Success)?.data.orEmpty()

  val activeCount = instruments.count { it.parsedLifecycle == InstrumentLifecycle.ACTIVE }
  val pendingCount = tickets.count { it.parsedStatus == TicketStatus.PENDING_APPROVAL }
  val routedCount = tickets.count { it.parsedStatus == TicketStatus.ROUTED_EXTERNALLY }

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Governance Architecture Banner
      item {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer,
          shape = MaterialTheme.shapes.medium,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Outlined.GppGood, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "ENTERPRISE INSTRUMENT ORCHESTRATION",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                "Live RBAC-enforced instrument registry, maker-checker order tickets, and secret-free gateway metadata. Settlement executes strictly through your external clearing backend.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = onNavigateProtocol,
                  modifier = Modifier.testTag("orch_open_protocol_hub_button"),
                ) {
                  Icon(Icons.Outlined.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.size(4.dp))
                  Text("Protocol Hub", maxLines = 1)
                }
                Button(
                  onClick = onNavigateAiVault,
                  modifier = Modifier.testTag("orch_open_ai_vault_button"),
                ) {
                  Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.size(4.dp))
                  Text("AI .acct Engine", maxLines = 1)
                }
              }
            }
          }
        }
      }

      // Real-time KPI Metrics
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
              label = "ACTIVE INSTRUMENTS",
              value = activeCount.toString(),
              subtitle = "${instruments.size} registered",
              icon = Icons.Outlined.AccountBalance,
              accentColor = MaterialTheme.colorScheme.primary,
              modifier = Modifier.weight(1f),
            )
            MetricCard(
              label = "PENDING CHECKER",
              value = pendingCount.toString(),
              subtitle = "$routedCount routed externally",
              icon = Icons.Outlined.ReceiptLong,
              accentColor = if (pendingCount > 0) StatusAmber else StatusGreen,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Tab Selector
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(
            "Instruments (${instruments.size})",
            "Tickets (${tickets.size})",
            "Gateways (${venues.size})",
          ).forEachIndexed { idx, label ->
            FilterChip(
              selected = selectedTab == idx,
              onClick = { selectedTab = idx },
              label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.testTag("orch_tab_$idx"),
            )
          }
        }
      }

      // Active Tab Content
      when (selectedTab) {
        0 -> {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Instrument Master Registry", style = MaterialTheme.typography.titleMedium)
              Button(
                onClick = { showRegisterInstrument = true },
                enabled = !isBusy,
                modifier = Modifier.testTag("open_register_instrument_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Register")
              }
            }
          }
          if (instrumentsState is UiState.Error) {
            item { ErrorBannerCard(instrumentsState.message) }
          }
          if (instruments.isEmpty()) {
            item {
              EmptyStateCard(
                icon = Icons.Outlined.AccountBalance,
                title = "No instruments registered",
                body = "Register real enterprise instruments (such as ADR, ADX, equities, fixed income, FX, or credit facilities) with settlement cycle, venue, and notional limits.",
              )
            }
          } else {
            items(instruments, key = { it.id }) { inst ->
              InstrumentCard(
                instrument = inst,
                isOwner = inst.ownerId == currentUserId,
                isAdmin = isAdmin,
                isBusy = isBusy,
                onTransition = { next -> onTransitionInstrument(inst, next) },
                onDelete = { onDeleteInstrument(inst) },
              )
            }
          }
        }

        1 -> {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Maker-Checker Order Tickets", style = MaterialTheme.typography.titleMedium)
              Button(
                onClick = { showNewTicket = true },
                enabled = !isBusy && instruments.isNotEmpty(),
                modifier = Modifier.testTag("open_new_ticket_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("New Ticket")
              }
            }
          }
          if (orderTicketsState is UiState.Error) {
            item { ErrorBannerCard(orderTicketsState.message) }
          }
          if (tickets.isEmpty()) {
            item {
              EmptyStateCard(
                icon = Icons.Outlined.ReceiptLong,
                title = "No order tickets submitted",
                body = if (instruments.isEmpty()) {
                  "Register a financial instrument first, then submit order-intent tickets for maker-checker approval and external venue routing."
                } else {
                  "Submit an order-intent ticket to route through approval governance and record external clearing confirmation IDs."
                },
              )
            }
          } else {
            items(tickets, key = { it.id }) { ticket ->
              OrderTicketCard(
                ticket = ticket,
                isOwner = ticket.ownerId == currentUserId,
                isAdmin = isAdmin,
                isBusy = isBusy,
                onCancel = { onCancelTicket(ticket) },
                onApprove = { pendingTicketAction = ticket to "APPROVE" },
                onReject = { pendingTicketAction = ticket to "REJECT" },
                onRoute = { pendingTicketAction = ticket to "ROUTE" },
              )
            }
          }
        }

        else -> {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("External Venue Gateways", style = MaterialTheme.typography.titleMedium)
              Button(
                onClick = { showRegisterVenue = true },
                enabled = !isBusy,
                modifier = Modifier.testTag("open_register_venue_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Add Gateway")
              }
            }
          }
          if (venueConnectionsState is UiState.Error) {
            item { ErrorBannerCard(venueConnectionsState.message) }
          }
          if (venues.isEmpty()) {
            item {
              EmptyStateCard(
                icon = Icons.Outlined.Hub,
                title = "No venue gateways configured",
                body = "Record HTTPS REST, FIX 4.4/5.0, ISO 20022, or gRPC gateway endpoints and secret key alias references. Raw API keys are kept strictly server-side.",
              )
            }
          } else {
            items(venues, key = { it.id }) { venue ->
              VenueCard(
                venue = venue,
                canDelete = isAdmin || venue.ownerId == currentUserId,
                isBusy = isBusy,
                onDelete = { onDeleteVenue(venue) },
              )
            }
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showRegisterInstrument) {
    RegisterInstrumentDialog(
      isAdmin = isAdmin,
      onDismiss = { showRegisterInstrument = false },
      onSubmit = { symbol, name, ac, idCode, venue, ccy, cycle, custodian, limit, status, minRole, notes ->
        onRegisterInstrument(symbol, name, ac, idCode, venue, ccy, cycle, custodian, limit, status, minRole, notes)
        showRegisterInstrument = false
      },
    )
  }

  if (showNewTicket) {
    NewOrderTicketDialog(
      instruments = instruments,
      onDismiss = { showNewTicket = false },
      onSubmit = { inst, side, type, qty, price, cp, settleDate, rationale ->
        onSubmitTicket(inst, side, type, qty, price, cp, settleDate, rationale)
        showNewTicket = false
      },
    )
  }

  if (showRegisterVenue) {
    RegisterVenueDialog(
      onDismiss = { showRegisterVenue = false },
      onSubmit = { name, proto, env, url, alias, status, notes ->
        onRegisterVenue(name, proto, env, url, alias, status, notes)
        showRegisterVenue = false
      },
    )
  }

  pendingTicketAction?.let { (ticket, mode) ->
    TicketActionDialog(
      ticket = ticket,
      mode = mode,
      onDismiss = { pendingTicketAction = null },
      onConfirm = { primary, note ->
        when (mode) {
          "APPROVE" -> onDecideTicket(ticket, true, note)
          "REJECT" -> onDecideTicket(ticket, false, note)
          else -> onMarkTicketRouted(ticket, primary, note)
        }
        pendingTicketAction = null
      },
    )
  }
}

@Composable
private fun InstrumentCard(
  instrument: FinancialInstrument,
  isOwner: Boolean,
  isAdmin: Boolean,
  isBusy: Boolean,
  onTransition: (InstrumentLifecycle) -> Unit,
  onDelete: () -> Unit,
) {
  val statusColors = when (instrument.parsedLifecycle) {
    InstrumentLifecycle.ACTIVE -> StatusGreenContainer to StatusGreen
    InstrumentLifecycle.REVIEW -> StatusAmberContainer to StatusAmber
    InstrumentLifecycle.SUSPENDED -> StatusRedContainer to StatusRed
    InstrumentLifecycle.RETIRED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    InstrumentLifecycle.DRAFT -> StatusIndigoContainer to StatusIndigo
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            "${instrument.symbol} · ${instrument.name}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            "${instrument.parsedAssetClass.label} · ${instrument.venueCode} · ${instrument.parsedSettlementCycle.label} · ${instrument.currency}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(instrument.parsedLifecycle.label.uppercase(), statusColors.first, statusColors.second)
      }
      if (instrument.identifier.isNotBlank() || instrument.custodianLabel.isNotBlank()) {
        Text(
          listOfNotNull(
            instrument.identifier.takeIf { it.isNotBlank() }?.let { "ID: $it" },
            instrument.custodianLabel.takeIf { it.isNotBlank() }?.let { "Custodian: $it" },
            "Limit: ${String.format(Locale.US, "%,.0f", instrument.notionalLimit)} ${instrument.currency}",
          ).joinToString(" · "),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (instrument.notes.isNotBlank()) {
        Text(instrument.notes, style = MaterialTheme.typography.bodySmall)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isOwner && instrument.parsedLifecycle == InstrumentLifecycle.DRAFT) {
          OutlinedButton(onClick = { onTransition(InstrumentLifecycle.REVIEW) }, enabled = !isBusy) {
            Text("Submit Review")
          }
          IconButton(onClick = onDelete, enabled = !isBusy) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete draft instrument")
          }
        }
        if (isAdmin && instrument.parsedLifecycle != InstrumentLifecycle.ACTIVE && instrument.parsedLifecycle != InstrumentLifecycle.RETIRED) {
          Button(onClick = { onTransition(InstrumentLifecycle.ACTIVE) }, enabled = !isBusy) {
            Text("Activate")
          }
        }
        if (isAdmin && instrument.parsedLifecycle == InstrumentLifecycle.ACTIVE) {
          OutlinedButton(onClick = { onTransition(InstrumentLifecycle.SUSPENDED) }, enabled = !isBusy) {
            Text("Suspend")
          }
        }
      }
    }
  }
}

@Composable
private fun OrderTicketCard(
  ticket: OrderTicket,
  isOwner: Boolean,
  isAdmin: Boolean,
  isBusy: Boolean,
  onCancel: () -> Unit,
  onApprove: () -> Unit,
  onReject: () -> Unit,
  onRoute: () -> Unit,
) {
  val statusColors = when (ticket.parsedStatus) {
    TicketStatus.APPROVED -> StatusGreenContainer to StatusGreen
    TicketStatus.ROUTED_EXTERNALLY -> StatusIndigoContainer to StatusIndigo
    TicketStatus.PENDING_APPROVAL -> StatusAmberContainer to StatusAmber
    TicketStatus.REJECTED -> StatusRedContainer to StatusRed
    TicketStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            "${ticket.parsedSide.label} ${String.format(Locale.US, "%,.2f", ticket.quantity)} ${ticket.instrumentSymbol}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            "${ticket.parsedOrderType.label} @ ${String.format(Locale.US, "%,.2f", ticket.referencePrice)} · Notional ${String.format(Locale.US, "%,.2f", ticket.notionalValue)} ${ticket.currency}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(ticket.parsedStatus.label.uppercase(), statusColors.first, statusColors.second)
      }
      Text(
        "Venue ${ticket.venueCode} · Maker: ${ticket.ownerName} · ${formatTimestampShort(ticket.createdAt)}" +
          (if (ticket.settlementDate.isNotBlank()) " · Settle ${ticket.settlementDate}" else ""),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (!ticket.externalRefId.isNullOrBlank()) {
        Text(
          "External Ref: ${ticket.externalRefId}",
          style = MaterialTheme.typography.labelMedium,
          color = StatusIndigo,
        )
      }
      if (ticket.rationale.isNotBlank()) {
        Text(ticket.rationale, style = MaterialTheme.typography.bodySmall)
      }
      if (!ticket.reviewNote.isNullOrBlank()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
          "Checker (${ticket.reviewerName ?: "Admin"}): ${ticket.reviewNote}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isOwner && ticket.parsedStatus == TicketStatus.PENDING_APPROVAL) {
          OutlinedButton(onClick = onCancel, enabled = !isBusy) {
            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text("Cancel")
          }
        }
        if (isAdmin && ticket.parsedStatus == TicketStatus.PENDING_APPROVAL) {
          Button(onClick = onApprove, enabled = !isBusy, modifier = Modifier.testTag("approve_ticket_button")) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text("Approve")
          }
          OutlinedButton(onClick = onReject, enabled = !isBusy) { Text("Reject") }
        }
        if (isAdmin && ticket.parsedStatus == TicketStatus.APPROVED) {
          Button(onClick = onRoute, enabled = !isBusy, modifier = Modifier.testTag("route_ticket_button")) {
            Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text("Record External Ref")
          }
        }
      }
    }
  }
}

@Composable
private fun VenueCard(
  venue: VenueConnection,
  canDelete: Boolean,
  isBusy: Boolean,
  onDelete: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(venue.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text(
            "${venue.parsedProtocol.label} · ${venue.parsedEnvironment.label}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          StatusPill(
            label = venue.parsedStatus.label.uppercase(),
            containerColor = if (venue.parsedStatus == VenueStatus.CONFIGURED) StatusGreenContainer else StatusAmberContainer,
            contentColor = if (venue.parsedStatus == VenueStatus.CONFIGURED) StatusGreen else StatusAmber,
          )
          if (canDelete) {
            IconButton(onClick = onDelete, enabled = !isBusy) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove gateway")
            }
          }
        }
      }
      Text(venue.endpointUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
      Text(
        "Secret Alias: ${venue.secretKeyAlias}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (venue.notes.isNotBlank()) {
        Text(venue.notes, style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}
