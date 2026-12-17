import { ConflictError, InternalBackendError } from "../errors/LufashErrors.js";

export const JOB_STATUS = Object.freeze({
  WAITING: "WAITING",
  PROCESSING: "PROCESSING",
  COMPLETED: "COMPLETED",
  FAILED: "FAILED",
});

const ALLOWED_TRANSITIONS = Object.freeze({
  [JOB_STATUS.WAITING]: new Set([JOB_STATUS.PROCESSING, JOB_STATUS.FAILED]),
  [JOB_STATUS.PROCESSING]: new Set([JOB_STATUS.PROCESSING, JOB_STATUS.COMPLETED, JOB_STATUS.FAILED]),
  [JOB_STATUS.COMPLETED]: new Set(),
  [JOB_STATUS.FAILED]: new Set(),
});

export class GenerationStatusManager {
  constructor(jobStore) {
    this.jobStore = jobStore;
  }

  async markProcessing(jobId, { gpuJobId = null, statusDetail = "Processing on Lufash 1.0 GPU server" } = {}) {
    return this.#transition(jobId, JOB_STATUS.PROCESSING, (job) => ({
      ...job,
      status: JOB_STATUS.PROCESSING,
      gpuJobId: gpuJobId || job.gpuJobId || null,
      statusDetail,
      updatedAt: new Date().toISOString(),
    }));
  }

  async markCompleted(jobId, { videoOutput, gpuJobId = null }) {
    if (!videoOutput || !videoOutput.fileId || !videoOutput.storagePath || !(videoOutput.sizeBytes > 0)) {
      throw new ConflictError(
        "Refusing to mark generation job COMPLETED without a verified video output file."
      );
    }

    return this.#transition(jobId, JOB_STATUS.COMPLETED, (job) => ({
      ...job,
      status: JOB_STATUS.COMPLETED,
      gpuJobId: gpuJobId || job.gpuJobId || null,
      statusDetail: "Video generation completed.",
      error: null,
      videoOutput,
      updatedAt: new Date().toISOString(),
      completedAt: new Date().toISOString(),
    }));
  }

  async markFailed(jobId, { code = "GENERATION_FAILED", message, stage = "VIDEO_GENERATION_ENGINE", retryable = false }) {
    const existing = await this.jobStore.getById(jobId);
    if (!existing) {
      throw new InternalBackendError(`Job '${jobId}' not found while marking FAILED.`);
    }
    if (existing.status === JOB_STATUS.COMPLETED || existing.status === JOB_STATUS.FAILED) {
      return existing;
    }

    return this.#transition(jobId, JOB_STATUS.FAILED, (job) => ({
      ...job,
      status: JOB_STATUS.FAILED,
      statusDetail: message || "Video generation failed.",
      error: {
        code,
        message: message || "Video generation failed.",
        stage,
        retryable: Boolean(retryable),
      },
      videoOutput: null,
      updatedAt: new Date().toISOString(),
    }));
  }

  async #transition(jobId, nextStatus, mutator) {
    return this.jobStore.update(jobId, (current) => {
      const allowed = ALLOWED_TRANSITIONS[current.status];
      if (!allowed || !allowed.has(nextStatus)) {
        throw new ConflictError(
          `Invalid job status transition from '${current.status}' to '${nextStatus}'.`
        );
      }
      return mutator(current);
    });
  }

  static toPublicJobDto(job) {
    return {
      jobId: job.jobId,
      userId: job.userId,
      mode: job.mode,
      modelId: job.modelId,
      status: job.status,
      statusDetail: job.statusDetail || null,
      createdAt: job.createdAt,
      updatedAt: job.updatedAt,
      completedAt: job.completedAt || null,
      settings: {
        durationSeconds: job.durationSeconds,
        aspectRatio: job.aspectRatio,
        quality: job.quality,
      },
      error: job.error || null,
      videoOutput: job.videoOutput
        ? {
            fileId: job.videoOutput.fileId,
            contentType: job.videoOutput.contentType,
            sizeBytes: job.videoOutput.sizeBytes,
            sha256: job.videoOutput.sha256,
            downloadPath: `/v1/videos/jobs/${job.jobId}/output`,
            createdAt: job.videoOutput.createdAt,
          }
        : null,
    };
  }
}
