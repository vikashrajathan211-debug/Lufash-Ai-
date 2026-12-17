const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_director_1";
const BOB_UID = "bob_director_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validCreatePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Cyberpunk Alleyway",
    mode: "TEXT_TO_VIDEO",
    prompt: "Slow dolly shot through a neon-lit rain-soaked alleyway at night, anamorphic bokeh.",
    cameraMotion: "Slow Dolly In",
    characterMotion: "Walks Toward Camera",
    lightingStyle: "Cyberpunk Neon Rain",
    durationSec: 8,
    aspectRatio: "16:9",
    resolution: "1080p",
    qualityPreset: "HIGH",
    modelId: "lufash-1.0",
    status: "WAITING",
    enhancedPromptApproved: false,
    referenceCount: 0,
    hasFirstFrame: false,
    hasLastFrame: false,
    savedToLibrary: true,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write creations", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("creations").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("creations")
      .doc("job_1")
      .set(validCreatePayload(ALICE_UID))
  );
});

test("Owner can list, create, progress job, update metadata, and delete creation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("creations");

  // Empty list succeeds
  await assertSucceeds(col.get());

  // Create succeeds
  await assertSucceeds(col.doc("job_1").set(validCreatePayload(ALICE_UID)));

  // Progress update: WAITING -> PROCESSING
  await assertSucceeds(
    col.doc("job_1").update({
      status: "PROCESSING",
      operationName: "job_backend_123",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Progress update: PROCESSING -> COMPLETED with verified videoFileId & QC evaluation
  await assertSucceeds(
    col.doc("job_1").update({
      status: "COMPLETED",
      videoFileId: "vid_verified_001",
      remoteVideoUri: "https://lufash-engine.example.com/v1/videos/jobs/job_backend_123/output",
      localFilePath: "/data/user/0/com.aistudio.cineforge.xrmkvt/files/videos/job_1.mp4",
      qualityScore: 88,
      qualitySummary: "Sharp framing and smooth dolly progression.",
      retryCount: 0,
      brainPlanSummary: "3-beat dolly plan with neon rain continuity.",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock: cannot revert COMPLETED back to QUEUED
  await assertFails(
    col.doc("job_1").update({
      status: "QUEUED",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Metadata update still allowed on COMPLETED creation
  await assertSucceeds(
    col.doc("job_1").update({
      title: "Neon Rain Final Cut",
      savedToLibrary: true,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cannot mutate prompt or createdAt
  await assertFails(
    col.doc("job_1").update({
      prompt: "Tampered prompt",
      updatedAt: new Date(Date.now() - 50),
    })
  );

  // Delete by owner succeeds
  await assertSucceeds(col.doc("job_1").delete());
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("creations")
      .doc("bob_job_1")
      .set(validCreatePayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobCol = aliceDb.collection("users").doc(BOB_UID).collection("creations");

  await assertFails(bobCol.get());
  await assertFails(bobCol.doc("bob_job_1").get());
  await assertFails(bobCol.doc("bob_job_1").update({ title: "Stolen", updatedAt: new Date(Date.now() - 500) }));
  await assertFails(bobCol.doc("bob_job_1").delete());
  await assertFails(bobCol.doc("alice_inject").set(validCreatePayload(ALICE_UID)));
});

test("Validation rejects malformed fields, ghost keys, id field, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("creations");

  // Reject @DocumentId `id` inside payload
  await assertFails(col.doc("job_bad_id").set(validCreatePayload(ALICE_UID, { id: "job_bad_id" })));

  // Reject ghost field
  await assertFails(col.doc("job_ghost").set(validCreatePayload(ALICE_UID, { isAdmin: true })));

  // Reject future timestamp
  await assertFails(
    col.doc("job_future").set(validCreatePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject invalid mode & aspect ratio
  await assertFails(col.doc("job_mode").set(validCreatePayload(ALICE_UID, { mode: "INVALID_MODE" })));
  await assertFails(col.doc("job_ratio").set(validCreatePayload(ALICE_UID, { aspectRatio: "4:3" })));

  // Reject referenceCount > 6
  await assertFails(col.doc("job_refs").set(validCreatePayload(ALICE_UID, { referenceCount: 7 })));

  // Accept optional negativePrompt and Omni Reference metadata
  await assertSucceeds(
    col.doc("job_omni_ok").set(
      validCreatePayload(ALICE_UID, {
        referenceCount: 5,
        negativePrompt: "blurry, watermark, distorted hands",
        cameraAngle: "Low Angle",
        environmentStyle: "Cyberpunk Rain",
        visualEffects: "Anamorphic Lens Flare",
        motionInstructions: "Smooth 24fps Tracking",
      })
    )
  );
});

test("Memory System enforces owner isolation and valid entry schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const aliceMem = aliceDb.collection("users").doc(ALICE_UID).collection("memory");
  const validMem = {
    userId: ALICE_UID,
    category: "STYLE",
    summary: "Anamorphic neon rain with slow dolly push-in",
    modelId: "veo-3.1-generate-preview",
    qualityScore: 91,
    createdAt: new Date(Date.now() - 1000),
  };

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("memory").get());
  await assertSucceeds(aliceMem.doc("mem_1").set(validMem));
  await assertSucceeds(aliceMem.get());

  // Cross-user read/write/delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memory").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memory").doc("mem_1").delete());

  // Reject invalid quality score > 100 or ghost key
  await assertFails(aliceMem.doc("mem_bad").set({ ...validMem, qualityScore: 105 }));
  await assertFails(aliceMem.doc("mem_ghost").set({ ...validMem, extra: true }));

  // Owner can delete memory
  await assertSucceeds(aliceMem.doc("mem_1").delete());
});
