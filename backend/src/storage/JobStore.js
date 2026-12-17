import fs from "node:fs";
import path from "node:path";

/**
 * Abstract persistence boundary for generation jobs.
 * Default implementation uses atomic local JSON file storage under private storage;
 * can be swapped or mirrored to a Firestore Admin/Cloud SQL store in production.
 */
export class JsonFileJobStore {
  constructor({ storageRoot }) {
    this.jobsDir = path.join(storageRoot, "private", "jobs");
    this.jobsFilePath = path.join(this.jobsDir, "jobs.json");
    fs.mkdirSync(this.jobsDir, { recursive: true, mode: 0o700 });
    this.jobs = this.#loadSync();
    this.writeQueue = Promise.resolve();
  }

  #loadSync() {
    try {
      if (!fs.existsSync(this.jobsFilePath)) return new Map();
      const raw = fs.readFileSync(this.jobsFilePath, "utf8");
      const parsed = JSON.parse(raw);
      if (!Array.isArray(parsed)) return new Map();
      return new Map(parsed.map((job) => [job.jobId, job]));
    } catch {
      return new Map();
    }
  }

  async #flush() {
    const payload = JSON.stringify(Array.from(this.jobs.values()), null, 2);
    const tmpPath = `${this.jobsFilePath}.${process.pid}.tmp`;
    this.writeQueue = this.writeQueue.then(async () => {
      await fs.promises.writeFile(tmpPath, payload, { mode: 0o600 });
      await fs.promises.rename(tmpPath, this.jobsFilePath);
    });
    await this.writeQueue;
  }

  async create(job) {
    this.jobs.set(job.jobId, structuredClone(job));
    await this.#flush();
    return structuredClone(job);
  }

  async getById(jobId) {
    const found = this.jobs.get(jobId);
    return found ? structuredClone(found) : null;
  }

  async update(jobId, updater) {
    const existing = this.jobs.get(jobId);
    if (!existing) return null;
    const next = updater(structuredClone(existing));
    this.jobs.set(jobId, next);
    await this.#flush();
    return structuredClone(next);
  }

  async listByUser(userId, { status = null, limit = 50 } = {}) {
    const all = Array.from(this.jobs.values())
      .filter((job) => job.userId === userId)
      .filter((job) => (!status ? true : job.status === status))
      .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))
      .slice(0, Math.max(1, Math.min(100, limit)));
    return all.map((job) => structuredClone(job));
  }

  async countActiveByUser(userId) {
    let count = 0;
    for (const job of this.jobs.values()) {
      if (job.userId === userId && (job.status === "WAITING" || job.status === "PROCESSING")) {
        count++;
      }
    }
    return count;
  }
}
