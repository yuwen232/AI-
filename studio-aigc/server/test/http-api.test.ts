import test from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { buildServer } from '../src/http/server-app.ts';

const valid = { services: ['婚礼策划'], platforms: ['小红书'], style: '纪实风', topic: '', assetCount: 0 };

async function withApi(run: (baseUrl: string) => Promise<void>) {
  const server = buildServer().listen(0, '127.0.0.1');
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
