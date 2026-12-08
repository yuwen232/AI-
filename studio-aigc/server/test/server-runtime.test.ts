import test from 'node:test';
import assert from 'node:assert/strict';
import { createServerRuntime } from '../src/config/server-runtime.ts';
import type { SeedanceClientOptions } from '../src/provider/seedance-client.ts';
import type { VideoProvider } from '../src/provider/video-provider.ts';

test('keeps the zero-cost mock runtime as the default', () => {
  let factoryCalled = false;
  const runtime = createServerRuntime({ provider: 'mock' }, () => {
    factoryCalled = true;
    throw new Error('factory must not be called');
  });

  assert.deepEqual(runtime, { mode: 'mock' });
  assert.equal(factoryCalled, false);
});

test('builds a Seedance provider only from validated server-side configuration', () => {
  let captured: SeedanceClientOptions | undefined;
  const provider: VideoProvider = {
    async createTask() { return { providerTaskId: 'task-1' }; },
    async getTask(providerTaskId) { return { providerTaskId, status: 'queued' }; },
  };
  const runtime = createServerRuntime({
    provider: 'seedance',
    apiKey: 'server-secret',
    model: 'seedance-model',
    baseUrl: 'https://ark.example.com/api/v3',
    timeoutMs: 45000,
  }, (options) => {
    captured = options;
    return provider;
  });

  assert.equal(runtime.mode, 'seedance');
  assert.deepEqual(captured, {
    apiKey: 'server-secret',
    model: 'seedance-model',
    baseUrl: 'https://ark.example.com/api/v3',
    timeoutMs: 45000,
  });
});
