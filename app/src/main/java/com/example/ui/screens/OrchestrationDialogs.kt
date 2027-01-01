package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.auth.EnterpriseRole
import com.example.core.data.AssetClass
import com.example.core.data.FinancialInstrument
import com.example.core.data.InstrumentLifecycle
import com.example.core.data.OrderTicket
import com.example.core.data.SettlementCycle
import com.example.core.data.TicketOrderType
import com.example.core.data.TicketSide
import com.example.core.data.VenueEnvironment
import com.example.core.data.VenueProtocol
import com.example.core.data.VenueStatus

@Composable
internal fun RegisterInstrumentDialog(
  isAdmin: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    symbol: String,
    name: String,
    assetClass: AssetClass,
    identifier: String,
    venueCode: String,
    currency: String,
    settlementCycle: SettlementCycle,
    custodianLabel: String,
    notionalLimit: Double,
    initialStatus: InstrumentLifecycle,
    minRole: EnterpriseRole,
    notes: String,
  ) -> Unit,
) {
  var symbol by remember { mutableStateOf("") }
  var name by remember { mutableStateOf("") }
  var assetClass by remember { mutableStateOf(AssetClass.EQUITY) }
  var identifier by remember { mutableStateOf("") }
  var venueCode by remember { mutableStateOf("") }
  var currency by remember { mutableStateOf("USD") }
  var cycle by remember { mutableStateOf(SettlementCycle.T1) }
  var custodian by remember { mutableStateOf("") }
  var limitText by remember { mutableStateOf("1000000") }
  var minRole by remember { mutableStateOf(EnterpriseRole.OPERATOR) }
  var notes by remember { mutableStateOf("") }

  val isValid = symbol.trim().length in 2..16 &&
    name.trim().length in 2..80 &&
    venueCode.trim().length in 2..24 &&
    currency.trim().length == 3

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Register Instrument") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = symbol,
            onValueChange = { symbol = it.uppercase().take(16) },
            label = { Text("Symbol") },
            placeholder = { Text("ADR") },
            singleLine = true,
            modifier = Modifier.weight(0.45f).testTag("instrument_symbol_input"),
          )
          OutlinedTextField(
            value = currency,
            onValueChange = { currency = it.uppercase().take(3) },
            label = { Text("CCY") },
            singleLine = true,
            modifier = Modifier.weight(0.3f),
          )
          OutlinedTextField(
            value = venueCode,
            onValueChange = { venueCode = it.uppercase().take(24) },
            label = { Text("Venue") },
            placeholder = { Text("XNAS") },
            singleLine = true,
            modifier = Modifier.weight(0.45f),
          )
        }
        OutlinedTextField(
          value = name,
          onValueChange = { name = it.take(80) },
          label = { Text("Instrument Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("instrument_name_input"),
        )
        Text("Asset Class", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          AssetClass.entries.forEach { ac ->
            FilterChip(
              selected = assetClass == ac,
              onClick = { assetClass = ac },
              label = { Text(ac.label) },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = identifier,
            onValueChange = { identifier = it.uppercase().take(32) },
            label = { Text("ISIN / CUSIP") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = limitText,
            onValueChange = { limitText = it },
            label = { Text("Notional Limit") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Text("Settlement Cycle", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SettlementCycle.entries.forEach { sc ->
            FilterChip(
              selected = cycle == sc,
              onClick = { cycle = sc },
              label = { Text(sc.label) },
            )
          }
        }
        OutlinedTextField(
          value = custodian,
          onValueChange = { custodian = it.take(60) },
          label = { Text("Custodian / Clearing Label") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("Minimum Operator Role", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          EnterpriseRole.entries.forEach { r ->
            FilterChip(
              selected = minRole == r,
              onClick = { minRole = r },
              label = { Text(r.displayLabel) },
            )
          }
        }
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it.take(300) },
          label = { Text("Governance Notes") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSubmit(
            symbol,
            name,
            assetClass,
            identifier,
            venueCode,
            currency,
            cycle,
            custodian,
            limitText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
            if (isAdmin) InstrumentLifecycle.ACTIVE else InstrumentLifecycle.DRAFT,
            minRole,
            notes,
          )
        },
        enabled = isValid,
        modifier = Modifier.testTag("confirm_register_instrument_button"),
      ) {
        Text("Register")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
internal fun NewOrderTicketDialog(
  instruments: List<FinancialInstrument>,
  onDismiss: () -> Unit,
  onSubmit: (
    instrument: FinancialInstrument,
    side: TicketSide,
    orderType: TicketOrderType,
    quantity: Double,
    referencePrice: Double,
    counterparty: String,
    settlementDate: String,
    rationale: String,
  ) -> Unit,
) {
  var selected by remember(instruments) { mutableStateOf(instruments.firstOrNull()) }
  var side by remember { mutableStateOf(TicketSide.BUY) }
  var orderType by remember { mutableStateOf(TicketOrderType.LIMIT) }
  var qtyText by remember { mutableStateOf("") }
  var priceText by remember { mutableStateOf("") }
  var counterparty by remember { mutableStateOf("") }
  var settlementDate by remember { mutableStateOf("") }
  var rationale by remember { mutableStateOf("") }

  val qty = qtyText.toDoubleOrNull() ?: 0.0
  val price = priceText.toDoubleOrNull() ?: 0.0
  val valid = selected != null && qty > 0.0 && price > 0.0

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New Order-Intent Ticket") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("Instrument", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          instruments.forEach { inst ->
            FilterChip(
              selected = selected?.id == inst.id,
              onClick = { selected = inst },
              label = { Text(inst.symbol) },
            )
          }
        }
        Text("Instruction Side", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TicketSide.entries.forEach { s ->
            FilterChip(selected = side == s, onClick = { side = s }, label = { Text(s.label) })
          }
        }
        Text("Order Type", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TicketOrderType.entries.forEach { t ->
            FilterChip(selected = orderType == t, onClick = { orderType = t }, label = { Text(t.label) })
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = qtyText,
            onValueChange = { qtyText = it },
            label = { Text("Quantity") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("ticket_qty_input"),
          )
          OutlinedTextField(
            value = priceText,
            onValueChange = { priceText = it },
            label = { Text("Ref. Price") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("ticket_price_input"),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = counterparty,
            onValueChange = { counterparty = it.take(80) },
            label = { Text("Counterparty") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = settlementDate,
            onValueChange = { settlementDate = it.take(16) },
            label = { Text("Settle Date") },
            placeholder = { Text("YYYY-MM-DD") },
            singleLine = true,
            modifier = Modifier.weight(0.9f),
          )
        }
        OutlinedTextField(
          value = rationale,
          onValueChange = { rationale = it.take(300) },
          label = { Text("Approval Rationale") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          selected?.let {
            onSubmit(it, side, orderType, qty, price, counterparty, settlementDate, rationale)
          }
        },
        enabled = valid,
        modifier = Modifier.testTag("confirm_new_ticket_button"),
      ) {
        Text("Submit for Approval")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
internal fun RegisterVenueDialog(
  onDismiss: () -> Unit,
  onSubmit: (
    name: String,
    protocol: VenueProtocol,
    environment: VenueEnvironment,
    endpointUrl: String,
    secretKeyAlias: String,
    status: VenueStatus,
    notes: String,
  ) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var protocol by remember { mutableStateOf(VenueProtocol.REST) }
  var environment by remember { mutableStateOf(VenueEnvironment.UAT) }
  var endpointUrl by remember { mutableStateOf("https://") }
  var alias by remember { mutableStateOf("") }
  var notes by remember { mutableStateOf("") }

  val cleanAlias = alias.trim().uppercase()
  val valid = name.trim().length in 2..60 &&
    endpointUrl.trim().startsWith("https://") &&
    endpointUrl.trim().length >= 10 &&
    !endpointUrl.trim().contains(" ") &&
    cleanAlias.matches(Regex("^[A-Z0-9_]{2,64}$"))

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add External Venue Gateway") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          "Store metadata and secret alias names only. Never enter live API keys, passwords, or private keys here.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = name,
          onValueChange = { name = it.take(60) },
          label = { Text("Gateway Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("venue_name_input"),
        )
        Text("Protocol", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          VenueProtocol.entries.forEach { p ->
            FilterChip(selected = protocol == p, onClick = { protocol = p }, label = { Text(p.label) })
          }
        }
        Text("Environment", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          VenueEnvironment.entries.forEach { e ->
            FilterChip(selected = environment == e, onClick = { environment = e }, label = { Text(e.label) })
          }
        }
        OutlinedTextField(
          value = endpointUrl,
          onValueChange = { endpointUrl = it.take(300) },
          label = { Text("HTTPS Endpoint URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("venue_url_input"),
        )
        OutlinedTextField(
          value = alias,
          onValueChange = { alias = it.uppercase().take(64) },
          label = { Text("Secret Key Alias (e.g. FIX_GATEWAY_KEY)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("venue_alias_input"),
        )
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it.take(240) },
          label = { Text("Integration Notes") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSubmit(name, protocol, environment, endpointUrl, cleanAlias, VenueStatus.AWAITING_SECRET, notes)
        },
        enabled = valid,
        modifier = Modifier.testTag("confirm_register_venue_button"),
      ) {
        Text("Save Gateway")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
internal fun TicketActionDialog(
  ticket: OrderTicket,
  mode: String, // "APPROVE", "REJECT", or "ROUTE"
  onDismiss: () -> Unit,
  onConfirm: (primaryText: String, note: String) -> Unit,
) {
  var refId by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  val title = when (mode) {
    "APPROVE" -> "Approve ${ticket.instrumentSymbol} Ticket"
    "REJECT" -> "Reject ${ticket.instrumentSymbol} Ticket"
    else -> "Record External Venue Ref"
  }
  val confirmLabel = when (mode) {
    "APPROVE" -> "Approve"
    "REJECT" -> "Reject"
    else -> "Mark Routed"
  }
  val valid = mode != "ROUTE" || refId.trim().length in 2..80

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (mode == "ROUTE") {
          OutlinedTextField(
            value = refId,
            onValueChange = { refId = it.take(80) },
            label = { Text("External Clearing / FIX Ref ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("external_ref_input"),
          )
        }
        OutlinedTextField(
          value = note,
          onValueChange = { note = it.take(300) },
          label = { Text("Checker Review Note") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(refId, note) },
        enabled = valid,
        modifier = Modifier.testTag("confirm_ticket_action_button"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
