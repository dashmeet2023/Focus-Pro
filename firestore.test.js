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

function validQuizResult(uid, score = 4, total = 5) {
  return {
    userId: uid,
    subject: "Mathematics",
    score,
    total,
    createdAt: pastDate(5000),
  };
}

function validRoom(hostId, overrides = {}) {
  return {
    hostId,
    hostName: "Alice",
    focusMinutes: 25,
    status: "WAITING",
    startAt: null,
    createdAt: pastDate(5000),
    memberUids: [hostId],
    ...overrides,
  };
}

function validRoomMember(uid, displayName = "Alice", state = "WAITING") {
  const now = pastDate(5000);
  return {
    userId: uid,
    displayName,
    state,
    lastSeen: now,
    joinedAt: now,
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
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("quizResults").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("quizResults")
      .doc("q_unauth")
      .set(validQuizResult(ALICE_UID))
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

// --- AI RECALL QUIZ RESULTS TESTS ---

test("Owner can create, list, and delete QuizResults; updates and invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const quizCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("quizResults");

  // Empty list query succeeds
  await assertSucceeds(quizCol.get());

  // Valid scores 0 and 5 succeed
  const q1 = quizCol.doc("quiz_1");
  await assertSucceeds(q1.set(validQuizResult(ALICE_UID, 4, 5)));
  await assertSucceeds(quizCol.doc("quiz_zero").set(validQuizResult(ALICE_UID, 0, 5)));
  await assertSucceeds(quizCol.doc("quiz_perfect").set(validQuizResult(ALICE_UID, 5, 5)));
  await assertSucceeds(quizCol.get());

  // Updates are strictly disallowed (immutable score log)
  await assertFails(q1.update({ score: 5 }));

  // Score out of bounds (<0 or >5) rejected
  await assertFails(quizCol.doc("quiz_neg").set(validQuizResult(ALICE_UID, -1, 5)));
  await assertFails(quizCol.doc("quiz_high").set(validQuizResult(ALICE_UID, 6, 5)));

  // Total != 5 rejected
  await assertFails(quizCol.doc("quiz_total").set(validQuizResult(ALICE_UID, 3, 4)));

  // Extra shadow field rejected
  await assertFails(
    quizCol.doc("quiz_shadow").set({
      ...validQuizResult(ALICE_UID, 4, 5),
      bonus: true,
    })
  );

  // Future timestamp rejected
  await assertFails(
    quizCol.doc("quiz_future").set({
      ...validQuizResult(ALICE_UID, 4, 5),
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // UserId spoofing rejected
  await assertFails(quizCol.doc("quiz_spoof").set(validQuizResult(BOB_UID, 4, 5)));

  await assertSucceeds(q1.delete());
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
    await adminDb
      .collection("users")
      .doc(BOB_UID)
      .collection("quizResults")
      .doc("bob_q1")
      .set(validQuizResult(BOB_UID, 5, 5));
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
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("quizResults").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("quizResults")
      .doc("bob_q1")
      .delete()
  );
});

// --- GROUP STUDY ROOMS TESTS ---

test("Group Study Rooms: unauthenticated access and listing rooms are strictly denied", async () => {
  const code = "K7M4PQ";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("rooms").doc(code).set(validRoom(ALICE_UID));
    await db
      .collection("rooms")
      .doc(code)
      .collection("members")
      .doc(ALICE_UID)
      .set(validRoomMember(ALICE_UID, "Alice", "WAITING"));
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("rooms").doc(code).get());
  await assertFails(unauthDb.collection("rooms").get());
  await assertFails(unauthDb.collection("rooms").doc(code).set(validRoom(ALICE_UID)));
  await assertFails(
    unauthDb.collection("rooms").doc(code).collection("members").get()
  );

  // Any signed-in user can get a room by exact valid code, but CANNOT list rooms
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("rooms").doc(code).get());
  await assertFails(bobDb.collection("rooms").get());

  // Non-member CANNOT read the members subcollection (get or list)
  await assertFails(
    bobDb.collection("rooms").doc(code).collection("members").get()
  );
  await assertFails(
    bobDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID).get()
  );
});

test("Group Study Rooms: only host can create, start, or end a room; invalid codes and bounds fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const code = "AB23CD";

  // Confusing chars (O, I, L, 0, 1) or wrong length fail
  await assertFails(aliceDb.collection("rooms").doc("ABC01O").set(validRoom(ALICE_UID)));
  await assertFails(aliceDb.collection("rooms").doc("SHORT").set(validRoom(ALICE_UID)));

  // Out-of-bounds focusMinutes (<5 or >180) fail
  await assertFails(
    aliceDb.collection("rooms").doc(code).set(validRoom(ALICE_UID, { focusMinutes: 4 }))
  );
  await assertFails(
    aliceDb.collection("rooms").doc(code).set(validRoom(ALICE_UID, { focusMinutes: 181 }))
  );

  // Spoofing another hostId fails
  await assertFails(
    bobDb.collection("rooms").doc(code).set(validRoom(ALICE_UID))
  );

  // Host creates room + own member doc in a single batch
  const createBatch = aliceDb.batch();
  createBatch.set(aliceDb.collection("rooms").doc(code), validRoom(ALICE_UID));
  createBatch.set(
    aliceDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID),
    validRoomMember(ALICE_UID, "Alice", "WAITING")
  );
  await assertSucceeds(createBatch.commit());

  // Non-host CANNOT start or end the room
  await assertFails(
    bobDb.collection("rooms").doc(code).update({
      status: "RUNNING",
      startAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(code).update({
      status: "ENDED",
    })
  );

  // Host starts the room (WAITING -> RUNNING with startAt)
  await assertSucceeds(
    aliceDb.collection("rooms").doc(code).update({
      status: "RUNNING",
      startAt: pastDate(1000),
    })
  );

  // Host cannot change immutable focusMinutes or hostId
  await assertFails(
    aliceDb.collection("rooms").doc(code).update({
      focusMinutes: 90,
    })
  );

  // Host ends the room (RUNNING -> ENDED)
  await assertSucceeds(
    aliceDb.collection("rooms").doc(code).update({
      status: "ENDED",
    })
  );

  // Room deletion is blocked
  await assertFails(aliceDb.collection("rooms").doc(code).delete());
});

test("Group Study Rooms: member joins, reads members, updates only own doc, and max 20 members is enforced", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const code = "H9X4W2";

  // Host creates room + member doc
  const initBatch = aliceDb.batch();
  initBatch.set(aliceDb.collection("rooms").doc(code), validRoom(ALICE_UID));
  initBatch.set(
    aliceDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID),
    validRoomMember(ALICE_UID, "Alice", "WAITING")
  );
  await assertSucceeds(initBatch.commit());

  // Bob joins atomically: adds own UID to memberUids and creates own member doc
  const joinBatch = bobDb.batch();
  joinBatch.update(bobDb.collection("rooms").doc(code), {
    memberUids: [ALICE_UID, BOB_UID],
  });
  joinBatch.set(
    bobDb.collection("rooms").doc(code).collection("members").doc(BOB_UID),
    validRoomMember(BOB_UID, "Bob", "WAITING")
  );
  await assertSucceeds(joinBatch.commit());

  // Now Bob IS a member and can list/get members
  await assertSucceeds(
    bobDb.collection("rooms").doc(code).collection("members").get()
  );

  // Bob can update ONLY his own member doc (valid transitions: WAITING -> FOCUSING -> QUIT)
  await assertSucceeds(
    bobDb.collection("rooms").doc(code).collection("members").doc(BOB_UID).update({
      state: "FOCUSING",
      lastSeen: pastDate(800),
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(code).collection("members").doc(BOB_UID).update({
      state: "QUIT",
      lastSeen: pastDate(500),
    })
  );

  // Alice transitions WAITING -> FOCUSING -> DONE
  await assertSucceeds(
    aliceDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID).update({
      state: "FOCUSING",
      lastSeen: pastDate(700),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID).update({
      state: "DONE",
      lastSeen: pastDate(300),
    })
  );

  // Bob CANNOT write or update Alice's member doc
  await assertFails(
    bobDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID).update({
      state: "QUIT",
      lastSeen: pastDate(200),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID).delete()
  );

  // Max 20 members enforcement: seed a room with 19 members, 20th succeeds, 21st fails
  const fullCode = "M8N7P6";
  const nineteenUids = Array.from({ length: 19 }, (_, idx) => `member_${idx + 1}`);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc(fullCode).set(
      validRoom("member_1", { memberUids: nineteenUids })
    );
  });

  // 20th member succeeds
  const user20 = "member_20";
  const db20 = testEnv.authenticatedContext(user20).firestore();
  const batch20 = db20.batch();
  batch20.update(db20.collection("rooms").doc(fullCode), {
    memberUids: [...nineteenUids, user20],
  });
  batch20.set(
    db20.collection("rooms").doc(fullCode).collection("members").doc(user20),
    validRoomMember(user20, "Student 20", "WAITING")
  );
  await assertSucceeds(batch20.commit());

  // 21st member fails (both room update and direct member doc creation)
  const user21 = "member_21";
  const db21 = testEnv.authenticatedContext(user21).firestore();
  const batch21 = db21.batch();
  batch21.update(db21.collection("rooms").doc(fullCode), {
    memberUids: [...nineteenUids, user20, user21],
  });
  batch21.set(
    db21.collection("rooms").doc(fullCode).collection("members").doc(user21),
    validRoomMember(user21, "Student 21", "WAITING")
  );
  await assertFails(batch21.commit());

  await assertFails(
    db21
      .collection("rooms")
      .doc(fullCode)
      .collection("members")
      .doc(user21)
      .set(validRoomMember(user21, "Student 21", "WAITING"))
  );
});

test("Group Study Rooms: member state transitions are strictly enforced and QUIT/DONE are final", async () => {
  const code = "T7R5K3";
  const CHARLIE_UID = "charlie_student_3";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("rooms")
      .doc(code)
      .set(validRoom(ALICE_UID, { memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID] }));
    const membersCol = db.collection("rooms").doc(code).collection("members");
    await membersCol.doc(ALICE_UID).set(validRoomMember(ALICE_UID, "Alice", "WAITING"));
    await membersCol.doc(BOB_UID).set(validRoomMember(BOB_UID, "Bob", "WAITING"));
    await membersCol.doc(CHARLIE_UID).set(validRoomMember(CHARLIE_UID, "Charlie", "WAITING"));
  });

  const aliceMemberRef = aliceDb.collection("rooms").doc(code).collection("members").doc(ALICE_UID);
  const bobMemberRef = bobDb.collection("rooms").doc(code).collection("members").doc(BOB_UID);
  const charlieMemberRef = charlieDb.collection("rooms").doc(code).collection("members").doc(CHARLIE_UID);

  // WAITING -> DONE is forbidden
  await assertFails(
    aliceMemberRef.update({ state: "DONE", lastSeen: pastDate(900) })
  );

  // WAITING -> QUIT (leaving) is allowed
  await assertSucceeds(
    charlieMemberRef.update({ state: "QUIT", lastSeen: pastDate(900) })
  );

  // WAITING -> FOCUSING is allowed
  await assertSucceeds(
    aliceMemberRef.update({ state: "FOCUSING", lastSeen: pastDate(800) })
  );
  await assertSucceeds(
    bobMemberRef.update({ state: "FOCUSING", lastSeen: pastDate(800) })
  );

  // FOCUSING -> WAITING is forbidden
  await assertFails(
    aliceMemberRef.update({ state: "WAITING", lastSeen: pastDate(700) })
  );

  // FOCUSING -> DONE is allowed (Alice), FOCUSING -> QUIT is allowed (Bob)
  await assertSucceeds(
    aliceMemberRef.update({ state: "DONE", lastSeen: pastDate(600) })
  );
  await assertSucceeds(
    bobMemberRef.update({ state: "QUIT", lastSeen: pastDate(600) })
  );

  // DONE is final: cannot transition to QUIT, FOCUSING, or WAITING, and cannot change displayName
  await assertFails(aliceMemberRef.update({ state: "QUIT", lastSeen: pastDate(400) }));
  await assertFails(aliceMemberRef.update({ state: "FOCUSING", lastSeen: pastDate(400) }));
  await assertFails(aliceMemberRef.update({ state: "WAITING", lastSeen: pastDate(400) }));
  await assertFails(aliceMemberRef.update({ displayName: "Alice Renamed", lastSeen: pastDate(400) }));
  // Only lastSeen may change when DONE
  await assertSucceeds(aliceMemberRef.update({ lastSeen: pastDate(300) }));

  // QUIT is final: cannot transition to DONE, FOCUSING, or WAITING, and cannot change displayName
  await assertFails(bobMemberRef.update({ state: "DONE", lastSeen: pastDate(400) }));
  await assertFails(bobMemberRef.update({ state: "FOCUSING", lastSeen: pastDate(400) }));
  await assertFails(bobMemberRef.update({ state: "WAITING", lastSeen: pastDate(400) }));
  await assertFails(bobMemberRef.update({ displayName: "Bob Renamed", lastSeen: pastDate(400) }));
  // Only lastSeen may change when QUIT
  await assertSucceeds(bobMemberRef.update({ lastSeen: pastDate(300) }));
});
