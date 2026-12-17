import crypto from "node:crypto";
import {
  ErrorHandler,
  NotFoundError,
  PayloadTooLargeError,
  ValidationError,
} from "../errors/LufashErrors.js";
import { LUFASH_MODEL_ID, SUPPORTED_MODES } from "../adapters/Lufash10ModelAdapter.js";

const MAX_JSON_BODY_BYTES = 35 * 1024 * 1024; // Accommodates JSON metadata + optional base64 frame uploads

export class VideoGenerationApi {
  constructor({
    authVerifier,
    rateLimiter,
    fileUploadManager,
    jobQueueManager,
    videoOutputManager,
    modelAdapter,
  }) {
    this.authVerifier = authVerifier;
    this.rateLimiter = rateLimiter;
    this.fileUploadManager = fileUploadManager;
    this.jobQueueManager = jobQueueManager;
    this.videoOutputManager = videoOutputManager;
    this.modelAdapter = modelAdapter;
  }

  async handleRequest(req, res) {
    const requestId = `req_${crypto.randomUUID().slice(0, 12)}`;
    const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
    const pathname = url.pathname.replace(/\/+$/, "") || "/";
    const method = (req.method || "GET").toUpperCase();

    try {
      res.setHeader("X-Content-Type-Options", "nosniff");
      res.setHeader("Cache-Control", "no-store");
      res.setHeader("X-Request-Id", requestId);

      // 1. Public health/readiness check (exposes no secrets)
      if (method === "GET" && pathname === "/v1/health") {
        return sendJson(res, 200, {
          service: "lufash-video-backend",
          modelId: LUFASH_MODEL_ID,
          modelName: this.modelAdapter.displayName,
          gpuServerConnected: this.modelAdapter.isReady(),
          supportedModes: Array.from(SUPPORTED_MODES),
        });
      }

      // 2. Signed server-to-server GPU worker callback
      const callbackMatch = /^\/v1\/internal\/gpu\/jobs\/([a-zA-Z0-9_-]+)\/callback$/.exec(pathname);
      if (method === "POST" && callbackMatch) {
        const rawBody = await readRawBody(req, 2 * 1024 * 1024);
        const payload = parseJsonSafe(rawBody.toString("utf8"));
        const signature = req.headers["x-lufash-signature"];
        const updated = await this.jobQueueManager.handleGpuCallback(
          callbackMatch[1],
          payload,
          rawBody,
          typeof signature === "string" ? signature : ""
        );
        return sendJson(res, 200, { job: updated });
      }

      // 3. All remaining routes require verified Firebase Google Auth user + rate limiting
      const authUser = await this.authVerifier.verifyAuthorizationHeader(req.headers.authorization);
      const rateInfo = this.rateLimiter.consume(authUser.uid);
      res.setHeader("X-RateLimit-Remaining", String(rateInfo.remaining));

      // POST /v1/uploads
      if (method === "POST" && pathname === "/v1/uploads") {
        const rawBody = await readRawBody(req, MAX_JSON_BODY_BYTES);
        const body = parseJsonSafe(rawBody.toString("utf8"));
        const uploaded = await this.fileUploadManager.saveUpload({
          userId: authUser.uid,
          purpose: body.purpose,
          mimeType: body.mimeType,
          base64Data: body.base64,
          widthPx: body.widthPx,
          heightPx: body.heightPx,
        });
        return sendJson(res, 201, { asset: uploaded });
      }

      // POST /v1/videos/generate
      if (method === "POST" && pathname === "/v1/videos/generate") {
        const rawBody = await readRawBody(req, MAX_JSON_BODY_BYTES);
        const body = parseJsonSafe(rawBody.toString("utf8"));
        const job = await this.jobQueueManager.submitGeneration(authUser.uid, body);
        return sendJson(res, 202, { job });
      }

      // GET /v1/videos/jobs
      if (method === "GET" && pathname === "/v1/videos/jobs") {
        const limit = Number.parseInt(url.searchParams.get("limit") || "50", 10);
        const status = url.searchParams.get("status");
        const jobs = await this.jobQueueManager.listUserHistory(authUser.uid, {
          status,
          limit: Number.isFinite(limit) ? limit : 50,
        });
        return sendJson(res, 200, { jobs });
      }

      // GET /v1/videos/jobs/:jobId
      const jobStatusMatch = /^\/v1\/videos\/jobs\/([a-zA-Z0-9_-]+)$/.exec(pathname);
      if (method === "GET" && jobStatusMatch) {
        const job = await this.jobQueueManager.getJobForUser(authUser.uid, jobStatusMatch[1]);
        return sendJson(res, 200, { job });
      }

      // GET /v1/videos/jobs/:jobId/output
      const jobOutputMatch = /^\/v1\/videos\/jobs\/([a-zA-Z0-9_-]+)\/output$/.exec(pathname);
      if (method === "GET" && jobOutputMatch) {
        const job = await this.jobQueueManager.getOwnedCompletedJob(authUser.uid, jobOutputMatch[1]);
        const rangeHeader = typeof req.headers.range === "string" ? req.headers.range : null;
        const download = await this.videoOutputManager.prepareOwnedOutputDownload({
          userId: authUser.uid,
          job,
          rangeHeader,
        });

        res.statusCode = download.statusCode;
        res.setHeader("Content-Type", download.contentType);
        res.setHeader("Content-Length", String(download.contentLength));
        res.setHeader("Accept-Ranges", "bytes");
        res.setHeader("ETag", `"${download.sha256}"`);
        if (download.partial) {
          res.setHeader(
            "Content-Range",
            `bytes ${download.start}-${download.end}/${download.totalBytes}`
          );
        }

        download.stream.on("error", () => {
          if (!res.headersSent) {
            sendJson(res, 500, ErrorHandler.toHttpError(new Error("Stream read failed"), requestId).body);
          } else {
            res.destroy();
          }
        });
        download.stream.pipe(res);
        return;
      }

      throw new NotFoundError(`Endpoint ${method} ${pathname} not found.`);
    } catch (err) {
      const httpError = ErrorHandler.toHttpError(err, requestId);
      for (const [k, v] of Object.entries(httpError.headers)) {
        res.setHeader(k, v);
      }
      return sendJson(res, httpError.statusCode, httpError.body);
    }
  }
}

function sendJson(res, statusCode, payload) {
  res.statusCode = statusCode;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.end(JSON.stringify(payload));
}

async function readRawBody(req, maxBytes) {
  const chunks = [];
  let total = 0;
  for await (const chunk of req) {
    total += chunk.length;
    if (total > maxBytes) {
      throw new PayloadTooLargeError("Request body exceeds maximum allowed size.");
    }
    chunks.push(chunk);
  }
  return Buffer.concat(chunks);
}

function parseJsonSafe(rawText) {
  if (!rawText || !rawText.trim()) return {};
  try {
    return JSON.parse(rawText);
  } catch {
    throw new ValidationError("Request body must be valid JSON.");
  }
}
