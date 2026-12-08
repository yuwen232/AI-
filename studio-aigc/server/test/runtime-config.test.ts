import test from 'node:test';
import assert from 'node:assert/strict';
import { ConfigError, loadRuntimeConfig } from '../src/config/runtime-config.ts';

test('defaults to the zero-cost mock provider without credentials', () => {
  const config = loadRuntimeConfig({});

  assert.deepEqual(config, { provider: 'mock' });
});

test('requires credentials and a model when Seedance is enabled', () => {
  assert.throws(
    () => loadRuntimeConfig({ AIGC_PROVIDER: 'seedance' }),
    (error: unknown) => error instanceof ConfigError && error.code === 'MISSING_ARK_API_KEY',
  );
  assert.throws(
    () => loadRuntimeConfig({ AIGC_PROVIDER: 'seedance', ARK_API_KEY: 'test-key' }),
    (error: unknown) => error instanceof ConfigError && error.code === 'MISSING_ARK_VIDEO_MODEL',
  );
});

test('loads a validated Seedance configuration from environment values', () => {
  const config = loadRuntimeConfig({
    AIGC_PROVIDER: 'seedance',
    ARK_API_KEY: 'test-secret-key',
    ARK_VIDEO_MODEL: 'doubao-seedance-test',
    ARK_BASE_URL: 'https://ark.example.com/api/v3/',
    ARK_REQUEST_TIMEOUT_MS: '45000',
  });

  assert.deepEqual(config, {
    provider: 'seedance',
    apiKey: 'test-secret-key',
    model: 'doubao-seedance-test',
    baseUrl: 'https://ark.example.com/api/v3',
    timeoutMs: 45000,
  });
});
