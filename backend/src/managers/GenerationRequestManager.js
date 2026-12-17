import { ValidationError } from "../errors/LufashErrors.js";
import { LUFASH_MODEL_ID, SUPPORTED_MODES } from "../adapters/Lufash10ModelAdapter.js";

const VALID_DURATIONS = new Set([5, 6, 8, 10]);
const VALID_ASPECT_RATIOS = new Set(["16:9", "9:16", "1:1"]);
const VALID_QUALITIES = new Set(["720p", "1080p"]);
const VALID_REF_CATEGORIES = new Set(["CHARACTER", "OBJECT_PROP", "ENVIRONMENT", "STYLE"]);
const MAX_REFERENCES = 6;
const MAX_PROMPT_LENGTH = 2000;

export class GenerationRequestManager {
  constructor({ fileUploadManager }) {
    this.fileUploadManager = fileUploadManager;
  }

  async prepareAndValidate({ userId, body }) {
    if (!body || typeof body !== "object") {
      throw new ValidationError("Request payload must be a JSON object.");
    }

    const modelId = String(body.modelId || LUFASH_MODEL_ID).trim();
    if (modelId !== LUFASH_MODEL_ID) {
      throw new ValidationError(
        `Unsupported model '${modelId}'. Only '${LUFASH_MODEL_ID}' (Lufash 1.0) is supported.`
      );
    }

    const mode = String(body.mode || "").trim().toUpperCase();
    if (!SUPPORTED_MODES.has(mode)) {
      throw new ValidationError(`Unsupported generation mode '${body.mode || ""}'.`);
    }

    const originalPrompt = String(body.originalPrompt ?? body.prompt ?? "").trim();
    const enhancedPrompt = String(body.enhancedPrompt ?? "").trim();
    const enhancedPromptApproved = Boolean(body.enhancedPromptApproved);

    if (originalPrompt.length > MAX_PROMPT_LENGTH) {
      throw new ValidationError(`Original prompt must be ${MAX_PROMPT_LENGTH} characters or fewer.`);
    }
    if (enhancedPrompt.length > MAX_PROMPT_LENGTH) {
      throw new ValidationError(`Enhanced prompt must be ${MAX_PROMPT_LENGTH} characters or fewer.`);
    }

    const durationSeconds = Number.parseInt(String(body.durationSeconds ?? 8), 10);
    if (!VALID_DURATIONS.has(durationSeconds)) {
      throw new ValidationError("Duration must be one of 5, 6, 8, or 10 seconds.");
    }

    const aspectRatio = String(body.aspectRatio || "16:9").trim();
    if (!VALID_ASPECT_RATIOS.has(aspectRatio)) {
      throw new ValidationError("Aspect ratio must be one of 16:9, 9:16, or 1:1.");
    }

    const quality = String(body.quality || body.resolution || "1080p").trim().toLowerCase();
    if (!VALID_QUALITIES.has(quality)) {
      throw new ValidationError("Video quality must be 720p or 1080p.");
    }

    // Resolve firstFrame / sourceImage & lastFrame (either pre-uploaded assetId or validated inline upload)
    const firstFrameInput = body.firstFrame ?? body.sourceImage ?? null;
    const lastFrameInput = body.lastFrame ?? null;
    const firstFrameAsset = await this.#resolveSingleImageInput(
      userId,
      firstFrameInput,
      "FIRST_FRAME"
    );
    const lastFrameAsset = await this.#resolveSingleImageInput(
      userId,
      lastFrameInput,
      "LAST_FRAME"
    );

    const rawRefs = Array.isArray(body.uploadedImageReferences)
      ? body.uploadedImageReferences
      : Array.isArray(body.omniReferences)
        ? body.omniReferences
        : [];

    if (rawRefs.length > MAX_REFERENCES) {
      throw new ValidationError(`Up to ${MAX_REFERENCES} reference images are allowed.`);
    }

    const referenceAssets = [];
    for (let i = 0; i < rawRefs.length; i++) {
      const refItem = rawRefs[i];
      const purpose = mode === "CHARACTER_REFERENCE" ? "CHARACTER_REFERENCE" : "REFERENCE_IMAGE";
      const storedAsset = await this.#resolveSingleImageInput(userId, refItem, purpose);
      if (!storedAsset) {
        throw new ValidationError(`Reference image #${i + 1} is invalid.`);
      }
      const rawCat = String(refItem?.category || (mode === "CHARACTER_REFERENCE" ? "CHARACTER" : "CHARACTER"))
        .trim()
        .toUpperCase();
      const category = VALID_REF_CATEGORIES.has(rawCat) ? rawCat : "CHARACTER";
      const description = String(refItem?.description || "").trim().slice(0, 140);

      referenceAssets.push({
        assetId: storedAsset.assetId,
        orderIndex: Number.isInteger(refItem?.orderIndex) ? refItem.orderIndex : i,
        category,
        description,
      });
    }

    // Strict per-mode validation
    const effectivePrompt =
      enhancedPromptApproved && enhancedPrompt ? enhancedPrompt : originalPrompt;

    switch (mode) {
      case "TEXT_TO_VIDEO":
        if (!effectivePrompt) {
          throw new ValidationError("Prompt is required for Text to Video generation.");
        }
        break;
      case "IMAGE_TO_VIDEO":
        if (!firstFrameAsset) {
          throw new ValidationError("A source image is required for Image to Video generation.");
        }
        break;
      case "REFERENCE_TO_VIDEO":
        if (referenceAssets.length === 0) {
          throw new ValidationError("At least 1 reference image is required for Omni Reference mode.");
        }
        break;
      case "FIRST_LAST_FRAME":
        if (!firstFrameAsset && !lastFrameAsset) {
          throw new ValidationError("Both First Frame and Last Frame images are required.");
        }
        if (!firstFrameAsset) {
          throw new ValidationError("First Frame image is required.");
        }
        if (!lastFrameAsset) {
          throw new ValidationError("Last Frame image is required.");
        }
        break;
      case "CHARACTER_REFERENCE":
        if (referenceAssets.length === 0) {
          throw new ValidationError(
            "At least 1 character reference image is required for Character Reference mode."
          );
        }
        break;
    }

    const fallbackPrompt =
      mode === "FIRST_LAST_FRAME"
        ? "Smooth cinematic motion transitioning cleanly between the First Frame and Last Frame."
        : mode === "IMAGE_TO_VIDEO"
          ? "Animate the uploaded source image with natural cinematic motion."
          : "Maintain consistent character and reference identity across cinematic motion.";

    return {
      modelId: LUFASH_MODEL_ID,
      mode,
      originalPrompt,
      enhancedPrompt: enhancedPrompt || null,
      enhancedPromptApproved,
      effectivePrompt: effectivePrompt || fallbackPrompt,
      durationSeconds,
      aspectRatio,
      quality,
      firstFrameAssetId: firstFrameAsset?.assetId || null,
      lastFrameAssetId: lastFrameAsset?.assetId || null,
      referenceAssets: referenceAssets.sort((a, b) => a.orderIndex - b.orderIndex),
    };
  }

  async #resolveSingleImageInput(userId, input, defaultPurpose) {
    if (!input) return null;

    if (typeof input === "string") {
      return this.fileUploadManager.getOwnedAsset(userId, input.trim());
    }

    if (typeof input === "object" && typeof input.assetId === "string" && input.assetId.trim()) {
      return this.fileUploadManager.getOwnedAsset(userId, input.assetId.trim());
    }

    if (typeof input === "object" && typeof input.base64 === "string" && input.base64.trim()) {
      return this.fileUploadManager.saveUpload({
        userId,
        purpose: input.purpose || defaultPurpose,
        mimeType: input.mimeType,
        base64Data: input.base64,
        widthPx: input.widthPx,
        heightPx: input.heightPx,
      });
    }

    throw new ValidationError(`Invalid image reference provided for ${defaultPurpose}.`);
  }
}
