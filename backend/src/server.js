import http from "node:http";
import { fileURLToPath } from "node:url";
import { loadBackendConfig } from "./config/env.js";
import { FirebaseAuthVerifier } from "./security/AuthVerifier.js";
import { RateLimiter } from "./security/RateLimiter.js";
import { FileUploadManager } from "./managers/FileUploadManager.js";
import { VideoOutputManager } from "./managers/VideoOutputManager.js";
import { JsonFileJobStore } from "./storage/JobStore.js";
import { GenerationStatusManager } from "./managers/GenerationStatusManager.js";
import { HttpGpuModelClient } from "./adapters/GpuModelClient.js";
import { Lufash10ModelAdapter } from "./adapters/Lufash10ModelAdapter.js";
import { GenerationRequestManager } from "./managers/GenerationRequestManager.js";
import { JobQueueManager } from "./managers/JobQueueManager.js";
import { VideoGenerationApi } from "./api/VideoGenerationApi.js";

export function createLufashBackend(overrides = {}) {
  const config = overrides.config || loadBackendConfig(process.env);

  const authVerifier =
    overrides.authVerifier ||
    new FirebaseAuthVerifier({
      projectId: config.firebaseProjectId,
    });

  const rateLimiter =
    overrides.rateLimiter ||
    new RateLimiter({
      maxRequests: config.rateLimitMaxRequests,
      windowMs: config.rateLimitWindowMs,
    });

  const fileUploadManager =
    overrides.fileUploadManager ||
    new FileUploadManager({
      storageRoot: config.storageRoot,
      maxUploadBytes: config.maxUploadBytes,
    });

  const videoOutputManager =
    overrides.videoOutputManager ||
    new VideoOutputManager({
      storageRoot: config.storageRoot,
      maxVideoBytes: config.maxVideoBytes,
    });

  const jobStore =
    overrides.jobStore ||
    new JsonFileJobStore({
      storageRoot: config.storageRoot,
    });

  const statusManager = new GenerationStatusManager(jobStore);

  const gpuClient =
    overrides.gpuClient ||
    new HttpGpuModelClient({
      gpuServerUrl: config.gpuServerUrl,
      gpuApiKey: config.gpuApiKey,
      webhookSecret: config.gpuWebhookSecret,
      timeoutMs: config.gpuTimeoutMs,
    });

  const modelAdapter = new Lufash10ModelAdapter({
    gpuClient,
    fileUploadManager,
  });

  const requestManager = new GenerationRequestManager({
    fileUploadManager,
  });

  const jobQueueManager = new JobQueueManager({
    jobStore,
    statusManager,
    requestManager,
    modelAdapter,
    videoOutputManager,
    maxConcurrentJobsPerUser: config.maxConcurrentJobsPerUser,
  });

  const api = new VideoGenerationApi({
    authVerifier,
    rateLimiter,
    fileUploadManager,
    jobQueueManager,
    videoOutputManager,
    modelAdapter,
  });

  const server = http.createServer((req, res) => {
    void api.handleRequest(req, res);
  });

  return {
    config,
    server,
    api,
    components: {
      authVerifier,
      rateLimiter,
      fileUploadManager,
      videoOutputManager,
      jobStore,
      statusManager,
      gpuClient,
      modelAdapter,
      requestManager,
      jobQueueManager,
    },
  };
}

const isEntrypoint = process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1];
if (isEntrypoint) {
  const { config, server, components } = createLufashBackend();
  server.listen(config.port, config.host, () => {
    console.log(
      `Lufash 1.0 backend listening on http://${config.host}:${config.port} (gpuConfigured=${components.modelAdapter.isReady()})`
    );
  });
}
