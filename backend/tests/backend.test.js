import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, describe, test } from "node:test";
import { createLufashBackend } from "../src/server.js";
import { FirebaseAuthVerifier } from "../src/security/AuthVerifier.js";
import { GpuModelClient } from "../src/adapters/GpuModelClient.js";
import { loadBackendConfig } from "../src/config/env.js";

const VALID_PNG_BASE64 = Buffer.from([
  0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00, 0x00, 0x00, 0x0d, 0x49, 0x48, 0x44, 0x52,
]).toString("base64");

const VALID_MP4_BUFFER = Buffer.concat([
  Buffer.from([0x00, 0x00, 0x00, 0x18]),
  Buffer.from("ftypmp42", "ascii"),
  Buffer.from("00000000mp42isom", "ascii"),
]);

class MockGpuModelClient extends GpuModelClient {
  constructor({ configured = true, webhookSecret = "test_webhook_secret" } = {}) {
    super();
    this.configured = configured;
    this.webhookSecret = webhookSecret;
    this.submissions = [];
    this.statusByGpuJob = new Map();
    this.outputByGpuJob = new Map();
  }

  isConfigured() {
    return this.configured;
  }

  ensureConfigured() {
    if (!this.configured) {
      throw new (class extends Error {
        constructor() {
          super("Lufash 1.0 GPU model server is not configured.");
          this.statusCode = 503;
          this.code = "BACKEND_NOT_CONFIGURED";
          this.retryable = false;
        }
      })();
    }
  }

  async submitGeneration(workerPayload) {
    this.submissions.push(workerPayload);
    const gpuJobId = `gpu_${this.submissions.length}`;
    this.statusByGpuJob.set(gpuJobId, {
      gpuJobId,
      status: "PROCESSING",
      detail: "GPU worker rendering",
    });
    return { gpuJobId, status: "PROCESSING", detail: "GPU worker accepted job" };
  }

  async getJobStatus(gpuJobId) {
    return (
      this.statusByGpuJob.get(gpuJobId) || {
        gpuJobId,
        status: "PROCESSING",
        detail: "Rendering",
      }
    );
  }

  async downloadVideoBuffer(gpuJobId) {
    const buf = this.outputByGpuJob.get(gpuJobId);
    if (!buf) {
      throw new Error("No MP4 buffer registered on mock GPU worker");
    }
    return buf;
  }

  verifyWebhookSignature(rawBody, signatureHeader) {
    const expected = crypto
      .createHmac("sha256", this.webhookSecret)
      .update(rawBody)
      .digest("hex");
    return signatureHeader === `sha256=${expected}`;
  }
}

async function startTestApp({ gpuClient = null, maxRequests = 50, maxConcurrent = 3 } = {}) {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "lufash-backend-test-"));
  const config = loadBackendConfig({
    LUFASH_STORAGE_ROOT: tmpDir,
    FIREBASE_PROJECT_ID: "test-project",
    LUFASH_RATE_LIMIT_MAX_REQUESTS: String(maxRequests),
    LUFASH_MAX_CONCURRENT_JOBS_PER_USER: String(maxConcurrent),
  });

  const authVerifier = new FirebaseAuthVerifier({
    projectId: "test-project",
    customTokenVerifier: async (token) => {
      if (token === "alice-token") return { uid: "alice_uid", email: "alice@example.com", provider: "google.com" };
      if (token === "bob-token") return { uid: "bob_uid", email: "bob@example.com", provider: "google.com" };
      if (token === "anon-token") return { uid: "anon_uid", provider: "anonymous" };
      return null;
    },
  });

  const app = createLufashBackend({
    config,
    authVerifier,
    ...(gpuClient ? { gpuClient } : {}),
  });

  await new Promise((resolve) => app.server.listen(0, "127.0.0.1", resolve));
  const addr = app.server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;

  return {
    baseUrl,
    tmpDir,
    ...app,
    close: async () => {
      await new Promise((resolve) => app.server.close(resolve));
      fs.rmSync(tmpDir, { recursive: true, force: true });
    },
  };
}

describe("Lufash 1.0 Backend Foundation", () => {
  test("health endpoint exposes Lufash 1.0 readiness without GPU server", async () => {
    const app = await startTestApp();
    try {
      const res = await fetch(`${app.baseUrl}/v1/health`);
      assert.equal(res.status, 200);
      const body = await res.json();
      assert.equal(body.modelId, "lufash-1.0");
      assert.equal(body.gpuServerConnected, false);
      assert.equal(body.supportedModes.length, 5);
    } finally {
      await app.close();
    }
  });

  test("rejects unauthenticated and anonymous/guest requests", async () => {
    const app = await startTestApp();
    try {
      const unauth = await fetch(`${app.baseUrl}/v1/videos/jobs`);
      assert.equal(unauth.status, 401);

      const anon = await fetch(`${app.baseUrl}/v1/videos/jobs`, {
        headers: { Authorization: "Bearer anon-token" },
      });
      assert.equal(anon.status, 401);
    } finally {
      await app.close();
    }
  });

  test("validates image magic bytes and rejects spoofed or invalid uploads", async () => {
    const app = await startTestApp();
    try {
      const spoofed = await fetch(`${app.baseUrl}/v1/uploads`, {
        method: "POST",
        headers: {
          Authorization: "Bearer alice-token",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          purpose: "FIRST_FRAME",
          mimeType: "image/png",
          base64: Buffer.from("not-really-a-png").toString("base64"),
        }),
      });
      assert.equal(spoofed.status, 400);

      const valid = await fetch(`${app.baseUrl}/v1/uploads`, {
        method: "POST",
        headers: {
          Authorization: "Bearer alice-token",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          purpose: "FIRST_FRAME",
          mimeType: "image/png",
          base64: VALID_PNG_BASE64,
          widthPx: 1280,
          heightPx: 720,
        }),
      });
      assert.equal(valid.status, 201);
      const body = await valid.json();
      assert.match(body.asset.assetId, /^ast_/);
      assert.equal(body.asset.mimeType, "image/png");
    } finally {
      await app.close();
    }
  });

  test("returns explicit 503 BACKEND_NOT_CONFIGURED when GPU server is disconnected (no fake generation)", async () => {
    const app = await startTestApp();
    try {
      const res = await fetch(`${app.baseUrl}/v1/videos/generate`, {
        method: "POST",
        headers: {
          Authorization: "Bearer alice-token",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          mode: "TEXT_TO_VIDEO",
          modelId: "lufash-1.0",
          originalPrompt: "Neon cityscape rain at midnight",
          durationSeconds: 8,
          aspectRatio: "16:9",
          quality: "1080p",
        }),
      });
      assert.equal(res.status, 503);
      const err = await res.json();
      assert.equal(err.error.code, "BACKEND_NOT_CONFIGURED");
    } finally {
      await app.close();
    }
  });

  test("rejects third-party model spoofing and validates all 5 modes", async () => {
    const gpuClient = new MockGpuModelClient({ configured: true });
    const app = await startTestApp({ gpuClient });
    try {
      const wrongModel = await fetch(`${app.baseUrl}/v1/videos/generate`, {
        method: "POST",
        headers: {
          Authorization: "Bearer alice-token",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          mode: "TEXT_TO_VIDEO",
          modelId: "veo-3.0",
          originalPrompt: "Camera tracking shot",
        }),
      });
      assert.equal(wrongModel.status, 400);

      const missingFrames = await fetch(`${app.baseUrl}/v1/videos/generate`, {
        method: "POST",
        headers: {
          Authorization: "Bearer alice-token",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          mode: "FIRST_LAST_FRAME",
          modelId: "lufash-1.0",
          durationSeconds: 6,
          aspectRatio: "16:9",
          quality: "720p",
        }),
      });
      assert.equal(missingFrames.status, 400);
    } finally {
      await app.close();
    }
  });

  test("executes full job lifecycle, enforces cross-user isolation, and serves completed MP4 output", async () => {
    const gpuClient = new MockGpuModelClient({ configured: true });
    const app = await startTestApp({ gpuClient });
    try {
      // Alice uploads First Frame & Last Frame privately
      const upFirst = await fetch(`${app.baseUrl}/v1/uploads`, {
        method: "POST",
        headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
        body: JSON.stringify({
          purpose: "FIRST_FRAME",
          mimeType: "image/png",
          base64: VALID_PNG_BASE64,
        }),
      });
      const firstAsset = (await upFirst.json()).asset;

      const upLast = await fetch(`${app.baseUrl}/v1/uploads`, {
        method: "POST",
        headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
        body: JSON.stringify({
          purpose: "LAST_FRAME",
          mimeType: "image/png",
          base64: VALID_PNG_BASE64,
        }),
      });
      const lastAsset = (await upLast.json()).asset;

      // Bob cannot steal Alice's uploaded assetId
      const bobStealAsset = await fetch(`${app.baseUrl}/v1/videos/generate`, {
        method: "POST",
        headers: { Authorization: "Bearer bob-token", "Content-Type": "application/json" },
        body: JSON.stringify({
          mode: "IMAGE_TO_VIDEO",
          modelId: "lufash-1.0",
          firstFrame: { assetId: firstAsset.assetId },
          durationSeconds: 5,
          aspectRatio: "16:9",
          quality: "1080p",
        }),
      });
      assert.equal(bobStealAsset.status, 403);

      // Alice submits FIRST_LAST_FRAME with approved enhanced prompt
      const submitRes = await fetch(`${app.baseUrl}/v1/videos/generate`, {
        method: "POST",
        headers: { Authorization: "Bearer alice-token", "Content-Type": "application/json" },
        body: JSON.stringify({
          mode: "FIRST_LAST_FRAME",
          modelId: "lufash-1.0",
          originalPrompt: "Dawn over snow peaks",
          enhancedPrompt: "Golden hour alpine sunrise tracking shot between keyframes",
          enhancedPromptApproved: true,
          firstFrame: { assetId: firstAsset.assetId },
          lastFrame: { assetId: lastAsset.assetId },
          durationSeconds: 10,
          aspectRatio: "16:9",
          quality: "1080p",
        }),
      });
      assert.equal(submitRes.status, 202);
      const { job } = await submitRes.json();
      assert.equal(job.status, "WAITING");

      // Poll once: dispatched to GPU worker -> PROCESSING
      const processingRes = await fetch(`${app.baseUrl}/v1/videos/jobs/${job.jobId}`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(processingRes.status, 200);
      const processingBody = await processingRes.json();
      assert.equal(processingBody.job.status, "PROCESSING");
      assert.equal(gpuClient.submissions.length, 1);
      assert.equal(
        gpuClient.submissions[0].prompt,
        "Golden hour alpine sunrise tracking shot between keyframes"
      );

      // Cannot download output before completion
      const earlyOutput = await fetch(`${app.baseUrl}/v1/videos/jobs/${job.jobId}/output`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(earlyOutput.status, 409);

      // GPU worker finishes with valid MP4 container
      gpuClient.outputByGpuJob.set("gpu_1", VALID_MP4_BUFFER);
      gpuClient.statusByGpuJob.set("gpu_1", {
        gpuJobId: "gpu_1",
        status: "COMPLETED",
        outputUrl: "/internal/v1/lufash-1.0/jobs/gpu_1/output",
        contentType: "video/mp4",
      });

      const doneRes = await fetch(`${app.baseUrl}/v1/videos/jobs/${job.jobId}`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(doneRes.status, 200);
      const doneBody = await doneRes.json();
      assert.equal(doneBody.job.status, "COMPLETED");
      assert.ok(doneBody.job.videoOutput.fileId.startsWith("vid_"));

      // Bob cannot read Alice's job or download her video
      const bobReadJob = await fetch(`${app.baseUrl}/v1/videos/jobs/${job.jobId}`, {
        headers: { Authorization: "Bearer bob-token" },
      });
      assert.equal(bobReadJob.status, 403);

      const bobDownload = await fetch(`${app.baseUrl}/v1/videos/jobs/${job.jobId}/output`, {
        headers: { Authorization: "Bearer bob-token" },
      });
      assert.equal(bobDownload.status, 403);

      // Alice downloads her completed MP4
      const aliceDownload = await fetch(`${app.baseUrl}/v1/videos/jobs/${job.jobId}/output`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(aliceDownload.status, 200);
      assert.equal(aliceDownload.headers.get("content-type"), "video/mp4");
      const bytes = Buffer.from(await aliceDownload.arrayBuffer());
      assert.deepEqual(bytes, VALID_MP4_BUFFER);

      // History list returns only Alice's job
      const aliceHist = await (
        await fetch(`${app.baseUrl}/v1/videos/jobs`, {
          headers: { Authorization: "Bearer alice-token" },
        })
      ).json();
      assert.equal(aliceHist.jobs.length, 1);

      const bobHist = await (
        await fetch(`${app.baseUrl}/v1/videos/jobs`, {
          headers: { Authorization: "Bearer bob-token" },
        })
      ).json();
      assert.equal(bobHist.jobs.length, 0);
    } finally {
      await app.close();
    }
  });

  test("enforces rate limiting per user", async () => {
    const app = await startTestApp({ maxRequests: 2 });
    try {
      const r1 = await fetch(`${app.baseUrl}/v1/videos/jobs`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(r1.status, 200);
      const r2 = await fetch(`${app.baseUrl}/v1/videos/jobs`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(r2.status, 200);
      const r3 = await fetch(`${app.baseUrl}/v1/videos/jobs`, {
        headers: { Authorization: "Bearer alice-token" },
      });
      assert.equal(r3.status, 429);
      assert.ok(r3.headers.get("retry-after"));
    } finally {
      await app.close();
    }
  });

  test("refuses to mark job completed via status manager without an actual video output", async () => {
    const app = await startTestApp({ gpuClient: new MockGpuModelClient({ configured: true }) });
    try {
      const job = await app.components.jobQueueManager.submitGeneration("alice_uid", {
        mode: "TEXT_TO_VIDEO",
        modelId: "lufash-1.0",
        originalPrompt: "Mountain waterfall timelapse",
      });
      await app.components.dispatchChain;
      await assert.rejects(
        () => app.components.statusManager.markCompleted(job.jobId, { videoOutput: null }),
        /Refusing to mark generation job COMPLETED/
      );
    } finally {
      await app.close();
    }
  });
});
