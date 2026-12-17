const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write circuits or profiles", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("circuits").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("circuits").doc("circuit_1").set({
      userId: ALICE_UID,
      title: "Unauthorized",
      phaseSystem: "THREE_PHASE_380V",
      components: [],
      wires: [],
      componentCount: 0,
      wireCount: 0,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner can create, update, list, and delete their circuit", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const circuitRef = aliceDb.collection("users").doc(ALICE_UID).collection("circuits").doc("dol_starter_1");

  // Empty subcollection list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("circuits").get());

  // Create valid circuit
  await assertSucceeds(
    circuitRef.set({
      userId: ALICE_UID,
      title: "DOL Motor Starter",
      phaseSystem: "THREE_PHASE_380V",
      components: [
        { id: "c1", type: "AC_CONTACTOR", x: 180.0, y: 260.0, rotation: 0, label: "KM1", activeOn: false, selectorPos: 0, timerSec: 3.0 }
      ],
      wires: [
        { id: "w1", fromCompId: "POWER_BUS", fromTermId: "L1", toCompId: "c1", toTermId: "1L1", colorHex: 4287317267, peStripe: false }
      ],
      componentCount: 1,
      wireCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt succeeds
  await assertSucceeds(
    circuitRef.update({
      title: "DOL Starter v2",
      phaseSystem: "THREE_PHASE_380V",
      components: [],
      wires: [],
      componentCount: 0,
      wireCount: 0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // List succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("circuits").get());

  // Reject ghost field or @DocumentId 'id' field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("circuits").doc("circuit_bad").set({
      id: "circuit_bad",
      userId: ALICE_UID,
      title: "Bad",
      phaseSystem: "THREE_PHASE_380V",
      components: [],
      wires: [],
      componentCount: 0,
      wireCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    circuitRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Delete succeeds
  await assertSucceeds(circuitRef.delete());
});

test("Cross-user isolation blocks Bob from reading or writing Alice's circuits", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(ALICE_UID).collection("circuits").doc("c_secret").set({
      userId: ALICE_UID,
      title: "Secret Circuit",
      phaseSystem: "SINGLE_PHASE_220V",
      components: [],
      wires: [],
      componentCount: 0,
      wireCount: 0,
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("circuits").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("circuits").doc("c_secret").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("circuits").doc("c_secret").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("circuits").doc("c_secret").delete());
});
