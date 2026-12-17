import path from "node:path";

export function loadBackendConfig(env = process.env) {
  const storageRoot = path.resolve(
    env.LUFASH_STORAGE_ROOT || path.resolve(process.cwd(), "backend", "storage")
  );

  return {
    port: parsePositiveInt(env.PORT, 8081),
    host: (env.HOST || "0.0.0.0").trim(),
    firebaseProjectId: (env.FIREBASE_PROJECT_ID || "gen-lang-client-0576518292").trim(),
    firestoreDatabaseId: (
      env.FIRESTORE_DATABASE_ID || "ai-studio-android-cineforg-481d3130-6377-4195-81a0-3f413b0e720d"
    ).trim(),
    storageRoot,
    gpuServerUrl: (env.LUFASH_GPU_SERVER_URL || "").trim().replace(/\/+$/, ""),
    gpuApiKey: (env.LUFASH_GPU_API_KEY || "").trim(),
    gpuWebhookSecret: (env.LUFASH_GPU_WEBHOOK_SECRET || "").trim(),
    gpuTimeoutMs: parsePositiveInt(env.LUFASH_GPU_TIMEOUT_MS, 45_000),
    rateLimitMaxRequests: parsePositiveInt(env.LUFASH_RATE_LIMIT_MAX_REQUESTS, 30),
    rateLimitWindowMs: parsePositiveInt(env.LUFASH_RATE_LIMIT_WINDOW_MS, 60_000),
    maxConcurrentJobsPerUser: parsePositiveInt(env.LUFASH_MAX_CONCURRENT_JOBS_PER_USER, 3),
    maxUploadBytes: parsePositiveInt(env.LUFASH_MAX_UPLOAD_BYTES, 20 * 1024 * 1024),
    maxVideoBytes: parsePositiveInt(env.LUFASH_MAX_VIDEO_BYTES, 500 * 1024 * 1024),
  };
}

function parsePositiveInt(raw, fallback) {
  const parsed = Number.parseInt(String(raw ?? ""), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}
