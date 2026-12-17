import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  PayloadTooLargeError,
  ValidationError,
} from "../errors/LufashErrors.js";

export class VideoOutputManager {
  constructor({ storageRoot, maxVideoBytes = 500 * 1024 * 1024 }) {
    this.outputsRoot = path.join(storageRoot, "private", "outputs");
    this.maxVideoBytes = maxVideoBytes;
    fs.mkdirSync(this.outputsRoot, { recursive: true, mode: 0o700 });
  }

  async saveCompletedVideo({ userId, jobId, buffer, contentType = "video/mp4" }) {
    if (!buffer || !Buffer.isBuffer(buffer) || buffer.length < 16) {
      throw new ValidationError("Video output file is missing or empty.");
    }
    if (buffer.length > this.maxVideoBytes) {
      throw new PayloadTooLargeError("Generated video output exceeds maximum allowed size.");
    }
    if (!isValidMp4Container(buffer)) {
      throw new ValidationError("Generated video output failed MP4 container verification.");
    }

    const userDir = path.join(this.outputsRoot, encodeURIComponent(userId));
    await fs.promises.mkdir(userDir, { recursive: true, mode: 0o700 });

    const fileId = `vid_${crypto.randomUUID().replace(/-/g, "")}`;
    const filePath = path.join(userDir, `${jobId}.mp4`);
    const sha256 = crypto.createHash("sha256").update(buffer).digest("hex");

    await fs.promises.writeFile(filePath, buffer, { mode: 0o600 });

    return {
      fileId,
      contentType: contentType || "video/mp4",
      sizeBytes: buffer.length,
      sha256,
      storagePath: filePath,
      createdAt: new Date().toISOString(),
    };
  }

  async prepareOwnedOutputDownload({ userId, job, rangeHeader = null }) {
    if (job.userId !== userId) {
      throw new ForbiddenError("You do not have permission to access this video output.");
    }
    if (job.status !== "COMPLETED" || !job.videoOutput?.storagePath) {
      throw new ConflictError("Video output is not available because the job has not completed.");
    }

    const filePath = job.videoOutput.storagePath;
    let stats;
    try {
      stats = await fs.promises.stat(filePath);
    } catch {
      throw new NotFoundError("Stored video output file could not be located.");
    }

    if (!stats.isFile() || stats.size <= 0) {
      throw new NotFoundError("Stored video output file is empty.");
    }

    const totalBytes = stats.size;
    if (typeof rangeHeader === "string" && rangeHeader.startsWith("bytes=")) {
      const [startStr, endStr] = rangeHeader.replace("bytes=", "").split("-");
      const start = startStr ? Number.parseInt(startStr, 10) : 0;
      const end = endStr ? Number.parseInt(endStr, 10) : totalBytes - 1;
      if (
        !Number.isFinite(start) ||
        !Number.isFinite(end) ||
        start < 0 ||
        end >= totalBytes ||
        start > end
      ) {
        throw new ValidationError("Requested byte range is out of bounds.");
      }
      return {
        partial: true,
        statusCode: 206,
        totalBytes,
        start,
        end,
        contentLength: end - start + 1,
        contentType: job.videoOutput.contentType || "video/mp4",
        sha256: job.videoOutput.sha256,
        stream: fs.createReadStream(filePath, { start, end }),
      };
    }

    return {
      partial: false,
      statusCode: 200,
      totalBytes,
      start: 0,
      end: totalBytes - 1,
      contentLength: totalBytes,
      contentType: job.videoOutput.contentType || "video/mp4",
      sha256: job.videoOutput.sha256,
      stream: fs.createReadStream(filePath),
    };
  }
}

export function isValidMp4Container(buffer) {
  // ISO Base Media File Format: size (4 bytes) + "ftyp" at offset 4..8
  return buffer.length >= 12 && buffer.subarray(4, 8).toString("ascii") === "ftyp";
}
