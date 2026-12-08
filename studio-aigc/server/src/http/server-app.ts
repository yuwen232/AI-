import { randomUUID } from 'node:crypto';
import { createServer, type IncomingMessage, type ServerResponse } from 'node:http';
import { createJob, currentStatus, requestHash, validateInput, ValidationError } from '../domain/generation-job.ts';
import type { GenerationJob, JobStatus } from '../domain/generation-job.ts';
import { MemoryStore } from '../infrastructure/memory-store.ts';
import { VideoProviderError, type VideoProvider, type VideoTaskResult } from '../provider/video-provider.ts';
import { composeProviderPrompt } from '../prompt/video-prompt.ts';

export type ServerRuntime = { mode: 'mock' } | { mode: 'seedance'; provider: VideoProvider };

interface ServerOptions {
  runtime?: ServerRuntime;
  store?: MemoryStore;
}

export function buildServer(options: ServerOptions = {}) {
  const runtime = options.runtime ?? { mode: 'mock' };
  const store = options.store ?? new MemoryStore();
  return createServer(async (request, response) => {
    const requestId = requestIdFrom(request);
    response.setHeader('x-request-id', requestId);
    try {
      await route(request, response, store, runtime, requestId);
    } catch (error) {
      const item = error as Error & { code?: string };
      if (error instanceof ValidationError) return json(response, 400, { error: { code: error.code, message: error.message } });
      if (item.code === 'IDEMPOTENCY_KEY_REUSED') return json(response, 409, { error: { code: item.code, message: item.message } });
      if (item.message === 'INVALID_JSON') return json(response, 400, { error: { code: 'INVALID_JSON', message: '请求体不是有效 JSON' } });
      if (error instanceof VideoProviderError) {
        return json(response, 502, {
          error: {
            code: 'VIDEO_PROVIDER_ERROR',
            message: '视频生成服务暂时不可用，请稍后重试',
            details: { retryable: error.retryable },
          },
        });
      }
      console.error(JSON.stringify({ event: 'http_request_failed', requestId, errorCode: item.code ?? 'INTERNAL_ERROR' }));
      return json(response, 500, { error: { code: 'INTERNAL_ERROR', message: '服务暂时不可用' } });
    }
  });
}

async function route(
  request: IncomingMessage,
  response: ServerResponse,
  store: MemoryStore,
  runtime: ServerRuntime,
  requestId: string,
) {
  const method = request.method ?? 'GET';
  const url = new URL(request.url ?? '/', 'http://localhost');
  if (method === 'GET' && url.pathname === '/health') return json(response, 200, { status: 'ok', mode: runtime.mode });

  if (method === 'POST' && url.pathname === '/api/v1/generation-jobs') {
    const key = request.headers['idempotency-key'];
    if (typeof key !== 'string' || key.length < 8 || key.length > 128) {
      return json(response, 400, { error: { code: 'INVALID_IDEMPOTENCY_KEY', message: '请提供有效幂等键' } });
    }
    const input = validateInput(await readJson(request));
    if (runtime.mode === 'seedance' && input.assetCount !== (input.assetUrls?.length ?? 0)) {
      throw new ValidationError('真实生成前需先上传全部参考素材');
    }
    const created = store.create(createJob(input, new Date(), runtime.mode), key, requestHash(input));
    if (created.replay || runtime.mode === 'mock') {
      return json(response, created.replay ? 200 : 201, present(created.job, runtime.mode));
    }
    try {
      const providerTask = await runtime.provider.createTask({
        prompt: composeProviderPrompt(created.job.prompt),
        imageUrls: input.assetUrls,
        requestId,
        generateAudio: false,
        ratio: 'adaptive',
        duration: 5,
        watermark: false,
      });
      created.job.providerTaskId = providerTask.providerTaskId;
      created.job.providerRequestId = providerTask.providerRequestId;
    } catch (error) {
      const providerError = error as Error & { code?: string; providerRequestId?: string };
      created.job.status = 'failed';
      created.job.errorCode = providerError.code ?? 'PROVIDER_CREATE_FAILED';
      created.job.errorMessage = '视频生成任务提交失败';
      created.job.providerRequestId = providerError.providerRequestId;
    }
    created.job.updatedAt = new Date().toISOString();
    store.save(created.job);
    return json(response, 201, present(created.job, runtime.mode));
  }

  const match = url.pathname.match(/^\/api\/v1\/generation-jobs\/([0-9a-f-]+)(\/cancel)?$/i);
  if (match != null && method === 'GET' && match[2] == null) {
    const job = store.get(match[1]);
    if (job == null) return notFound(response);
    if (runtime.mode === 'seedance' && job.providerTaskId != null && !isTerminal(job.status)) {
      const providerTask = await runtime.provider.getTask(job.providerTaskId, requestId);
      applyProviderTask(job, providerTask);
    } else if (runtime.mode === 'mock') {
      job.status = currentStatus(job);
    }
    job.updatedAt = new Date().toISOString();
    store.save(job);
    return json(response, 200, present(job, runtime.mode));
  }
  if (match != null && method === 'POST' && match[2] === '/cancel') {
    const job = store.get(match[1]);
    if (job == null) return notFound(response);
    if (isTerminal(runtime.mode === 'mock' ? currentStatus(job) : job.status)) {
      return json(response, 409, { error: { code: 'JOB_TERMINAL', message: '已完成任务不能取消' } });
    }
    if (runtime.mode === 'seedance' && job.providerTaskId != null) {
      if (job.status !== 'queued') {
        return json(response, 409, {
          error: { code: 'JOB_NOT_CANCELLABLE', message: '只有排队中的真实视频任务可以取消' },
        });
      }
      if (runtime.provider.cancelTask == null) {
        return json(response, 409, {
          error: { code: 'PROVIDER_CANCEL_UNSUPPORTED', message: '当前视频服务不支持取消任务' },
        });
      }
      const cancelled = await runtime.provider.cancelTask(job.providerTaskId, requestId);
      job.providerRequestId = cancelled.providerRequestId ?? job.providerRequestId;
    }
    job.status = 'cancelled';
    job.updatedAt = new Date().toISOString();
    store.save(job);
    return json(response, 200, present(job, runtime.mode));
  }
  return notFound(response);
}

function present(job: GenerationJob, mode: ServerRuntime['mode']) {
  return { data: job, meta: { mode } };
}

async function readJson(request: IncomingMessage): Promise<unknown> {
  const chunks: Buffer[] = [];
  let size = 0;
  const maxBodyBytes = 16 * 1024 * 1024;
  for await (const chunk of request) {
    const buffer = Buffer.from(chunk);
    size += buffer.length;
    if (size > maxBodyBytes) throw new ValidationError('请求体过大，参考图压缩后总计不能超过 16 MB');
    chunks.push(buffer);
  }
  try { return JSON.parse(Buffer.concat(chunks).toString('utf8')); }
  catch { throw new Error('INVALID_JSON'); }
}

function notFound(response: ServerResponse) {
  return json(response, 404, { error: { code: 'NOT_FOUND', message: '任务不存在' } });
}

function json(response: ServerResponse, status: number, body: unknown) {
  const data = JSON.stringify(body);
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'content-length': Buffer.byteLength(data) });
  response.end(data);
}

function requestIdFrom(request: IncomingMessage): string {
  const value = request.headers['x-request-id'];
  return typeof value === 'string' && value.length > 0 && value.length <= 128 ? value : randomUUID();
}

function isTerminal(status: JobStatus): boolean {
  return status === 'ready' || status === 'cancelled' || status === 'failed';
}

function applyProviderTask(job: GenerationJob, task: VideoTaskResult): void {
  const statuses: Record<VideoTaskResult['status'], JobStatus> = {
    queued: 'queued',
    running: 'rendering',
    cancelled: 'cancelled',
    succeeded: 'ready',
    failed: 'failed',
    expired: 'failed',
  };
  job.status = statuses[task.status];
  job.providerRequestId = task.providerRequestId ?? job.providerRequestId;
  job.videoUrl = task.videoUrl;
  job.totalTokens = task.totalTokens;
  job.errorCode = task.errorCode ?? (task.status === 'expired' ? 'PROVIDER_TASK_EXPIRED' : undefined);
  job.errorMessage = task.errorMessage;
}
