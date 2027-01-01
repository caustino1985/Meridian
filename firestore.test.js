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
