import { RateLimitError } from "../errors/LufashErrors.js";

export class RateLimiter {
  constructor({ maxRequests = 30, windowMs = 60_000 } = {}) {
    this.maxRequests = maxRequests;
    this.windowMs = windowMs;
    this.buckets = new Map();
  }

  consume(userId, nowMs = Date.now()) {
    const cutoff = nowMs - this.windowMs;
    const existing = this.buckets.get(userId) || [];
    const active = existing.filter((ts) => ts > cutoff);

    if (active.length >= this.maxRequests) {
      const oldest = active[0] ?? nowMs;
      const retryAfterSec = Math.max(1, Math.ceil((oldest + this.windowMs - nowMs) / 1000));
      this.buckets.set(userId, active);
      throw new RateLimitError(retryAfterSec);
    }

    active.push(nowMs);
    this.buckets.set(userId, active);
    return {
      remaining: Math.max(0, this.maxRequests - active.length),
      limit: this.maxRequests,
      resetAtMs: (active[0] ?? nowMs) + this.windowMs,
    };
  }
}
