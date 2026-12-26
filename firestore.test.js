const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";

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

function validQaPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    question: "Tell me about the history and culture of Pakistan.",
    bestAnswer: "Pakistan has a rich heritage shaped by the Indus Valley Civilization.",
    topic: "Pakistan",
    source: "TOPIC_RESEARCH",
    notes: "Use confident pacing and specific examples.",
    urduSource: "",
    practiceCount: 0,
    lastScore: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validSessionPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Pakistan Research Interview",
    mode: "TOPIC_RESEARCH",
    topic: "Pakistan",
    questionCount: 1,
    averageScore: 8,
    summary: "Discussed geography, economy, and cultural milestones.",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMessagePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    role: "TEACHER",
    text: "Great effort! Let us refine your tense usage.",
    correctedText: "I have lived in Lahore for five years.",
    mistakes: ["'I am living here since five years' should be 'I have lived here for five years'."],
    improvementTip: "Use present perfect with 'for' to describe duration up to now.",
    bestAnswer: "I have lived in Lahore for five years, where I developed strong teamwork skills.",
    nextQuestion: "What makes Lahore's culture unique?",
    urduTranslation: "",
    score: 8,
    groundingSources: ["Pakistan - Wikipedia|https://en.wikipedia.org/wiki/Pakistan"],
    createdAt: now,
    ...overrides,
  };
}

test("Unauthenticated users are denied all reads and writes", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("saved_qa").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("saved_qa").doc("qa_1").set(validQaPayload(ALICE_UID))
  );
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("sessions").get());
});

test("Owner can CRUD saved_qa and partial-update preserving createdAt", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = alice.collection("users").doc(ALICE_UID).collection("saved_qa").doc("qa_1");
  await assertSucceeds(ref.set(validQaPayload(ALICE_UID)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("saved_qa").get());
  await assertSucceeds(
    ref.update({
      practiceCount: 1,
      lastScore: 9,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject immutable createdAt mutation
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  // Reject ghost field on create
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("saved_qa").doc("qa_ghost").set(
      validQaPayload(ALICE_UID, { id: "qa_ghost" })
    )
  );
  await assertSucceeds(ref.delete());
});

test("Cross-user isolation blocks Bob from reading or writing Alice data", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("saved_qa").doc("qa_1").set(validQaPayload(ALICE_UID))
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("saved_qa").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("saved_qa").doc("qa_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("saved_qa").doc("qa_1").delete());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("sessions").doc("s1").set(validSessionPayload(BOB_UID))
  );
});

test("Sessions and append-only messages enforce schema and bounds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sessionRef = alice.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1");
  await assertSucceeds(sessionRef.set(validSessionPayload(ALICE_UID)));

  const msgRef = sessionRef.collection("messages").doc("msg_1");
  await assertSucceeds(msgRef.set(validMessagePayload(ALICE_UID)));
  await assertSucceeds(sessionRef.collection("messages").get());

  // Messages are append-only (no update)
  await assertFails(msgRef.update({ text: "tampered" }));

  // Reject future timestamp
  await assertFails(
    sessionRef.collection("messages").doc("msg_future").set(
      validMessagePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );

  // Reject score > 10
  await assertFails(
    sessionRef.collection("messages").doc("msg_score").set(
      validMessagePayload(ALICE_UID, { score: 15 })
    )
  );

  await assertSucceeds(msgRef.delete());
  await assertSucceeds(sessionRef.delete());
});
