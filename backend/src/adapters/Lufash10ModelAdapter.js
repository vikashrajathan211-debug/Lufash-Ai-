import { ValidationError } from "../errors/LufashErrors.js";

export const LUFASH_MODEL_ID = "lufash-1.0";
export const LUFASH_MODEL_NAME = "Lufash 1.0";

export const SUPPORTED_MODES = new Set([
  "TEXT_TO_VIDEO",
  "IMAGE_TO_VIDEO",
  "REFERENCE_TO_VIDEO",
  "FIRST_LAST_FRAME",
  "CHARACTER_REFERENCE",
]);

/**
 * Dedicated Model Adapter for Lufash AI's private video generation model: Lufash 1.0.
 *
 * Accepts normalized structured generation requests from the Brain Orchestrator /
 * GenerationRequestManager, resolves private user-owned assets via FileUploadManager,
 * and communicates strictly with the configured self-hosted GPU inference cluster.
 *
 * Never mimics, wraps, or re-labels third-party models as Lufash 1.0.
 */
export class Lufash10ModelAdapter {
  constructor({ gpuClient, fileUploadManager }) {
    this.modelId = LUFASH_MODEL_ID;
    this.displayName = LUFASH_MODEL_NAME;
    this.gpuClient = gpuClient;
    this.fileUploadManager = fileUploadManager;
  }

  isReady() {
    return this.gpuClient.isConfigured();
  }

  ensureReady() {
    this.gpuClient.ensureConfigured();
  }

  async submitJob(job) {
    this.ensureReady();

    if (job.modelId !== LUFASH_MODEL_ID) {
      throw new ValidationError(`Lufash 1.0 adapter cannot process model '${job.modelId}'.`);
    }
    if (!SUPPORTED_MODES.has(job.mode)) {
      throw new ValidationError(`Lufash 1.0 does not support generation mode '${job.mode}'.`);
    }

    const firstFrameData = job.firstFrameAssetId
      ? await this.fileUploadManager.readOwnedAssetBase64(job.userId, job.firstFrameAssetId)
      : null;

    const lastFrameData = job.lastFrameAssetId
      ? await this.fileUploadManager.readOwnedAssetBase64(job.userId, job.lastFrameAssetId)
      : null;

    const referenceAssets = [];
    for (const ref of job.referenceAssets || []) {
      const encoded = await this.fileUploadManager.readOwnedAssetBase64(job.userId, ref.assetId);
      referenceAssets.push({
        orderIndex: ref.orderIndex,
        category: ref.category,
        description: ref.description,
        mimeType: encoded.mimeType,
        widthPx: encoded.widthPx,
        heightPx: encoded.heightPx,
        base64: encoded.base64,
      });
    }

    const workerPayload = {
      jobId: job.jobId,
      modelId: this.modelId,
      mode: job.mode,
      prompt: job.effectivePrompt,
      originalPrompt: job.originalPrompt,
      enhancedPrompt: job.enhancedPromptApproved ? job.enhancedPrompt : null,
      settings: {
        durationSeconds: job.durationSeconds,
        aspectRatio: job.aspectRatio,
        resolution: job.quality,
      },
      inputs: {
        firstFrame: firstFrameData
          ? {
              mimeType: firstFrameData.mimeType,
              widthPx: firstFrameData.widthPx,
              heightPx: firstFrameData.heightPx,
              base64: firstFrameData.base64,
            }
          : null,
        lastFrame: lastFrameData
          ? {
              mimeType: lastFrameData.mimeType,
              widthPx: lastFrameData.widthPx,
              heightPx: lastFrameData.heightPx,
              base64: lastFrameData.base64,
            }
          : null,
        references: referenceAssets,
      },
    };

    return this.gpuClient.submitGeneration(workerPayload);
  }

  async pollStatus(gpuJobId) {
    this.ensureReady();
    return this.gpuClient.getJobStatus(gpuJobId);
  }

  async fetchOutputVideo(gpuJobId, outputUrl) {
    this.ensureReady();
    return this.gpuClient.downloadVideoBuffer(gpuJobId, outputUrl);
  }

  verifyWebhookSignature(rawBody, signatureHeader) {
    return this.gpuClient.verifyWebhookSignature(rawBody, signatureHeader);
  }
}
