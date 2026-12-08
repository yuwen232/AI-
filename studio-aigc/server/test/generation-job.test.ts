import test from 'node:test';
import assert from 'node:assert/strict';
import { createJob, currentStatus, validateInput, ValidationError } from '../src/domain/generation-job.ts';

const valid = { services: ['婚礼策划'], platforms: ['小红书'], style: '纪实风', topic: '80 人晚宴', assetCount: 2 };

test('validates supported generation input', () => {
  assert.deepEqual(validateInput(valid), valid);
});

test('rejects unsupported platform', () => {
  assert.throws(() => validateInput({ ...valid, platforms: ['未知平台'] }), ValidationError);
});

test('accepts public HTTPS URLs or image Base64 and rejects device-local references', () => {
  assert.deepEqual(
    validateInput({ ...valid, assetCount: 1, assetUrls: ['https://assets.example.com/wedding.png'] }),
    { ...valid, assetCount: 1, assetUrls: ['https://assets.example.com/wedding.png'] },
  );
  const dataUrl = 'data:image/jpeg;base64,aGVsbG8=';
  assert.deepEqual(
    validateInput({ ...valid, assetCount: 1, assetUrls: [dataUrl] }),
    { ...valid, assetCount: 1, assetUrls: [dataUrl] },
  );
  assert.throws(
    () => validateInput({ ...valid, assetCount: 1, assetUrls: ['content://local/image'] }),
    (error: unknown) => error instanceof ValidationError && /Base64/.test(error.message),
  );
});

test('moves through mock stages based on server time', () => {
  const job = createJob(valid, new Date('2026-01-01T00:00:00.000Z'));
  assert.equal(currentStatus(job, new Date('2026-01-01T00:00:04.000Z')), 'storyboarding');
  assert.equal(currentStatus(job, new Date('2026-01-01T00:00:08.000Z')), 'ready');
});
