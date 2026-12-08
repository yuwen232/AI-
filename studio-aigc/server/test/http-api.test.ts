import test from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { buildServer } from '../src/http/server-app.ts';
import { VideoProviderError, type VideoProvider } from '../src/provider/video-provider.ts';

const valid = { services: ['婚礼策划'], platforms: ['小红书'], style: '纪实风', topic: '', assetCount: 0 };

async function withApi(run: (baseUrl: string) => Promise<void>, server = buildServer()) {
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const address = server.address();
  try { await run(`http://127.0.0.1:${typeof address === 'object' && address ? address.port : 0}`); }
  finally { server.close(); await once(server, 'close'); }
}

test('health reports mock mode', () => withApi(async (base) => {
  const response = await fetch(`${base}/health`);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { status: 'ok', mode: 'mock' });
}));

test('creates, reads and cancels a job', () => withApi(async (base) => {
  const created = await fetch(`${base}/api/v1/generation-jobs`, {
    method: 'POST', headers: { 'content-type': 'application/json', 'idempotency-key': 'test-key-0001' }, body: JSON.stringify(valid)
  });
  assert.equal(created.status, 201);
  const createdBody = await created.json() as {
    data: { id: string; status: string; prompt: { version: string; positive: string; negative: string } };
  };
  assert.equal(createdBody.data.status, 'queued');
  assert.equal(createdBody.data.prompt.version, 'wedding-video-v1');
  assert.match(createdBody.data.prompt.positive, /三段式运镜/);
  assert.match(createdBody.data.prompt.negative, /固定镜头/);
  const read = await fetch(`${base}/api/v1/generation-jobs/${createdBody.data.id}`);
  assert.equal(read.status, 200);
  const cancelled = await fetch(`${base}/api/v1/generation-jobs/${createdBody.data.id}/cancel`, { method: 'POST' });
  assert.equal(cancelled.status, 200);
  assert.equal(((await cancelled.json()) as { data: { status: string } }).data.status, 'cancelled');
}));

test('replays the same idempotent request and rejects a changed one', () => withApi(async (base) => {
  const options = { method: 'POST', headers: { 'content-type': 'application/json', 'idempotency-key': 'test-key-0002' }, body: JSON.stringify(valid) };
  const first = await fetch(`${base}/api/v1/generation-jobs`, options);
  const second = await fetch(`${base}/api/v1/generation-jobs`, options);
  assert.equal(first.status, 201);
  assert.equal(second.status, 200);
  const conflict = await fetch(`${base}/api/v1/generation-jobs`, { ...options, body: JSON.stringify({ ...valid, style: '真实' }) });
  assert.equal(conflict.status, 409);
}));

test('creates one paid provider task for idempotent Seedance requests and synchronizes its result', () => {
  let createCount = 0;
  let readCount = 0;
  const provider: VideoProvider = {
    async createTask(input) {
      createCount += 1;
      assert.match(input.prompt, /三段式运镜/);
      assert.match(input.prompt, /负向约束/);
      assert.deepEqual(input.imageUrls, ['https://assets.example.com/wedding.png']);
      return { providerTaskId: 'seedance-task-1', providerRequestId: 'provider-create-1' };
    },
    async getTask(providerTaskId, requestId) {
      readCount += 1;
      assert.equal(providerTaskId, 'seedance-task-1');
      assert.ok(requestId.length > 0);
      return {
        providerTaskId,
        providerRequestId: 'provider-read-1',
        status: 'succeeded',
        videoUrl: 'https://video.example.com/result.mp4',
        totalTokens: 1200,
      };
    },
  };
  const server = buildServer({ runtime: { mode: 'seedance', provider } });
  return withApi(async (base) => {
    const body = { ...valid, assetCount: 1, assetUrls: ['https://assets.example.com/wedding.png'] };
    const options = {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'idempotency-key': 'seedance-key-0001' },
      body: JSON.stringify(body),
    };
    const created = await fetch(`${base}/api/v1/generation-jobs`, options);
    const replayed = await fetch(`${base}/api/v1/generation-jobs`, options);
    assert.equal(created.status, 201);
    assert.equal(replayed.status, 200);
    assert.equal(createCount, 1);
    const createdBody = await created.json() as { data: { id: string; providerTaskId: string }; meta: { mode: string } };
    assert.equal(createdBody.data.providerTaskId, 'seedance-task-1');
    assert.equal(createdBody.meta.mode, 'seedance');

    const read = await fetch(`${base}/api/v1/generation-jobs/${createdBody.data.id}`);
    assert.equal(read.status, 200);
    const readBody = await read.json() as { data: { status: string; videoUrl: string; totalTokens: number } };
    assert.equal(readBody.data.status, 'ready');
    assert.equal(readBody.data.videoUrl, 'https://video.example.com/result.mp4');
    assert.equal(readBody.data.totalTokens, 1200);
    assert.equal(readCount, 1);
  }, server);
});

test('rejects Seedance image-to-video requests until every selected asset has a public HTTPS URL', () => {
  const provider: VideoProvider = {
    async createTask() { throw new Error('provider must not be called'); },
    async getTask() { throw new Error('provider must not be called'); },
  };
  const server = buildServer({ runtime: { mode: 'seedance', provider } });
  return withApi(async (base) => {
    const response = await fetch(`${base}/api/v1/generation-jobs`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'idempotency-key': 'seedance-key-0002' },
      body: JSON.stringify({ ...valid, assetCount: 1 }),
    });
    assert.equal(response.status, 400);
    assert.deepEqual(await response.json(), {
      error: { code: 'VALIDATION_ERROR', message: '真实生成前需先上传全部参考素材' },
    });
  }, server);
});

test('returns a stable gateway error when provider status synchronization fails', () => {
  const provider: VideoProvider = {
    async createTask() { return { providerTaskId: 'seedance-task-2' }; },
    async getTask() {
      throw new VideoProviderError({
        code: 'SEEDANCE_TIMEOUT',
        message: 'provider details must not leak',
        retryable: true,
      });
    },
  };
  const server = buildServer({ runtime: { mode: 'seedance', provider } });
  return withApi(async (base) => {
    const created = await fetch(`${base}/api/v1/generation-jobs`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'idempotency-key': 'seedance-key-0003' },
      body: JSON.stringify(valid),
    });
    const id = ((await created.json()) as { data: { id: string } }).data.id;
    const read = await fetch(`${base}/api/v1/generation-jobs/${id}`, {
      headers: { 'x-request-id': 'app-request-123' },
    });
    assert.equal(read.status, 502);
    assert.equal(read.headers.get('x-request-id'), 'app-request-123');
    assert.deepEqual(await read.json(), {
      error: {
        code: 'VIDEO_PROVIDER_ERROR',
        message: '视频生成服务暂时不可用，请稍后重试',
        details: { retryable: true },
      },
    });
  }, server);
});

test('cancels a queued Seedance task through the provider before marking it cancelled', () => {
  let cancelCount = 0;
  const provider: VideoProvider = {
    async createTask() { return { providerTaskId: 'seedance-task-3' }; },
    async getTask(providerTaskId) { return { providerTaskId, status: 'queued' }; },
    async cancelTask(providerTaskId, requestId) {
      cancelCount += 1;
      assert.equal(providerTaskId, 'seedance-task-3');
      assert.ok(requestId.length > 0);
      return { providerRequestId: 'provider-cancel-3' };
    },
  };
  const server = buildServer({ runtime: { mode: 'seedance', provider } });
  return withApi(async (base) => {
    const created = await fetch(`${base}/api/v1/generation-jobs`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'idempotency-key': 'seedance-key-0004' },
      body: JSON.stringify(valid),
    });
    const id = ((await created.json()) as { data: { id: string } }).data.id;
    const cancelled = await fetch(`${base}/api/v1/generation-jobs/${id}/cancel`, { method: 'POST' });
    assert.equal(cancelled.status, 200);
    assert.equal(cancelCount, 1);
    const body = await cancelled.json() as { data: { status: string; providerRequestId: string } };
    assert.equal(body.data.status, 'cancelled');
    assert.equal(body.data.providerRequestId, 'provider-cancel-3');
  }, server);
});
