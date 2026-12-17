import crypto from "node:crypto";
import {
  ForbiddenError,
  NotFoundError,
  RateLimitError,
} from "../errors/LufashErrors.js";
import { GenerationStatusManager, JOB_STATUS } from "./GenerationStatusManager.js";

export class JobQueueManager {
  constructor({
    jobStore,
    statusManager,
    requestManager,
    modelAdapter,
    videoOutputManager,
    maxConcurrentJobsPerUser = 3,
  }) {
    this.jobStore = jobStore;
    this.statusManager = statusManager;
    this.requestManager = requestManager;
    this.modelAdapter = modelAdapter;
    this.videoOutputManager = videoOutputManager;
    this.maxConcurrentJobsPerUser = maxConcurrentJobsPerUser;
    this.dispatchChain = Promise.resolve();
  }

  async submitGeneration(userId, rawBody) {
    // 1. Validate request and uploaded asset ownership before queueing
    const validated = await this.requestManager.prepareAndValidate({
      userId,
      body: rawBody,
    });

    // 2. Enforce real GPU backend readiness check — never fake or simulate a working model
    this.modelAdapter.ensureReady();

    // 3. Enforce per-user active job concurrency cap
    const activeCount = await this.jobStore.countActiveByUser(userId);
    if (activeCount >= this.maxConcurrentJobsPerUser) {
      throw new RateLimitError(
        30,
        `Active job limit reached (${this.maxConcurrentJobsPerUser} concurrent jobs max). Wait for a job to finish.`
      );
    }

    const nowIso = new Date().toISOString();
    const jobId = `job_${crypto.randomUUID().replace(/-/g, "")}`;

    const jobRecord = {
      jobId,
      userId,
      mode: validated.mode,
      modelId: validated.modelId,
      status: JOB_STATUS.WAITING,
      statusDetail: "Queued in Lufash 1.0 job queue.",
      originalPrompt: validated.originalPrompt,
      enhancedPrompt: validated.enhancedPrompt,
      enhancedPromptApproved: validated.enhancedPromptApproved,
      effectivePrompt: validated.effectivePrompt,
      durationSeconds: validated.durationSeconds,
      aspectRatio: validated.aspectRatio,
      quality: validated.quality,
      firstFrameAssetId: validated.firstFrameAssetId,
      lastFrameAssetId: validated.lastFrameAssetId,
      referenceAssets: validated.referenceAssets,
      gpuJobId: null,
      videoOutput: null,
      error: null,
      createdAt: nowIso,
      updatedAt: nowIso,
      completedAt: null,
    };

    await this.jobStore.create(jobRecord);

    // Dispatch asynchronously on serialized queue without blocking HTTP 202 response
    this.dispatchChain = this.dispatchChain
      .then(() => this.#dispatchJob(jobId))
      .catch(() => {});

    return GenerationStatusManager.toPublicJobDto(jobRecord);
  }

  async #dispatchJob(jobId) {
    const job = await this.jobStore.getById(jobId);
    if (!job || job.status !== JOB_STATUS.WAITING) return;

    try {
      const submission = await this.modelAdapter.submitJob(job);
      if (submission.status === JOB_STATUS.FAILED) {
        await this.statusManager.markFailed(jobId, {
          code: "GPU_SUBMISSION_REJECTED",
          message: submission.detail || "GPU server rejected the generation job.",
          stage: "LUFASH_MODEL_ADAPTER",
          retryable: false,
        });
        return;
      }
      await this.statusManager.markProcessing(jobId, {
        gpuJobId: submission.gpuJobId,
        statusDetail: submission.detail,
      });
    } catch (err) {
      await this.statusManager.markFailed(jobId, {
        code: err.code || "GPU_DISPATCH_FAILED",
        message: err.message || "Failed to dispatch generation job to Lufash 1.0 GPU server.",
        stage: "LUFASH_MODEL_ADAPTER",
        retryable: Boolean(err.retryable),
      });
    }
  }

  async getJobForUser(userId, jobId) {
    // Allow queued dispatch in progress to finish if applicable before checking status
    await this.dispatchChain;

    const job = await this.jobStore.getById(jobId);
    if (!job) {
      throw new NotFoundError(`Generation job '${jobId}' was not found.`);
    }
    if (job.userId !== userId) {
      throw new ForbiddenError("You do not have permission to access this generation job.");
    }

    if (
      (job.status === JOB_STATUS.WAITING || job.status === JOB_STATUS.PROCESSING) &&
      job.gpuJobId &&
      this.modelAdapter.isReady()
    ) {
      try {
        const remote = await this.modelAdapter.pollStatus(job.gpuJobId);
        const refreshed = await this.#applyRemoteStatus(job, remote);
        return GenerationStatusManager.toPublicJobDto(refreshed);
      } catch (err) {
        // Return current state or mark failed only if non-retryable terminal error
        if (!err.retryable && err.code !== "BACKEND_NOT_CONFIGURED") {
          const failed = await this.statusManager.markFailed(job.jobId, {
            code: err.code || "GPU_STATUS_ERROR",
            message: err.message,
            stage: "GPU_STATUS_POLL",
            retryable: false,
          });
          return GenerationStatusManager.toPublicJobDto(failed);
        }
      }
    }

    return GenerationStatusManager.toPublicJobDto(job);
  }

  async getOwnedCompletedJob(userId, jobId) {
    await this.dispatchChain;
    const job = await this.jobStore.getById(jobId);
    if (!job) {
      throw new NotFoundError(`Generation job '${jobId}' was not found.`);
    }
    if (job.userId !== userId) {
      throw new ForbiddenError("You do not have permission to access this video.");
    }
    return job;
  }

  async listUserHistory(userId, { status = null, limit = 50 } = {}) {
    await this.dispatchChain;
    const normalizedStatus = status ? String(status).trim().toUpperCase() : null;
    const jobs = await this.jobStore.listByUser(userId, {
      status: normalizedStatus,
      limit,
    });
    return jobs.map(GenerationStatusManager.toPublicJobDto);
  }

  async handleGpuCallback(jobId, payload, rawBody, signatureHeader) {
    if (!this.modelAdapter.verifyWebhookSignature(rawBody, signatureHeader)) {
      throw new ForbiddenError("Invalid GPU webhook signature.");
    }

    const job = await this.jobStore.getById(jobId);
    if (!job) {
      throw new NotFoundError(`Generation job '${jobId}' was not found.`);
    }

    const updated = await this.#applyRemoteStatus(job, {
      gpuJobId: payload.gpuJobId || job.gpuJobId,
      status: String(payload.status || "PROCESSING").toUpperCase(),
      detail: payload.statusDetail || null,
      errorCode: payload.errorCode || null,
      errorMessage: payload.errorMessage || null,
      outputUrl: payload.outputUrl || null,
      contentType: payload.contentType || "video/mp4",
    });

    return GenerationStatusManager.toPublicJobDto(updated);
  }

  async #applyRemoteStatus(job, remote) {
    if (job.status === JOB_STATUS.COMPLETED || job.status === JOB_STATUS.FAILED) {
      return job;
    }

    if (remote.status === "FAILED") {
      return this.statusManager.markFailed(job.jobId, {
        code: remote.errorCode || "GPU_GENERATION_FAILED",
        message: remote.errorMessage || "Lufash 1.0 GPU server reported a generation failure.",
        stage: "VIDEO_GENERATION_ENGINE",
        retryable: false,
      });
    }

    if (remote.status === "COMPLETED") {
      // Never mark COMPLETED unless an actual video file is downloaded & verified
      if (!remote.outputUrl && !job.gpuJobId && !remote.gpuJobId) {
        return this.statusManager.markFailed(job.jobId, {
          code: "MISSING_VIDEO_OUTPUT",
          message: "GPU server reported completion without a retrievable video output.",
          stage: "VIDEO_OUTPUT_MANAGER",
          retryable: false,
        });
      }

      const targetGpuJobId = remote.gpuJobId || job.gpuJobId;
      const videoBytes = await this.modelAdapter.fetchOutputVideo(targetGpuJobId, remote.outputUrl);
      const outputRecord = await this.videoOutputManager.saveCompletedVideo({
        userId: job.userId,
        jobId: job.jobId,
        buffer: videoBytes,
        contentType: remote.contentType || "video/mp4",
      });

      if (job.status === JOB_STATUS.WAITING) {
        await this.statusManager.markProcessing(job.jobId, { gpuJobId: targetGpuJobId });
      }
      return this.statusManager.markCompleted(job.jobId, {
        videoOutput: outputRecord,
        gpuJobId: targetGpuJobId,
      });
    }

    if (job.status === JOB_STATUS.WAITING) {
      return this.statusManager.markProcessing(job.jobId, {
        gpuJobId: remote.gpuJobId || job.gpuJobId,
        statusDetail: remote.detail || "Processing on Lufash 1.0 GPU server.",
      });
    }

    return this.statusManager.markProcessing(job.jobId, {
      gpuJobId: remote.gpuJobId || job.gpuJobId,
      statusDetail: remote.detail || job.statusDetail,
    });
  }
}
