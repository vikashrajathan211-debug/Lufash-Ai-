import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import {
  ForbiddenError,
  NotFoundError,
  PayloadTooLargeError,
  ValidationError,
} from "../errors/LufashErrors.js";

export const UPLOAD_PURPOSES = new Set([
  "REFERENCE_IMAGE",
  "CHARACTER_REFERENCE",
  "FIRST_FRAME",
  "LAST_FRAME",
]);

const MIME_TO_EXT = {
  "image/png": "png",
  "image/jpeg": "jpg",
  "image/webp": "webp",
};

const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;

export class FileUploadManager {
  constructor({ storageRoot, maxUploadBytes = 20 * 1024 * 1024 }) {
    this.uploadsRoot = path.join(storageRoot, "private", "uploads");
    this.maxUploadBytes = maxUploadBytes;
    fs.mkdirSync(this.uploadsRoot, { recursive: true, mode: 0o700 });
  }

  async saveUpload({ userId, purpose, mimeType, base64Data, buffer = null, widthPx = 0, heightPx = 0 }) {
    assertValidSafeId(userId, "userId");
    const normalizedPurpose = String(purpose || "REFERENCE_IMAGE").trim().toUpperCase();
    if (!UPLOAD_PURPOSES.has(normalizedPurpose)) {
      throw new ValidationError(`Unsupported upload purpose: ${normalizedPurpose}`);
    }

    const normalizedMime = normalizeMime(mimeType);
    if (!normalizedMime || !MIME_TO_EXT[normalizedMime]) {
      throw new ValidationError("Unsupported image format. Only PNG, JPG, and WEBP are allowed.");
    }

    const rawBytes = buffer ?? decodeBase64Payload(base64Data);
    if (!rawBytes || rawBytes.length === 0) {
      throw new ValidationError("Uploaded image file cannot be empty.");
    }
    if (rawBytes.length > this.maxUploadBytes) {
      throw new PayloadTooLargeError(
        `Uploaded image exceeds maximum size of ${Math.floor(this.maxUploadBytes / (1024 * 1024))} MB.`
      );
    }

    const detectedMime = detectImageMagicMime(rawBytes);
    if (!detectedMime) {
      throw new ValidationError("File content is not a valid PNG, JPG, or WEBP image.");
    }
    if (detectedMime !== normalizedMime) {
      throw new ValidationError(
        `Image content (${detectedMime}) does not match declared MIME type (${normalizedMime}).`
      );
    }

    const assetId = `ast_${crypto.randomUUID().replace(/-/g, "")}`;
    const ext = MIME_TO_EXT[detectedMime];
    const userDir = this.#userDir(userId);
    await fs.promises.mkdir(userDir, { recursive: true, mode: 0o700 });

    const binaryPath = path.join(userDir, `${assetId}.${ext}`);
    const metaPath = path.join(userDir, `${assetId}.meta.json`);
    const sha256 = crypto.createHash("sha256").update(rawBytes).digest("hex");

    const metadata = {
      assetId,
      userId,
      purpose: normalizedPurpose,
      mimeType: detectedMime,
      extension: ext,
      sizeBytes: rawBytes.length,
      widthPx: sanitizeDimension(widthPx),
      heightPx: sanitizeDimension(heightPx),
      sha256,
      storagePath: binaryPath,
      createdAt: new Date().toISOString(),
    };

    await fs.promises.writeFile(binaryPath, rawBytes, { mode: 0o600 });
    await fs.promises.writeFile(metaPath, JSON.stringify(metadata, null, 2), { mode: 0o600 });

    return sanitizeAssetSummary(metadata);
  }

  async getOwnedAsset(userId, assetId) {
    assertValidSafeId(userId, "userId");
    if (!SAFE_ID_REGEX.test(String(assetId || ""))) {
      throw new ValidationError("Invalid uploaded asset ID.");
    }

    const metaPath = path.join(this.#userDir(userId), `${assetId}.meta.json`);
    let rawMeta;
    try {
      rawMeta = await fs.promises.readFile(metaPath, "utf8");
    } catch {
      // Check if asset exists under another user's directory only to return 403/404 cleanly without leaking path info
      const existsElsewhere = await this.#assetExistsForAnotherUser(userId, assetId);
      if (existsElsewhere) {
        throw new ForbiddenError("You do not have permission to access this uploaded asset.");
      }
      throw new NotFoundError(`Uploaded asset '${assetId}' was not found.`);
    }

    const metadata = JSON.parse(rawMeta);
    if (metadata.userId !== userId) {
      throw new ForbiddenError("Asset ownership check failed.");
    }
    return metadata;
  }

  async readOwnedAssetBase64(userId, assetId) {
    const metadata = await this.getOwnedAsset(userId, assetId);
    const bytes = await fs.promises.readFile(metadata.storagePath);
    return {
      assetId: metadata.assetId,
      purpose: metadata.purpose,
      mimeType: metadata.mimeType,
      widthPx: metadata.widthPx,
      heightPx: metadata.heightPx,
      sizeBytes: metadata.sizeBytes,
      sha256: metadata.sha256,
      base64: bytes.toString("base64"),
    };
  }

  #userDir(userId) {
    const safeUser = encodeURIComponent(userId);
    return path.join(this.uploadsRoot, safeUser);
  }

  async #assetExistsForAnotherUser(requesterId, assetId) {
    let entries;
    try {
      entries = await fs.promises.readdir(this.uploadsRoot, { withFileTypes: true });
    } catch {
      return false;
    }
    const requesterSafe = encodeURIComponent(requesterId);
    for (const entry of entries) {
      if (!entry.isDirectory() || entry.name === requesterSafe) continue;
      const candidate = path.join(this.uploadsRoot, entry.name, `${assetId}.meta.json`);
      if (fs.existsSync(candidate)) {
        return true;
      }
    }
    return false;
  }
}

export function sanitizeAssetSummary(metadata) {
  return {
    assetId: metadata.assetId,
    purpose: metadata.purpose,
    mimeType: metadata.mimeType,
    sizeBytes: metadata.sizeBytes,
    widthPx: metadata.widthPx,
    heightPx: metadata.heightPx,
    sha256: metadata.sha256,
    createdAt: metadata.createdAt,
  };
}

function normalizeMime(raw) {
  const value = String(raw || "").trim().toLowerCase();
  if (value === "image/jpg") return "image/jpeg";
  return value;
}

function decodeBase64Payload(base64Data) {
  if (typeof base64Data !== "string" || !base64Data.trim()) {
    throw new ValidationError("Uploaded image data is missing.");
  }
  const stripped = base64Data.replace(/^data:[^;]+;base64,/i, "").trim();
  if (!/^[A-Za-z0-9+/=\r\n]+$/.test(stripped)) {
    throw new ValidationError("Invalid base64 image payload.");
  }
  return Buffer.from(stripped, "base64");
}

function detectImageMagicMime(buf) {
  // PNG: 89 50 4E 47 0D 0A 1A 0A
  if (
    buf.length >= 8 &&
    buf[0] === 0x89 &&
    buf[1] === 0x50 &&
    buf[2] === 0x4e &&
    buf[3] === 0x47 &&
    buf[4] === 0x0d &&
    buf[5] === 0x0a &&
    buf[6] === 0x1a &&
    buf[7] === 0x0a
  ) {
    return "image/png";
  }
  // JPEG: FF D8 FF
  if (buf.length >= 3 && buf[0] === 0xff && buf[1] === 0xd8 && buf[2] === 0xff) {
    return "image/jpeg";
  }
  // WEBP: "RIFF" .... "WEBP"
  if (
    buf.length >= 12 &&
    buf.subarray(0, 4).toString("ascii") === "RIFF" &&
    buf.subarray(8, 12).toString("ascii") === "WEBP"
  ) {
    return "image/webp";
  }
  return null;
}

function sanitizeDimension(value) {
  const parsed = Number.parseInt(String(value ?? 0), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
}

function assertValidSafeId(id, fieldName) {
  if (typeof id !== "string" || !id.trim() || id.length > 128 || id.includes("..") || id.includes("/")) {
    throw new ValidationError(`Invalid ${fieldName}.`);
  }
}
