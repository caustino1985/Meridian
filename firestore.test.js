const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_boot";
const ADMIN_EMAIL = "bizcaustin@gmail.com";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("modules").get());
  await assertFails(db.collection("workflows").get());
  await assertFails(db.collection("auditLogs").get());
  await assertFails(db.collection("admins").get());
});

test("User profile prevents self-assigned privilege escalation and spoofing", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true })
    .firestore();

  // Regular user cannot self-assign ADMIN
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "ADMIN",
      department: "Ops",
      ssoProvider: "google.com",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user CAN create profile with VIEWER role
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "VIEWER",
      department: "Ops",
      ssoProvider: "google.com",
      tokenFingerprint: "a1b2c3d4",
      lastSignInAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user cannot elevate own role via update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "MANAGER",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Regular user CAN update own tokenFingerprint and department
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      department: "Platform Engineering",
      tokenFingerprint: "e5f6g7h8",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Spoofed unverified admin email is rejected
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(
    spoofDb.collection("users").doc("spoof_uid").set({
      userId: "spoof_uid",
      displayName: "Spoofer",
      email: ADMIN_EMAIL,
      role: "ADMIN",
      department: "Security",
      ssoProvider: "google.com",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Bootstrapped admin can manage roles, modules, and workflow approvals", async () => {
  const now = new Date(Date.now() - 2000);
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true })
    .firestore();

  await assertSucceeds(
    adminDb.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      displayName: "Austin Admin",
      email: ADMIN_EMAIL,
      role: "ADMIN",
      department: "Executive",
      ssoProvider: "google.com",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "VIEWER",
      department: "Ops",
      ssoProvider: "google.com",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin promotes Alice to OPERATOR
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      role: "OPERATOR",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice creates a module & queries her allowed modules
  await assertSucceeds(
    aliceDb.collection("modules").doc("mod_inv").set({
      ownerId: ALICE_UID,
      allowedUids: [ALICE_UID],
      name: "Inventory Core",
      code: "INV-01",
      category: "OPERATIONS",
      description: "Merged warehouse tracker",
      minRole: "OPERATOR",
      status: "ONLINE",
      version: "1.4.0",
      permissionScope: "MODULES_VIEW",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("modules").where("allowedUids", "array-contains", ALICE_UID).get()
  );

  // Unfiltered modules query fails for non-admin
  await assertFails(aliceDb.collection("modules").get());

  // Alice submits workflow request
  await assertSucceeds(
    aliceDb.collection("workflows").doc("wf_1").set({
      ownerId: ALICE_UID,
      ownerName: "Alice",
      moduleId: "mod_inv",
      moduleName: "Inventory Core",
      title: "Request Manager Elevation",
      description: "Need approval access",
      requestType: "ACCESS_REQUEST",
      requestedRole: "MANAGER",
      priority: "HIGH",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice cannot self-approve
  await assertFails(
    aliceDb.collection("workflows").doc("wf_1").update({
      status: "APPROVED",
      reviewerUid: ALICE_UID,
      reviewerName: "Alice",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin approves workflow
  await assertSucceeds(
    adminDb.collection("workflows").doc("wf_1").update({
      status: "APPROVED",
      reviewerUid: ADMIN_UID,
      reviewerName: "Austin Admin",
      reviewNote: "Approved for Q1",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice cannot modify approved workflow (terminal lock)
  await assertFails(
    aliceDb.collection("workflows").doc("wf_1").update({
      title: "Tampered",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Audit logs are append-only and reject forged admin actions", async () => {
  const now = new Date(Date.now() - 1000);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    bobDb.collection("auditLogs").doc("log_1").set({
      actorUid: BOB_UID,
      actorName: "Bob",
      action: "SSO_SIGN_IN",
      targetType: "SESSION",
      targetId: BOB_UID,
      summary: "Signed in with Google SSO",
      severity: "INFO",
      createdAt: now,
    })
  );

  // Bob cannot forge admin ROLE_UPDATED log
  await assertFails(
    bobDb.collection("auditLogs").doc("log_2").set({
      actorUid: BOB_UID,
      actorName: "Bob",
      action: "ROLE_UPDATED",
      targetType: "USER",
      targetId: BOB_UID,
      summary: "Fake promotion",
      severity: "SECURITY",
      createdAt: now,
    })
  );

  // Audit logs cannot be modified or deleted
  await assertFails(bobDb.collection("auditLogs").doc("log_1").update({ summary: "Edited" }));
  await assertFails(bobDb.collection("auditLogs").doc("log_1").delete());
});

test("Financial instruments enforce RBAC lifecycle transitions and owner scoping", async () => {
  const now = new Date(Date.now() - 1000);
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Regular user cannot create directly as ACTIVE
  await assertFails(
    aliceDb.collection("instruments").doc("inst_bad").set({
      ownerId: ALICE_UID,
      allowedUids: [ALICE_UID],
      symbol: "ADR",
      name: "ADR Equity",
      assetClass: "EQUITY",
      identifier: "US0000000001",
      venueCode: "XNAS",
      currency: "USD",
      settlementCycle: "T1",
      custodianLabel: "Primary Custodian",
      notionalLimit: 1000000,
      lifecycleStatus: "ACTIVE",
      minRole: "OPERATOR",
      notes: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user CAN create as DRAFT
  await assertSucceeds(
    aliceDb.collection("instruments").doc("inst_adr").set({
      ownerId: ALICE_UID,
      allowedUids: [ALICE_UID],
      symbol: "ADR",
      name: "ADR Equity",
      assetClass: "EQUITY",
      identifier: "US0000000001",
      venueCode: "XNAS",
      currency: "USD",
      settlementCycle: "T1",
      custodianLabel: "Primary Custodian",
      notionalLimit: 1000000,
      lifecycleStatus: "DRAFT",
      minRole: "OPERATOR",
      notes: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered query allowed; unfiltered denied for non-admin
  await assertSucceeds(aliceDb.collection("instruments").where("allowedUids", "array-contains", ALICE_UID).get());
  await assertFails(aliceDb.collection("instruments").get());
  await assertFails(bobDb.collection("instruments").doc("inst_adr").get());

  // Admin activates instrument
  await assertSucceeds(
    adminDb.collection("instruments").doc("inst_adr").update({
      lifecycleStatus: "ACTIVE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Order tickets enforce maker-checker approvals and external ref locking", async () => {
  const now = new Date(Date.now() - 1000);
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("orderTickets").doc("tkt_1").set({
      ownerId: ALICE_UID,
      ownerName: "Alice",
      instrumentId: "inst_adr",
      instrumentSymbol: "ADR",
      side: "BUY",
      orderType: "LIMIT",
      quantity: 100,
      referencePrice: 45.25,
      notionalValue: 4525,
      currency: "USD",
      venueCode: "XNAS",
      counterparty: "Prime Desk",
      settlementDate: "2027-01-04",
      status: "PENDING_APPROVAL",
      rationale: "Treasury rebalance",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Maker cannot self-approve
  await assertFails(
    aliceDb.collection("orderTickets").doc("tkt_1").update({
      status: "APPROVED",
      reviewerUid: ALICE_UID,
      reviewerName: "Alice",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin approves, then marks routed externally with reference ID
  await assertSucceeds(
    adminDb.collection("orderTickets").doc("tkt_1").update({
      status: "APPROVED",
      reviewerUid: ADMIN_UID,
      reviewerName: "Austin Admin",
      reviewNote: "Within notional limit",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    adminDb.collection("orderTickets").doc("tkt_1").update({
      status: "ROUTED_EXTERNALLY",
      externalRefId: "FIX-992817",
      reviewNote: "Dispatched via clearing gateway",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Terminal routed ticket cannot be mutated
  await assertFails(
    adminDb.collection("orderTickets").doc("tkt_1").update({
      status: "CANCELLED",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Venue connections reject insecure URLs and non-alias secret fields", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Reject http:// endpoint
  await assertFails(
    aliceDb.collection("venueConnections").doc("ven_http").set({
      ownerId: ALICE_UID,
      name: "Insecure Venue",
      protocol: "REST",
      environment: "UAT",
      endpointUrl: "http://api.example.com/v1",
      secretKeyAlias: "VENUE_API_KEY",
      status: "AWAITING_SECRET",
      notes: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Accept https:// with uppercase alias
  await assertSucceeds(
    aliceDb.collection("venueConnections").doc("ven_ok").set({
      ownerId: ALICE_UID,
      name: "Clearing Gateway UAT",
      protocol: "FIX_5_0",
      environment: "UAT",
      endpointUrl: "https://gateway.example.com/fix",
      secretKeyAlias: "CLEARING_FIX_SECRET",
      status: "AWAITING_SECRET",
      notes: "Secret stored server-side only",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Housing plans enforce private owner isolation and schema validation", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("housingPlans").doc(ALICE_UID).set({
      userId: ALICE_UID,
      situationStatus: "AWAITING_DECISION",
      monthlyMortgage: 1650,
      monthlyIncome: 980,
      daysUntilDue: 12,
      servicerLabel: "Servicer Label",
      nextActionNote: "Call HUD counselor",
      completedDocs: ["mortgage_stmt"],
      outreachNotes: ["Initial checklist started"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("housingPlans").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("housingPlans").doc(ALICE_UID).update({
      situationStatus: "APPROVED_HARDSHIP",
      daysUntilDue: 8,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection("housingPlans").get());
  await assertFails(bobDb.collection("housingPlans").doc(ALICE_UID).get());
  await assertFails(
    aliceDb.collection("housingPlans").doc(ALICE_UID).update({
      daysUntilDue: 999,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Protocol vault blocks are immutable, require 64-hex SHA-256 digests, and deny updates/deletes", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const zero64 = "0".repeat(64);
  const payload64 = "a".repeat(64);
  const block64 = "b".repeat(64);

  // Reject short non-SHA256 digest
  await assertFails(
    aliceDb.collection("protocolBlocks").doc("blk_bad").set({
      ownerId: ALICE_UID,
      ownerName: "Alice",
      blockIndex: 1,
      eventType: "CUSIP_VERIFIED",
      protocolStandard: "CUSIP_P1",
      instrumentSymbol: "LEU",
      prevHash: "short",
      payloadDigest: payload64,
      blockHash: block64,
      summary: "Invalid hash length",
      createdAt: now,
    })
  );

  // Accept valid 64-char SHA-256 block
  await assertSucceeds(
    aliceDb.collection("protocolBlocks").doc("blk_1").set({
      ownerId: ALICE_UID,
      ownerName: "Alice",
      blockIndex: 1,
      eventType: "WIRE_ATTESTATION",
      protocolStandard: "FIX_5_0",
      instrumentSymbol: "LEU",
      prevHash: zero64,
      payloadDigest: payload64,
      blockHash: block64,
      summary: "Sealed FIX 5.0 envelope CID",
      createdAt: now,
    })
  );

  // Append-only: reject updates & deletes; isolate from Bob
  await assertFails(aliceDb.collection("protocolBlocks").doc("blk_1").update({ summary: "Tampered" }));
  await assertFails(aliceDb.collection("protocolBlocks").doc("blk_1").delete());
  await assertFails(bobDb.collection("protocolBlocks").doc("blk_1").get());
});

test("Protocol envelopes enforce enum standards, CID digest format, and disallow updates", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const cid64 = "c".repeat(64);

  await assertSucceeds(
    aliceDb.collection("protocolEnvelopes").doc("env_1").set({
      ownerId: ALICE_UID,
      instrumentSymbol: "LEU",
      sourceProtocol: "REST",
      targetProtocol: "FIX_5_0",
      wirePayload: "8=FIXT.1.1|9=112|35=D|55=LEU|10=042|",
      checksumStatus: "Tag 10=042 VERIFIED",
      cidDigest: cid64,
      createdAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("protocolEnvelopes").doc("env_1").update({
      wirePayload: "Tampered",
    })
  );

  await assertSucceeds(aliceDb.collection("protocolEnvelopes").doc("env_1").delete());
});

test("Science assimilations enforce owner scoping, schema bounds, and immutability", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("scienceAssimilations").doc("sci_1").set({
      ownerId: ALICE_UID,
      ownerName: "Alice",
      title: "HALEU Enrichment Cascade Yield Study",
      domainCategory: "NUCLEAR_ENERGY",
      sourceExcerpt: "Separative work unit yield improves 14.2% under closed-loop thermal staging.",
      assimilatedSummary: "High-assay low-enriched uranium staging gains structural cost advantage.",
      keyFindings: ["+14.2% SWU throughput", "Lower thermal variance"],
      mappedSymbols: ["LEU", "ADR"],
      signalBias: "BULLISH",
      confidenceScore: 84,
      recommendedVaultAcct: "vault-c-baseload.acct",
      modelUsed: "gemini-4-hydrogen",
      createdAt: now,
    })
  );

  // Filtered query passes; unfiltered fails; cross-user get fails
  await assertSucceeds(aliceDb.collection("scienceAssimilations").where("ownerId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("scienceAssimilations").get());
  await assertFails(bobDb.collection("scienceAssimilations").doc("sci_1").get());

  // Immutable: update rejected
  await assertFails(
    aliceDb.collection("scienceAssimilations").doc("sci_1").update({ confidenceScore: 99 })
  );

  // Owner can delete
  await assertSucceeds(aliceDb.collection("scienceAssimilations").doc("sci_1").delete());
});

test("Vault .acct auto-trading policies enforce .acct suffix, immutable code, and owner scoping", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Reject invalid accountCode missing .acct suffix
  await assertFails(
    aliceDb.collection("vaultAutoAccounts").doc("acct_bad").set({
      ownerId: ALICE_UID,
      accountCode: "vault-a-tips",
      vaultLabel: "TIPS Anchor",
      trancheCode: "SUB_ACCT_A",
      baseCapitalUsd: 250000,
      riskTier: "CONSERVATIVE",
      maxOrderNotionalUsd: 25000,
      stopDrawdownPct: 4.5,
      autoTradeEnabled: true,
      scienceFocus: "Sovereign duration & baseload yield",
      lastProposalAction: "NONE",
      lastProposalSymbol: "",
      lastProposalQty: 0,
      lastProposalPrice: 0,
      lastProposalRationale: "",
      lastScienceCitation: "",
      lastModelUsed: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Accept valid .acct record
  await assertSucceeds(
    aliceDb.collection("vaultAutoAccounts").doc("acct_a").set({
      ownerId: ALICE_UID,
      accountCode: "vault-a-tips.acct",
      vaultLabel: "TIPS Inflation Anchor",
      trancheCode: "SUB_ACCT_A",
      baseCapitalUsd: 250000,
      riskTier: "CONSERVATIVE",
      maxOrderNotionalUsd: 25000,
      stopDrawdownPct: 4.5,
      autoTradeEnabled: true,
      scienceFocus: "Sovereign duration & baseload yield",
      lastProposalAction: "NONE",
      lastProposalSymbol: "",
      lastProposalQty: 0,
      lastProposalPrice: 0,
      lastProposalRationale: "",
      lastScienceCitation: "",
      lastModelUsed: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid update of proposal and toggle succeeds
  await assertSucceeds(
    aliceDb.collection("vaultAutoAccounts").doc("acct_a").update({
      lastProposalAction: "BUY",
      lastProposalSymbol: "ADR",
      lastProposalQty: 120,
      lastProposalPrice: 48.5,
      lastProposalRationale: "Matched energy science thesis within cap",
      lastScienceCitation: "HALEU Enrichment Cascade Yield Study",
      lastModelUsed: "gemini-4-hydrogen",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Immutable accountCode change fails
  await assertFails(
    aliceDb.collection("vaultAutoAccounts").doc("acct_a").update({
      accountCode: "hijacked.acct",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user read fails
  await assertFails(bobDb.collection("vaultAutoAccounts").doc("acct_a").get());
  await assertSucceeds(aliceDb.collection("vaultAutoAccounts").where("ownerId", "==", ALICE_UID).get());
});



