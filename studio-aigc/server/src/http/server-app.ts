import { createServer, type IncomingMessage, type ServerResponse } from 'node:http';
import { createJob, currentStatus, requestHash, validateInput, ValidationError } from '../domain/generation-job.ts';
import { MemoryStore } from '../infrastructure/memory-store.ts';

export function buildServer(store = new MemoryStore()) {
  return createServer(async (request, response) => {
    try {
      await route(request, response, store);
    } catch (error) {
      const item = error as Error & { code?: string };
      if (error instanceof ValidationError) return json(response, 400, { error: { code: error.code, message: error.message } });
      if (item.code === 'IDEMPOTENCY_KEY_REUSED') return json(response, 409, { error: { code: item.code, message: item.message } });
      if (item.message === 'INVALID_JSON') return json(response, 400, { error: { code: 'INVALID_JSON', message: '请求体不是有效 JSON' } });
      console.error(error);
      return json(response, 500, { error: { code: 'INTERNAL_ERROR', message: '服务暂时不可用' } });
    }
  });
}

async function route(request: IncomingMessage, response: ServerResponse, store: MemoryStore) {
  const method = request.method ?? 'GET';
  const url = new URL(request.url ?? '/', 'http://localhost');
  if (method === 'GET' && url.pathname === '/health') return json(response, 200, { status: 'ok', mode: 'mock' });

  if (method === 'POST' && url.pathname === '/api/v1/generation-jobs') {
    const key = request.headers['idempotency-key'];
    if (typeof key !== 'string' || key.length < 8 || key.length > 128) {
      return json(response, 400, { error: { code: 'INVALID_IDEMPOTENCY_KEY', message: '请提供有效幂等键' } });
    }
    const input = validateInput(await readJson(request));
    const created = store.create(createJob(input), key, requestHash(input));
    return json(response, created.replay ? 200 : 201, present(created.job));
  }

  const match = url.pathname.match(/^\/api\/v1\/generation-jobs\/([0-9a-f-]+)(\/cancel)?$/i);
  if (match != null && method === 'GET' && match[2] == null) {
    const job = store.get(match[1]);
    if (job == null) return notFound(response);
    job.status = currentStatus(job);
    job.updatedAt = new Date().toISOString();
    store.save(job);
    return json(response, 200, present(job));
  }
  if (match != null && method === 'POST' && match[2] === '/cancel') {
    const job = store.get(match[1]);
    if (job == null) return notFound(response);
    if (currentStatus(job) === 'ready') {
      return json(response, 409, { error: { code: 'JOB_TERMINAL', message: '已完成任务不能取消' } });
    }
    job.status = 'cancelled';
    job.updatedAt = new Date().toISOString();
    store.save(job);
    return json(response, 200, present(job));
  }
  return notFound(response);
}

function present(job: ReturnType<typeof createJob>) {
  return { data: job, meta: { mode: 'mock' } };
}

async function readJson(request: IncomingMessage): Promise<unknown> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of request) {
    const buffer = Buffer.from(chunk);
    size += buffer.length;
    if (size > 64 * 1024) throw new ValidationError('请求体过大');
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
