const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";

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

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function validProfile(uid) {
  const now = pastDate(5000);
  return {
    userId: uid,
    displayName: "Alice",
    dailyGoalMinutes: 120,
    autoDndEnabled: true,
    strictFocusEnabled: true,
    keepScreenOn: true,
    defaultSoundscape: "BROWN_NOISE",
    createdAt: now,
    updatedAt: now,
  };
}

function validTask(uid) {
  const now = pastDate(5000);
  return {
    userId: uid,
    title: "Finish Calculus Chapter 4 problems",
    subject: "Mathematics",
    priority: "HIGH",
    estimatedBlocks: 3,
    completedBlocks: 0,
    completed: false,
    createdAt: now,
    updatedAt: now,
  };
}

function validSession(uid, withTaskTitle = true) {
  const now = pastDate(5000);
  const payload = {
    userId: uid,
    subject: "Mathematics",
    mode: "POMODORO",
    plannedMinutes: 25,
    actualMinutes: 25,
    distractionCount: 0,
    completedFull: true,
    createdAt: now,
    updatedAt: now,
  };
  if (withTaskTitle) {
    payload.taskTitle = "Finish Calculus Chapter 4 problems";
  }
  return payload;
}

function validThought(uid) {
  const now = pastDate(5000);
  return {
    userId: uid,
    content: "Check bus schedule after class",
    resolved: false,
    createdAt: now,
    updatedAt: now,
  };
}

// --- UNAUTHENTICATED DENIAL ---

test("Unauthenticated user cannot read or write any QuietDesk collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("parking_lot").get()
  );
});

// --- USER PROFILE TESTS ---

test("Owner can create, read, and update UserProfile; shadow & future-timestamp writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validProfile(ALICE_UID)));
  await assertSucceeds(profileRef.get());

  // Partial update of preferences succeeds
  await assertSucceeds(
    profileRef.update({
      dailyGoalMinutes: 180,
      defaultSoundscape: "SOFT_RAIN",
      updatedAt: pastDate(1000),
    })
  );

  // Immutable createdAt change fails
  await assertFails(
    profileRef.update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Ghost / shadow field fails
  await assertFails(
    profileRef.update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Invalid soundscape enum fails
  await assertFails(
    profileRef.update({
      defaultSoundscape: "LOFI_YOUTUBE",
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp fails
  await assertFails(
    profileRef.update({
      dailyGoalMinutes: 90,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Root users list query is blocked
  await assertFails(aliceDb.collection("users").get());
});

// --- STUDY TASKS TESTS ---

test("Owner can create, list, toggle, increment blocks, edit, and delete StudyTasks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tasksCol = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");

  // Empty subcollection list query succeeds
  await assertSucceeds(tasksCol.get());

  const taskRef = tasksCol.doc("task_calc_1");
  await assertSucceeds(taskRef.set(validTask(ALICE_UID)));
  await assertSucceeds(tasksCol.get());

  // Toggle completed
  await assertSucceeds(
    taskRef.update({
      completed: true,
      updatedAt: pastDate(1000),
    })
  );

  // Increment completedBlocks
  await assertSucceeds(
    taskRef.update({
      completedBlocks: 1,
      updatedAt: pastDate(900),
    })
  );

  // Reject extra @DocumentId 'id' field on create
  await assertFails(
    tasksCol.doc("task_bad_id").set({
      ...validTask(ALICE_UID),
      id: "task_bad_id",
    })
  );

  // Reject invalid priority enum
  await assertFails(
    tasksCol.doc("task_bad_prio").set({
      ...validTask(ALICE_UID),
      priority: "URGENT",
    })
  );

  // Reject oversized title (>140 chars)
  await assertFails(
    tasksCol.doc("task_huge").set({
      ...validTask(ALICE_UID),
      title: "A".repeat(141),
    })
  );

  // Reject userId spoofing
  await assertFails(
    tasksCol.doc("task_spoof").set(validTask(BOB_UID))
  );

  await assertSucceeds(taskRef.delete());
});

// --- STUDY SESSIONS TESTS ---

test("Owner can create, list, and delete StudySessions; sessions are immutable once created", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sessionsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("sessions");

  // Create with optional taskTitle
  await assertSucceeds(
    sessionsCol.doc("sess_1").set(validSession(ALICE_UID, true))
  );

  // Create without optional taskTitle (omitted when null in Kotlin)
  await assertSucceeds(
    sessionsCol.doc("sess_2").set(validSession(ALICE_UID, false))
  );

  // List query matching Kotlin repository
  await assertSucceeds(sessionsCol.get());

  // Sessions are immutable audit logs (update must fail)
  await assertFails(
    sessionsCol.doc("sess_1").update({
      actualMinutes: 200,
      updatedAt: pastDate(500),
    })
  );

  // Invalid mode rejected
  await assertFails(
    sessionsCol.doc("sess_bad").set({
      ...validSession(ALICE_UID, false),
      mode: "MARATHON",
    })
  );

  await assertSucceeds(sessionsCol.doc("sess_1").delete());
});

// --- DISTRACTION PARKING LOT TESTS ---

test("Owner can create, list, resolve, edit, and delete ParkedThoughts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const lotCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("parking_lot");

  await assertSucceeds(lotCol.get());
  const thoughtRef = lotCol.doc("thought_1");
  await assertSucceeds(thoughtRef.set(validThought(ALICE_UID)));

  // Resolve thought
  await assertSucceeds(
    thoughtRef.update({
      resolved: true,
      updatedAt: pastDate(1000),
    })
  );

  // Edit thought content
  await assertSucceeds(
    thoughtRef.update({
      content: "Check evening bus schedule at 6pm",
      updatedAt: pastDate(900),
    })
  );

  // Oversized content fails
  await assertFails(
    thoughtRef.update({
      content: "X".repeat(241),
      updatedAt: pastDate(800),
    })
  );

  await assertSucceeds(thoughtRef.delete());
});

// --- CROSS-USER ISOLATION TESTS ---

test("Cross-user access is strictly denied across all QuietDesk collections", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("users").doc(BOB_UID).set(validProfile(BOB_UID));
    await adminDb
      .collection("users")
      .doc(BOB_UID)
      .collection("tasks")
      .doc("bob_t1")
      .set(validTask(BOB_UID));
    await adminDb
      .collection("users")
      .doc(BOB_UID)
      .collection("sessions")
      .doc("bob_s1")
      .set(validSession(BOB_UID, false));
    await adminDb
      .collection("users")
      .doc(BOB_UID)
      .collection("parking_lot")
      .doc("bob_p1")
      .set(validThought(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .update({ dailyGoalMinutes: 10, updatedAt: pastDate(500) })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("tasks").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("tasks")
      .doc("bob_t1")
      .delete()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("sessions").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("parking_lot").get()
  );
});
