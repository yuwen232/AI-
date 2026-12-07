import type { GenerationJob } from '../domain/generation-job.ts';

interface IdempotencyRecord { requestHash: string; jobId: string }

export class MemoryStore {
  readonly #jobs = new Map<string, GenerationJob>();
  readonly #idempotency = new Map<string, IdempotencyRecord>();

  create(job: GenerationJob, key: string, hash: string): { job: GenerationJob; replay: boolean } {
    const record = this.#idempotency.get(key);
    if (record != null) {
      if (record.requestHash !== hash) {
        throw Object.assign(new Error('同一幂等键不能用于不同请求'), { code: 'IDEMPOTENCY_KEY_REUSED' });
      }
      return { job: structuredClone(this.#jobs.get(record.jobId)!), replay: true };
    }
    this.#jobs.set(job.id, structuredClone(job));
    this.#idempotency.set(key, { requestHash: hash, jobId: job.id });
    return { job: structuredClone(job), replay: false };
  }

  get(id: string): GenerationJob | null {
    const job = this.#jobs.get(id);
    return job == null ? null : structuredClone(job);
  }

  save(job: GenerationJob): void { this.#jobs.set(job.id, structuredClone(job)); }
}
