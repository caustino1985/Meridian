package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.auth.SecureTokenStore
import com.example.core.auth.SsoAuthManager
import com.example.core.auth.authStateFlow
import com.example.core.data.EnterpriseRepository
import com.example.core.data.ExtensionRepository
import com.example.core.data.GeminiVaultRepository
import com.example.core.data.ProtocolRepository
import com.example.core.data.UiState
import com.example.core.security.configureAppCheck
import com.example.ui.EnterpriseViewModel
import com.example.ui.ExtensionViewModel
import com.example.ui.GeminiVaultViewModel
import com.example.ui.ProtocolViewModel
import com.example.ui.TransportSecurityViewModel
import com.example.ui.screens.AccessScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.GeminiVaultScreen
import com.example.ui.screens.HousingAidScreen
import com.example.ui.screens.ModulesScreen
import com.example.ui.screens.OrchestrationScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.ProtocolInteroperabilityScreen
import com.example.ui.screens.SecurityScreen
import com.example.ui.screens.WorkflowsScreen
import com.example.ui.theme.MeridianTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_OVERVIEW = "overview"
const val ROUTE_ORCHESTRATION = "orchestration"
const val ROUTE_PROTOCOL = "protocol"
const val ROUTE_AI_VAULT = "ai_vault"
const val ROUTE_HOUSING = "housing"
const val ROUTE_MODULES = "modules"
const val ROUTE_WORKFLOWS = "workflows"
const val ROUTE_ACCESS = "access"
const val ROUTE_SECURITY = "security"

private data class MeridianDestination(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val meridianDestinations = listOf(
  MeridianDestination(ROUTE_OVERVIEW, R.string.nav_overview, Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
  MeridianDestination(ROUTE_ORCHESTRATION, R.string.nav_orchestration, Icons.Filled.AccountBalance, Icons.Outlined.AccountBalance),
  MeridianDestination(ROUTE_HOUSING, R.string.nav_housing, Icons.Filled.Home, Icons.Outlined.Home),
  MeridianDestination(ROUTE_ACCESS, R.string.nav_access, Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings),
  MeridianDestination(ROUTE_SECURITY, R.string.nav_security, Icons.Filled.Security, Icons.Outlined.Security),
)

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()
    setContent {
      MeridianTheme {
        MeridianAppRoot()
      }
    }
  }
}

@Composable
fun MeridianAppRoot(auth: FirebaseAuth = Firebase.auth) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
  var checkingSession by remember { mutableStateOf(auth.currentUser == null) }

  LaunchedEffect(Unit) {
    if (auth.currentUser == null) {
      SsoAuthManager.attemptAutoSignIn(
        context = context,
        credentialManager = credentialManager,
        scope = scope,
        onAuthSuccess = { checkingSession = false },
        onUnauthenticated = { checkingSession = false },
      )
    } else {
      checkingSession = false
    }
  }

  val user = currentUser
  if (user == null) {
    AuthScreen(
      onAuthSuccess = { checkingSession = false },
      isCheckingSession = checkingSession,
    )
  } else {
    key(user.uid) {
      MeridianAuthenticatedShell(user = user, credentialManager = credentialManager)
    }
  }
}

@Composable
private fun MeridianAuthenticatedShell(
  user: FirebaseUser,
  credentialManager: CredentialManager,
) {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val tokenStore = remember(context) { SecureTokenStore(context.applicationContext) }

  val viewModel: EnterpriseViewModel = viewModel(
    key = user.uid,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        EnterpriseViewModel(
          repository = EnterpriseRepository(db),
          tokenStore = SecureTokenStore(app),
          currentUserId = user.uid,
        )
      }
    },
  )

  val extensionViewModel: ExtensionViewModel = viewModel(
    key = "ext_${user.uid}",
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        ExtensionViewModel(
          extensionRepository = ExtensionRepository(db),
          auditRepository = EnterpriseRepository(db),
          currentUserId = user.uid,
        )
      }
    },
  )

  val protocolViewModel: ProtocolViewModel = viewModel(
    key = "proto_${user.uid}",
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        ProtocolViewModel(
          protocolRepository = ProtocolRepository(db),
          auditRepository = EnterpriseRepository(db),
          currentUserId = user.uid,
        )
      }
    },
  )

  val transportViewModel: TransportSecurityViewModel = viewModel(
    key = "transport_${user.uid}",
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        TransportSecurityViewModel(
          application = app,
          auditRepository = EnterpriseRepository(db),
        )
      }
    },
  )

  val geminiVaultViewModel: GeminiVaultViewModel = viewModel(
    key = "gemini_vault_${user.uid}",
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        GeminiVaultViewModel(
          repository = GeminiVaultRepository(db),
          auditRepository = EnterpriseRepository(db),
          extensionRepository = ExtensionRepository(db),
          protocolRepository = ProtocolRepository(db),
          currentUserId = user.uid,
        )
      }
    },
  )

  val profileState by viewModel.profileState.collectAsStateWithLifecycle()
  val activeRole by viewModel.activeRole.collectAsStateWithLifecycle()
  val tokenSnapshot by viewModel.tokenSnapshot.collectAsStateWithLifecycle()
  val vaultStatusMessage by viewModel.vaultStatusMessage.collectAsStateWithLifecycle()
  val modulesState by viewModel.modulesState.collectAsStateWithLifecycle()
  val workflowsState by viewModel.workflowsState.collectAsStateWithLifecycle()
  val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
  val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
  val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

  val instrumentsState by extensionViewModel.instrumentsState.collectAsStateWithLifecycle()
  val orderTicketsState by extensionViewModel.orderTicketsState.collectAsStateWithLifecycle()
  val venueConnectionsState by extensionViewModel.venueConnectionsState.collectAsStateWithLifecycle()
  val housingPlanState by extensionViewModel.housingPlanState.collectAsStateWithLifecycle()
  val extFeedback by extensionViewModel.feedbackMessage.collectAsStateWithLifecycle()
  val extBusy by extensionViewModel.isBusy.collectAsStateWithLifecycle()

  val protocolBlocksState by protocolViewModel.protocolBlocksState.collectAsStateWithLifecycle()
  val protocolEnvelopesState by protocolViewModel.protocolEnvelopesState.collectAsStateWithLifecycle()
  val translatedEnvelope by protocolViewModel.translatedEnvelope.collectAsStateWithLifecycle()
  val customFixValidation by protocolViewModel.customFixValidation.collectAsStateWithLifecycle()
  val cusipResult by protocolViewModel.cusipResult.collectAsStateWithLifecycle()
  val cusipError by protocolViewModel.cusipError.collectAsStateWithLifecycle()
  val quantSuite by protocolViewModel.quantSuite.collectAsStateWithLifecycle()
  val dyreoAllocation by protocolViewModel.dyreoAllocation.collectAsStateWithLifecycle()
  val mortarResult by protocolViewModel.mortarResult.collectAsStateWithLifecycle()
  val chainReport by protocolViewModel.chainReport.collectAsStateWithLifecycle()
  val parliamentContacts by protocolViewModel.parliamentContacts.collectAsStateWithLifecycle()
  val protoFeedback by protocolViewModel.feedback.collectAsStateWithLifecycle()
  val protoBusy by protocolViewModel.isBusy.collectAsStateWithLifecycle()
  val isFetchingParliament by protocolViewModel.isFetchingParliament.collectAsStateWithLifecycle()
  val sec13fSnapshot by protocolViewModel.sec13fSnapshot.collectAsStateWithLifecycle()
  val sec13fError by protocolViewModel.sec13fError.collectAsStateWithLifecycle()
  val isFetchingSec by protocolViewModel.isFetchingSec.collectAsStateWithLifecycle()
  val compiledSese by protocolViewModel.compiledSese.collectAsStateWithLifecycle()
  val seseError by protocolViewModel.seseError.collectAsStateWithLifecycle()

  val i2pPolicy by transportViewModel.policy.collectAsStateWithLifecycle()
  val i2pProbeStatus by transportViewModel.probeStatus.collectAsStateWithLifecycle()
  val enclaveReport by transportViewModel.enclaveReport.collectAsStateWithLifecycle()
  val pqcReport by transportViewModel.pqcReport.collectAsStateWithLifecycle()
  val enclaveAttestation by transportViewModel.attestation.collectAsStateWithLifecycle()
  val transportEvents by transportViewModel.telemetryEvents.collectAsStateWithLifecycle()
  val isProbingTransport by transportViewModel.isProbing.collectAsStateWithLifecycle()
  val transportFeedback by transportViewModel.transportFeedback.collectAsStateWithLifecycle()

  val scienceAssimilationsState by geminiVaultViewModel.scienceAssimilationsState.collectAsStateWithLifecycle()
  val vaultAccountsState by geminiVaultViewModel.vaultAccountsState.collectAsStateWithLifecycle()
  val literatureResults by geminiVaultViewModel.literatureResults.collectAsStateWithLifecycle()
  val isSearchingLiterature by geminiVaultViewModel.isSearchingLiterature.collectAsStateWithLifecycle()
  val scienceAiState by geminiVaultViewModel.scienceAiState.collectAsStateWithLifecycle()
  val autoTradeAiState by geminiVaultViewModel.autoTradeAiState.collectAsStateWithLifecycle()
  val copilotHistory by geminiVaultViewModel.copilotHistory.collectAsStateWithLifecycle()
  val copilotAiState by geminiVaultViewModel.copilotAiState.collectAsStateWithLifecycle()
  val autonomousStatus by geminiVaultViewModel.autonomousStatus.collectAsStateWithLifecycle()
  val geminiFeedback by geminiVaultViewModel.feedback.collectAsStateWithLifecycle()
  val geminiBusy by geminiVaultViewModel.isBusy.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(bannerMessage) {
    bannerMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg.text)
      viewModel.dismissBanner()
    }
  }
  LaunchedEffect(extFeedback) {
    extFeedback?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      extensionViewModel.clearFeedback()
    }
  }
  LaunchedEffect(protoFeedback) {
    protoFeedback?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      protocolViewModel.clearFeedback()
    }
  }
  LaunchedEffect(transportFeedback) {
    transportFeedback?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      transportViewModel.clearFeedback()
    }
  }
  LaunchedEffect(geminiFeedback) {
    geminiFeedback?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      geminiVaultViewModel.clearFeedback()
    }
  }
  LaunchedEffect(user.uid) {
    geminiVaultViewModel.startAutonomousLoopIfEnabled(
      instrumentsProvider = { (instrumentsState as? UiState.Success)?.data.orEmpty() },
      blocksProvider = { (protocolBlocksState as? UiState.Success)?.data.orEmpty() },
    )
  }

  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: ROUTE_OVERVIEW

  val navigateTo: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            windowInsets = WindowInsets.navigationBars,
          ) {
            meridianDestinations.forEach { dest ->
              val selected = currentRoute == dest.route
              val label = stringResource(dest.labelRes)
              NavigationBarItem(
                selected = selected,
                onClick = { navigateTo(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = label,
                  )
                },
                label = { Text(label, maxLines = 1) },
                modifier = Modifier.testTag("nav_item_${dest.route}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
          ) {
            meridianDestinations.forEach { dest ->
              val selected = currentRoute == dest.route
              val label = stringResource(dest.labelRes)
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTo(dest.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = label,
                  )
                },
                label = { Text(label, maxLines = 1) },
                modifier = Modifier.testTag("rail_item_${dest.route}"),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          NavHost(
            navController = navController,
            startDestination = ROUTE_OVERVIEW,
          ) {
            composable(ROUTE_OVERVIEW) {
              OverviewScreen(
                profileState = profileState,
                activeRole = activeRole,
                tokenSnapshot = tokenSnapshot,
                modulesState = modulesState,
                workflowsState = workflowsState,
                auditLogsState = auditLogsState,
                onNavigateOrchestration = { navigateTo(ROUTE_ORCHESTRATION) },
                onNavigateProtocol = { navigateTo(ROUTE_PROTOCOL) },
                onNavigateAiVault = { navigateTo(ROUTE_AI_VAULT) },
                onNavigateHousing = { navigateTo(ROUTE_HOUSING) },
                onNavigateModules = { navigateTo(ROUTE_MODULES) },
                onNavigateWorkflows = { navigateTo(ROUTE_WORKFLOWS) },
                onNavigateAccess = { navigateTo(ROUTE_ACCESS) },
                onNavigateSecurity = { navigateTo(ROUTE_SECURITY) },
                onRefreshToken = viewModel::refreshSsoToken,
              )
            }
            composable(ROUTE_ORCHESTRATION) {
              OrchestrationScreen(
                currentUserId = user.uid,
                activeRole = activeRole,
                instrumentsState = instrumentsState,
                orderTicketsState = orderTicketsState,
                venueConnectionsState = venueConnectionsState,
                isBusy = extBusy,
                onRegisterInstrument = extensionViewModel::registerInstrument,
                onTransitionInstrument = extensionViewModel::transitionInstrumentStatus,
                onDeleteInstrument = extensionViewModel::deleteInstrument,
                onSubmitTicket = extensionViewModel::submitOrderTicket,
                onCancelTicket = extensionViewModel::cancelOrderTicket,
                onDecideTicket = extensionViewModel::decideOrderTicket,
                onMarkTicketRouted = extensionViewModel::markTicketRoutedExternally,
                onRegisterVenue = extensionViewModel::registerVenueConnection,
                onDeleteVenue = extensionViewModel::deleteVenueConnection,
                onNavigateProtocol = { navigateTo(ROUTE_PROTOCOL) },
                onNavigateAiVault = { navigateTo(ROUTE_AI_VAULT) },
              )
            }
            composable(ROUTE_AI_VAULT) {
              val instList = (instrumentsState as? UiState.Success)?.data.orEmpty()
              val acctList = (vaultAccountsState as? UiState.Success)?.data.orEmpty()
              val briefList = (scienceAssimilationsState as? UiState.Success)?.data.orEmpty()
              val blockList = (protocolBlocksState as? UiState.Success)?.data.orEmpty()
              GeminiVaultScreen(
                scienceAssimilationsState = scienceAssimilationsState,
                vaultAccountsState = vaultAccountsState,
                instrumentsState = instrumentsState,
                protocolBlocksState = protocolBlocksState,
                literatureResultsState = literatureResults,
                isSearchingLiterature = isSearchingLiterature,
                scienceAiState = scienceAiState,
                autoTradeAiState = autoTradeAiState,
                copilotHistory = copilotHistory,
                copilotAiState = copilotAiState,
                autonomousStatus = autonomousStatus,
                isBusy = geminiBusy,
                onNavigateBack = {
                  if (!navController.popBackStack()) {
                    navigateTo(ROUTE_OVERVIEW)
                  }
                },
                onEnsureDefaultAccounts = geminiVaultViewModel::ensureDefaultAccountsInitialized,
                onToggleContinuousAuto = { enabled ->
                  geminiVaultViewModel.setContinuousAutonomousMode(
                    enabled = enabled,
                    instrumentsProvider = { (instrumentsState as? UiState.Success)?.data.orEmpty() },
                    blocksProvider = { (protocolBlocksState as? UiState.Success)?.data.orEmpty() },
                  )
                },
                onRunAutonomousCycle = {
                  geminiVaultViewModel.runAutonomousEndToEndCycle(
                    instruments = instList,
                    existingBlocks = blockList,
                  )
                },
                onSearchLiterature = geminiVaultViewModel::searchAuthorizedLiterature,
                onAssimilateArticle = { article, domain ->
                  geminiVaultViewModel.assimilateArticleWithGemini(
                    article = article,
                    domainHint = domain,
                    availableInstruments = instList,
                    availableAccounts = acctList,
                  )
                },
                onDeleteAssimilation = geminiVaultViewModel::deleteAssimilation,
                onCreateVaultAccount = geminiVaultViewModel::createVaultAccount,
                onToggleAutoTrade = geminiVaultViewModel::toggleAutoTrade,
                onEvaluateAccount = { acct ->
                  geminiVaultViewModel.evaluateVaultAutoTradeWithGemini(
                    account = acct,
                    briefs = briefList,
                    instruments = instList,
                  )
                },
                onStageTicket = { acct ->
                  geminiVaultViewModel.stageProposalAsOrderTicket(
                    account = acct,
                    instruments = instList,
                    existingBlocks = blockList,
                  )
                },
                onDeleteVaultAccount = geminiVaultViewModel::deleteVaultAccount,
                onAskCopilot = { question ->
                  geminiVaultViewModel.askCopilot(
                    question = question,
                    accounts = acctList,
                    briefs = briefList,
                  )
                },
              )
            }
            composable(ROUTE_PROTOCOL) {
              ProtocolInteroperabilityScreen(
                instrumentsState = instrumentsState,
                protocolBlocksState = protocolBlocksState,
                protocolEnvelopesState = protocolEnvelopesState,
                translatedEnvelope = translatedEnvelope,
                customFixValidation = customFixValidation,
                cusipResult = cusipResult,
                cusipError = cusipError,
                quantSuite = quantSuite,
                dyreoAllocation = dyreoAllocation,
                mortarResult = mortarResult,
                chainReport = chainReport,
                parliamentContacts = parliamentContacts,
                sec13fSnapshot = sec13fSnapshot,
                sec13fError = sec13fError,
                isFetchingSec = isFetchingSec,
                compiledSese = compiledSese,
                seseError = seseError,
                i2pPolicy = i2pPolicy,
                i2pProbeStatus = i2pProbeStatus,
                enclaveReport = enclaveReport,
                pqcReport = pqcReport,
                enclaveAttestation = enclaveAttestation,
                transportEvents = transportEvents,
                isProbingTransport = isProbingTransport,
                isBusy = protoBusy,
                isFetchingParliament = isFetchingParliament,
                onNavigateBack = {
                  if (!navController.popBackStack()) {
                    navigateTo(ROUTE_OVERVIEW)
                  }
                },
                onTranslateWire = protocolViewModel::translateWireMessage,
                onValidateCustomFix = protocolViewModel::validateCustomFixPayload,
                onSaveEnvelope = protocolViewModel::saveTranslatedEnvelope,
                onSealEnvelopeBlock = protocolViewModel::sealWireEnvelopeBlock,
                onDeleteEnvelope = protocolViewModel::deleteEnvelope,
                onVerifyCusip = protocolViewModel::verifyCusip,
                onRunQuant = protocolViewModel::execute31Algorithms,
                onSealQuantBlock = protocolViewModel::sealQuantSuiteBlock,
                onUpdateDyreo = protocolViewModel::updateDyreoAllocation,
                onSealDyreoBlock = protocolViewModel::sealDyreoBlock,
                onEvaluateMortar = protocolViewModel::evaluateMortar,
                onVerifyChain = protocolViewModel::verifyLedgerChain,
                onSearchParliament = protocolViewModel::fetchLiveParliament,
                onFetchSec13f = protocolViewModel::fetchSec13fSnapshot,
                onSealSecDiff = protocolViewModel::sealSec13fDiffBlock,
                onCompileSese = protocolViewModel::compileSeseMessage,
                onSaveSeseEnvelope = protocolViewModel::saveCompiledSeseEnvelope,
                onSealSeseBlock = protocolViewModel::sealCompiledSeseBlock,
                onUpdateI2pPolicy = transportViewModel::updatePolicy,
                onProbeI2p = transportViewModel::probeI2pTunnels,
                onRunEnclaveSelfTest = transportViewModel::runHardwareAndPqcSelfTest,
              )
            }
            composable(ROUTE_HOUSING) {
              HousingAidScreen(
                housingPlanState = housingPlanState,
                isBusy = extBusy,
                onSavePlan = extensionViewModel::saveHousingPlan,
              )
            }
            composable(ROUTE_MODULES) {
              ModulesScreen(
                activeRole = activeRole,
                modulesState = modulesState,
                isBusy = isBusy,
                onRegisterModule = viewModel::registerModule,
                onUpdateModule = viewModel::updateModule,
                onDeleteModule = viewModel::deleteModule,
                onRequestElevation = { role -> viewModel.requestRoleElevation(role) },
              )
            }
            composable(ROUTE_WORKFLOWS) {
              WorkflowsScreen(
                currentUserId = user.uid,
                activeRole = activeRole,
                modulesState = modulesState,
                workflowsState = workflowsState,
                isBusy = isBusy,
                onCreateWorkflow = viewModel::createWorkflow,
                onDecideWorkflow = viewModel::decideWorkflow,
                onDeleteWorkflow = viewModel::deleteWorkflow,
              )
            }
            composable(ROUTE_ACCESS) {
              AccessScreen(
                currentUserId = user.uid,
                activeRole = activeRole,
                profileState = profileState,
                directoryState = directoryState,
                isBusy = isBusy,
                onUpdateMemberRole = viewModel::updateMemberRole,
                onUpdateMyDepartment = viewModel::updateMyDepartment,
                onRequestElevation = { role -> viewModel.requestRoleElevation(role) },
              )
            }
            composable(ROUTE_SECURITY) {
              SecurityScreen(
                profileState = profileState,
                activeRole = activeRole,
                userEmail = user.email.orEmpty(),
                userUid = user.uid,
                isEmailVerified = user.isEmailVerified,
                tokenSnapshot = tokenSnapshot,
                vaultStatusMessage = vaultStatusMessage,
                auditLogsState = auditLogsState,
                isBusy = isBusy,
                onRefreshToken = viewModel::refreshSsoToken,
                onVerifyVault = viewModel::verifyTokenVault,
                onSignOut = {
                  SsoAuthManager.signOutAndZeroize(
                    credentialManager = credentialManager,
                    tokenStore = tokenStore,
                    scope = scope,
                  )
                },
              )
            }
          }
        }
      }
    }
  }
}
