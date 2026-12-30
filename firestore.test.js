const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const MALLORY_UID = "mallory_789";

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("publicProfiles").limit(10).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("private").doc("profile").get());
  await assertFails(unauth.collection("statuses").limit(10).get());
  await assertFails(unauth.collection("calls").where("participantUids", "array-contains", ALICE_UID).get());
});

test("Public profiles isolate PII and enforce ownership + query limit", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("publicProfiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      displayNameLower: "alice",
      about: "Hey there!",
      publicKey: "PUB_KEY_ALICE",
      online: true,
      lastSeen: past,
      updatedAt: past,
    })
  );

  // Reject PII leak (email field forbidden on publicProfiles)
  await assertFails(
    alice.collection("publicProfiles").doc(ALICE_UID).update({
      email: "alice@gmail.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject cross-user edit
  await assertFails(
    bob.collection("publicProfiles").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Directory scraping is blocked (discover via exact @username lookup instead)
  await assertFails(bob.collection("publicProfiles").limit(50).get());
  await assertFails(bob.collection("publicProfiles").get());
});

test("Usernames are strictly unique, lowercase valid format, non-listable, and owner-controlled", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Invalid usernames fail (uppercase, too short, symbols)
  await assertFails(
    alice.collection("usernames").doc("Alice").set({
      uid: ALICE_UID, displayName: "Alice", publicKey: "PK_A", createdAt: past,
    })
  );
  await assertFails(
    alice.collection("usernames").doc("ab").set({
      uid: ALICE_UID, displayName: "Alice", publicKey: "PK_A", createdAt: past,
    })
  );
  await assertFails(
    alice.collection("usernames").doc("bad-name!").set({
      uid: ALICE_UID, displayName: "Alice", publicKey: "PK_A", createdAt: past,
    })
  );

  // Alice reserves @alice_123
  await assertSucceeds(
    alice.collection("usernames").doc("alice_123").set({
      uid: ALICE_UID, displayName: "Alice", publicKey: "PK_A", createdAt: past,
    })
  );

  // Exact O(1) lookup by Bob succeeds; list scraping fails
  await assertSucceeds(bob.collection("usernames").doc("alice_123").get());
  await assertFails(bob.collection("usernames").limit(10).get());

  // Bob CANNOT hijack or overwrite Alice's username
  await assertFails(
    bob.collection("usernames").doc("alice_123").set({
      uid: BOB_UID, displayName: "Bob", publicKey: "PK_B", createdAt: past,
    })
  );
  await assertFails(bob.collection("usernames").doc("alice_123").delete());

  // Alice can release her old username when renaming
  await assertSucceeds(alice.collection("usernames").doc("alice_123").delete());
  await assertSucceeds(
    bob.collection("usernames").doc("alice_123").set({
      uid: BOB_UID, displayName: "Bob", publicKey: "PK_B", createdAt: past,
    })
  );
});

test("Locked notification tone is permanently immutable once toneLocked is true", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const profileRef = alice.collection("users").doc(ALICE_UID).collection("private").doc("profile");

  await assertSucceeds(
    profileRef.set({
      uid: ALICE_UID,
      email: "alice@gmail.com",
      darkMode: true,
      toneLocked: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Bob cannot read Alice's private profile (email PII isolation)
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("private").doc("profile").get()
  );

  // Alice locks her tone once
  await assertSucceeds(
    profileRef.update({
      toneLocked: true,
      lockedToneKey: "emerald_chime",
      lockedToneTitle: "Emerald Chime",
      lockedToneUri: "baatcheet://tone/emerald_chime",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Dark mode toggle still works while tone is locked
  await assertSucceeds(
    profileRef.update({
      darkMode: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Attempting to unlock or change locked tone MUST fail
  await assertFails(
    profileRef.update({
      toneLocked: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    profileRef.update({
      lockedToneTitle: "Different Tone",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("E2EE chat creation, unlimited members, messages isolation, and call signaling", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const mallory = testEnv.authenticatedContext(MALLORY_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Alice creates a chat room
  await assertSucceeds(
    alice.collection("chats").doc("chat_1").set({
      chatType: "GROUP",
      title: "Family Group",
      createdBy: ALICE_UID,
      safetyNumber: "12345 67890",
      memberCount: 2,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Creator adds Alice and Bob to scalable members subcollection
  await assertSucceeds(
    alice.collection("chats").doc("chat_1").collection("members").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      role: "ADMIN",
      publicKey: "PUB_A",
      typing: false,
      joinedAt: past,
    })
  );
  await assertSucceeds(
    alice.collection("chats").doc("chat_1").collection("members").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "Bob",
      role: "MEMBER",
      publicKey: "PUB_B",
      typing: false,
      joinedAt: past,
    })
  );

  // Non-admin Mallory cannot sneak into the chat
  await assertFails(
    mallory.collection("chats").doc("chat_1").collection("members").doc(MALLORY_UID).set({
      uid: MALLORY_UID,
      displayName: "Mallory",
      role: "MEMBER",
      publicKey: "PUB_M",
      typing: false,
      joinedAt: past,
    })
  );

  // Encrypted message write & read by members succeeds; Mallory blocked
  await assertSucceeds(
    alice.collection("chats").doc("chat_1").collection("messages").doc("msg_1").set({
      senderId: ALICE_UID,
      senderName: "Alice",
      messageType: "TEXT",
      ciphertext: "YWJjZGVm",
      iv: "MTIzNDU2Nzg5MDEy",
      encryptionVersion: "AES-256-GCM",
      status: "SENT",
      starred: false,
      edited: false,
      deletedForAll: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(bob.collection("chats").doc("chat_1").collection("messages").get());
  await assertFails(mallory.collection("chats").doc("chat_1").collection("messages").get());

  // Call signaling scoped to participantUids
  await assertSucceeds(
    alice.collection("calls").doc("call_1").set({
      callerUid: ALICE_UID,
      callerName: "Alice",
      chatId: "chat_1",
      chatTitle: "Family Group",
      callType: "VIDEO",
      status: "RINGING",
      participantUids: [ALICE_UID, BOB_UID],
      durationSeconds: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(bob.collection("calls").where("participantUids", "array-contains", BOB_UID).get());
  await assertFails(mallory.collection("calls").doc("call_1").get());
  await assertSucceeds(
    bob.collection("calls").doc("call_1").update({
      status: "ENDED",
      durationSeconds: 42,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Terminal state lock prevents reopening an ended call
  await assertFails(
    alice.collection("calls").doc("call_1").update({
      status: "CONNECTED",
      durationSeconds: 99,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Regular message cannot be wiped by recipient
  await assertFails(
    bob.collection("chats").doc("chat_1").collection("messages").doc("msg_1").update({
      deletedForAll: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // View-once message CAN be wiped by recipient after seen
  await assertSucceeds(
    alice.collection("chats").doc("chat_1").collection("messages").doc("msg_vo").set({
      senderId: ALICE_UID,
      senderName: "Alice",
      messageType: "TEXT",
      ciphertext: "c2VjcmV0",
      iv: "MTIzNDU2Nzg5MDEy",
      encryptionVersion: "AES-256-GCM",
      status: "DELIVERED",
      starred: false,
      edited: false,
      deletedForAll: false,
      viewOnce: true,
      viewedOnce: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    bob.collection("chats").doc("chat_1").collection("messages").doc("msg_vo").update({
      ciphertext: "dmlld2Vk",
      iv: "MTIzNDU2Nzg5MDEy",
      deletedForAll: true,
      viewedOnce: true,
      status: "READ",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
