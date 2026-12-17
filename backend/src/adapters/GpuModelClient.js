import crypto from "node:crypto";
import { BackendNotConfiguredError, GpuServerError } from "../errors/LufashErrors.js";

/**
 * Contract for communicating with a self-hosted Lufash 1.0 GPU video inference cluster.
 *
 * Expected GPU worker HTTP endpoints:
 *  - POST   {gpuServerUrl}/internal/v1/lufash-1.0/generate
 *  - GET    {gpuServerUrl}/internal/v1/lufash-1.0/jobs/{gpuJobId}
 *  - GET    {gpuServerUrl}/internal/v1/lufash-1.0/jobs/{gpuJobId}/output
 *
 * Authentication & Security:
 *  - Server-to-server Bearer token via process.env.LUFASH_GPU_API_KEY
 *  - Optional HMAC-SHA256 webhook verification via process.env.LUFASH_GPU_WEBHOOK_SECRET (X-Lufash-Signature)
 */
export class GpuModelClient {
  isConfigured() {
    throw new Error("Not implemented");
  }

  async submitGeneration(_workerPayload) {
    throw new Error("Not implemented");
  }

  async getJobStatus(_gpuJobId) {
    throw new Error("Not implemented");
  }

  async downloadVideoBuffer(_gpuJobId, _outputPathOrUrl) {
    throw new Error("Not implemented");
  }

  verifyWebhookSignature(_rawBody, _signatureHeader) {
    return false;
  }
}

export class HttpGpuModelClient extends GpuModelClient {
  constructor({
    gpuServerUrl = "",
    gpuApiKey = "",
    webhookSecret = "",
    timeoutMs = 45_000,
    fetchImpl = globalThis.fetch,
  }) {
    super();
    this.gpuServerUrl = String(gpuServerUrl || "").trim().replace(/\/+$/, "");
    this.gpuApiKey = String(gpuApiKey || "").trim();
    this.webhookSecret = String(webhookSecret || "").trim();
    this.timeoutMs = timeoutMs;
    this.fetchImpl = fetchImpl;
  }

  isConfigured() {
    return Boolean(this.gpuServerUrl);
  }

  ensureConfigured() {
    if (!this.isConfigured()) {
      throw new BackendNotConfiguredError(
        "Video generation is not yet available. Lufash 1.0 GPU model server is not configured."
      );
    }
    const isHttps = this.gpuServerUrl.startsWith("https://");
    const isLocalLoopback =
      this.gpuServerUrl.startsWith("http://127.0.0.1") ||
      this.gpuServerUrl.startsWith("http://localhost");
    if (!isHttps && !isLocalLoopback) {
      throw new BackendNotConfiguredError(
        "LUFASH_GPU_SERVER_URL must use HTTPS for remote GPU server communication."
      );
    }
  }

  async submitGeneration(workerPayload) {
    this.ensureConfigured();
    const endpoint = `${this.gpuServerUrl}/internal/v1/lufash-1.0/generate`;
    const response = await this.#requestJson(endpoint, {
      method: "POST",
      body: JSON.stringify(workerPayload),
    });
    return {
      gpuJobId: response.gpuJobId || response.jobId,
      status: normalizeWorkerStatus(response.status || "PROCESSING"),
      detail: response.statusDetail || "Dispatched to Lufash 1.0 GPU server",
    };
  }

  async getJobStatus(gpuJobId) {
    this.ensureConfigured();
    const endpoint = `${this.gpuServerUrl}/internal/v1/lufash-1.0/jobs/${encodeURIComponent(gpuJobId)}`;
    const response = await this.#requestJson(endpoint, { method: "GET" });
    return {
      gpuJobId: response.gpuJobId || gpuJobId,
      status: normalizeWorkerStatus(response.status),
      detail: response.statusDetail || null,
      errorCode: response.errorCode || null,
      errorMessage: response.errorMessage || null,
      outputUrl: response.outputUrl || null,
      contentType: response.contentType || "video/mp4",
    };
  }

  async downloadVideoBuffer(gpuJobId, outputPathOrUrl) {
    this.ensureConfigured();
    const targetUrl = resolveWorkerOutputUrl(this.gpuServerUrl, gpuJobId, outputPathOrUrl);
    let response;
    try {
      response = await this.fetchImpl(targetUrl, {
        method: "GET",
        headers: this.#authHeaders(),
        signal: AbortSignal.timeout(Math.max(this.timeoutMs, 120_000)),
      });
    } catch (err) {
      if (err?.name === "TimeoutError" || err?.name === "AbortError") {
        throw new GpuServerError("Timed out downloading generated video from GPU server.", {
          statusCode: 504,
          retryable: true,
          cause: err,
        });
      }
      throw new GpuServerError("Failed to download video from GPU server.", {
        statusCode: 502,
        retryable: true,
        cause: err,
      });
    }

    if (!response.ok) {
      throw new GpuServerError(`GPU video output download failed (HTTP ${response.status}).`, {
        statusCode: response.status >= 500 ? 502 : 400,
        retryable: response.status >= 500,
      });
    }

    const arrayBuf = await response.arrayBuffer();
    return Buffer.from(arrayBuf);
  }

  verifyWebhookSignature(rawBody, signatureHeader) {
    if (!this.webhookSecret || typeof signatureHeader !== "string") {
      return false;
    }
    const provided = signatureHeader.replace(/^sha256=/i, "").trim();
    const expected = crypto
      .createHmac("sha256", this.webhookSecret)
      .update(rawBody)
      .digest("hex");

    const providedBuf = Buffer.from(provided, "utf8");
    const expectedBuf = Buffer.from(expected, "utf8");
    if (providedBuf.length !== expectedBuf.length) return false;
    return crypto.timingSafeEqual(providedBuf, expectedBuf);
  }

  async #requestJson(url, options) {
    let response;
    try {
      response = await this.fetchImpl(url, {
        ...options,
        headers: {
          "Content-Type": "application/json",
          ...this.#authHeaders(),
          ...(options.headers || {}),
        },
        signal: AbortSignal.timeout(this.timeoutMs),
      });
    } catch (err) {
      if (err?.name === "TimeoutError" || err?.name === "AbortError") {
        throw new GpuServerError("Lufash 1.0 GPU server request timed out.", {
          statusCode: 504,
          retryable: true,
          cause: err,
        });
      }
      throw new GpuServerError("Unable to reach Lufash 1.0 GPU server.", {
        statusCode: 502,
        retryable: true,
        cause: err,
      });
    }

    const text = await response.text();
    let parsed = {};
    try {
      parsed = text ? JSON.parse(text) : {};
    } catch {
      parsed = { raw: text.slice(0, 300) };
    }

    if (!response.ok) {
      const msg = parsed?.error?.message || parsed?.message || `GPU server HTTP ${response.status}`;
      throw new GpuServerError(msg, {
        statusCode: response.status >= 500 ? 502 : response.status,
        retryable: response.status === 429 || response.status >= 500,
      });
    }
    return parsed;
  }

  #authHeaders() {
    const headers = {
      "X-Lufash-Model": "lufash-1.0",
    };
    if (this.gpuApiKey) {
      headers.Authorization = `Bearer ${this.gpuApiKey}`;
    }
    return headers;
  }
}

function resolveWorkerOutputUrl(baseUrl, gpuJobId, outputPathOrUrl) {
  if (!outputPathOrUrl) {
    return `${baseUrl}/internal/v1/lufash-1.0/jobs/${encodeURIComponent(gpuJobId)}/output`;
  }
  if (outputPathOrUrl.startsWith("/")) {
    return `${baseUrl}${outputPathOrUrl}`;
  }
  const baseOrigin = new URL(baseUrl).origin;
  const parsed = new URL(outputPathOrUrl);
  if (parsed.origin !== baseOrigin) {
    throw new GpuServerError("Refusing to download GPU output from untrusted external origin.", {
      statusCode: 502,
      retryable: false,
    });
  }
  return parsed.toString();
}

function normalizeWorkerStatus(raw) {
  const upper = String(raw || "").trim().toUpperCase();
  if (upper === "WAITING" || upper === "QUEUED") return "WAITING";
  if (upper === "COMPLETED" || upper === "DONE" || upper === "SUCCEEDED") return "COMPLETED";
  if (upper === "FAILED" || upper === "ERROR" || upper === "CANCELLED") return "FAILED";
  return "PROCESSING";
}
