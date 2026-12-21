const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const ADMIN_UID = "admin_uid_999";
const ADMIN_EMAIL = "nbb468277@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write users or user_ids", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").get());
  await assertFails(db.collection("user_ids").doc("ZR-123456").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      customId: "ZR-123456",
      displayName: "Alice",
      email: "alice@example.com",
      plan: "free",
      messagesUsed: 0,
      photosUsed: 0,
      role: "user",
      createdAt: pastTime(),
      updatedAt: pastTime(),
    })
  );
});

test("Owner can create free account and claim Special ID, cannot self-upgrade or spoof role", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  const created = pastTime(10000);

  // Claim Special ID
  await assertSucceeds(
    aliceDb.collection("user_ids").doc("ZR-482913").set({
      userId: ALICE_UID,
      customId: "ZR-482913",
      createdAt: created,
    })
  );

  // Valid create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      customId: "ZR-482913",
      displayName: "Alice",
      email: "alice@example.com",
      plan: "free",
      messagesUsed: 0,
      photosUsed: 0,
      role: "user",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cannot self-create as paid plan
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      customId: "ZR-999111",
      displayName: "Bob",
      email: "bob@example.com",
      plan: "max",
      messagesUsed: 0,
      photosUsed: 0,
      role: "user",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid +1 message & photo usage increment
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      messagesUsed: 1,
      photosUsed: 1,
      updatedAt: pastTime(1000),
    })
  );

  // Cannot reset usage back to 0
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      messagesUsed: 0,
      updatedAt: pastTime(500),
    })
  );

  // Cannot jump usage by +2
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      messagesUsed: 3,
      updatedAt: pastTime(500),
    })
  );

  // Cannot self-upgrade plan
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      plan: "max",
      updatedAt: pastTime(500),
    })
  );

  // Cannot modify customId or role
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      customId: "ZR-000001",
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: pastTime(500),
    })
  );
});

test("Cross-user PII read and listing are denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      customId: "ZR-222333",
      displayName: "Bob",
      email: "bob@example.com",
      plan: "free",
      messagesUsed: 0,
      photosUsed: 0,
      role: "user",
      createdAt: pastTime(10000),
      updatedAt: pastTime(10000),
    });
    await db.collection("user_ids").doc("ZR-222333").set({
      userId: BOB_UID,
      customId: "ZR-222333",
      createdAt: pastTime(10000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("user_ids").doc("ZR-222333").get());
  await assertFails(aliceDb.collection("user_ids").get());
});

test("Email spoofing with unverified admin email is rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      customId: "ZR-555666",
      displayName: "Alice",
      email: "alice@example.com",
      plan: "free",
      messagesUsed: 5,
      photosUsed: 2,
      role: "user",
      createdAt: pastTime(10000),
      updatedAt: pastTime(10000),
    });
  });

  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(spoofDb.collection("users").get());
  await assertFails(
    spoofDb.collection("users").doc(ALICE_UID).update({
      plan: "max",
      updatedAt: pastTime(1000),
    })
  );
});

test("Verified admin can list users, look up by Special ID, activate plans, and reset limits", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      customId: "ZR-777888",
      displayName: "Alice",
      email: "alice@example.com",
      plan: "free",
      messagesUsed: 25,
      photosUsed: 5,
      role: "user",
      createdAt: pastTime(10000),
      updatedAt: pastTime(10000),
    });
    await db.collection("user_ids").doc("ZR-777888").set({
      userId: ALICE_UID,
      customId: "ZR-777888",
      createdAt: pastTime(10000),
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(adminDb.collection("user_ids").doc("ZR-777888").get());
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      plan: "pro",
      messagesUsed: 0,
      photosUsed: 0,
      planExpiresAt: new Date(Date.now() + 30 * 86400 * 1000),
      updatedAt: pastTime(500),
    })
  );
});
