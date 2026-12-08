import test from 'node:test';
import assert from 'node:assert/strict';
import { SeedanceClient, SeedanceError, type ProviderLogEvent } from '../src/provider/seedance-client.ts';

test('rejects an insecure provider base URL before credentials can be sent', () => {
  assert.throws(
    () => new SeedanceClient({ apiKey: 'test-key', model: 'test-model', baseUrl: 'http://ark.example.com/api/v3' }),
    (error: unknown) => error instanceof SeedanceError && error.code === 'INVALID_SEEDANCE_BASE_URL',
  );
});

test('creates an image-to-video task with the documented Seedance request shape', async () => {
  let capturedUrl = '';
  let capturedInit: RequestInit | undefined;
  const events: ProviderLogEvent[] = [];
  const fetchStub: typeof fetch = async (input, init) => {
    capturedUrl = String(input);
    capturedInit = init;
    return Response.json(
      { id: 'cgt-task-123' },
      { status: 200, headers: { 'x-request-id': 'provider-request-1' } },
    );
  };
  const client = new SeedanceClient({
    apiKey: 'secret-key-that-must-not-be-logged',
    model: 'doubao-seedance-test',
    baseUrl: 'https://ark.example.com/api/v3',
    fetch: fetchStub,
    log: (event) => events.push(event),
  });

  const result = await client.createTask({
    prompt: '婚礼视频提示词',
    imageUrls: ['https://assets.example.com/reference.png'],
    requestId: 'local-request-1',
  });

  assert.equal(capturedUrl, 'https://ark.example.com/api/v3/contents/generations/tasks');
  assert.equal(new Headers(capturedInit?.headers).get('authorization'), 'Bearer secret-key-that-must-not-be-logged');
  assert.equal(new Headers(capturedInit?.headers).get('x-request-id'), 'local-request-1');
  assert.deepEqual(JSON.parse(String(capturedInit?.body)), {
    model: 'doubao-seedance-test',
    content: [
      { type: 'text', text: '婚礼视频提示词' },
      {
        type: 'image_url',
        image_url: { url: 'https://assets.example.com/reference.png' },
        role: 'reference_image',
      },
    ],
    generate_audio: false,
    ratio: 'adaptive',
    duration: 5,
    watermark: false,
  });
  assert.deepEqual(result, { providerTaskId: 'cgt-task-123', providerRequestId: 'provider-request-1' });
  assert.equal(JSON.stringify(events).includes('secret-key-that-must-not-be-logged'), false);
  assert.equal(JSON.stringify(events).includes('婚礼视频提示词'), false);
});

test('maps a succeeded provider task to a validated result', async () => {
  const fetchStub: typeof fetch = async () => Response.json({
    id: 'cgt-task-123',
    status: 'succeeded',
    content: { video_url: 'https://video.example.com/result.mp4' },
    usage: { total_tokens: 1234 },
  });
  const client = new SeedanceClient({
    apiKey: 'test-key', model: 'test-model', fetch: fetchStub, log: () => {},
  });

  const result = await client.getTask('cgt-task-123', 'local-request-2');

  assert.deepEqual(result, {
    providerTaskId: 'cgt-task-123',
    status: 'succeeded',
    videoUrl: 'https://video.example.com/result.mp4',
    totalTokens: 1234,
  });
});

test('cancels a queued provider task with the documented DELETE endpoint', async () => {
  let capturedUrl = '';
  let capturedMethod = '';
  const client = new SeedanceClient({
    apiKey: 'test-key',
    model: 'test-model',
    fetch: async (url, init) => {
      capturedUrl = String(url);
      capturedMethod = init?.method ?? '';
      return new Response('{}', { status: 200, headers: { 'x-request-id': 'provider-cancel-1' } });
    },
    log: () => undefined,
  });

  const result = await client.cancelTask('task-to-cancel', 'local-cancel-1');

  assert.match(capturedUrl, /\/contents\/generations\/tasks\/task-to-cancel$/);
  assert.equal(capturedMethod, 'DELETE');
  assert.deepEqual(result, { providerRequestId: 'provider-cancel-1' });
});

test('returns a structured retryable error for provider throttling', async () => {
  const events: ProviderLogEvent[] = [];
  const fetchStub: typeof fetch = async () => Response.json(
    { error: { code: 'RateLimitExceeded', message: '请求过多' } },
    { status: 429, headers: { 'x-request-id': 'provider-request-429' } },
  );
  const client = new SeedanceClient({
    apiKey: 'test-key', model: 'test-model', fetch: fetchStub, log: (event) => events.push(event),
  });

  await assert.rejects(
    () => client.createTask({ prompt: 'test', requestId: 'local-request-3' }),
    (error: unknown) => error instanceof SeedanceError
      && error.code === 'RateLimitExceeded'
      && error.status === 429
      && error.retryable
      && error.providerRequestId === 'provider-request-429',
  );
  assert.equal(events.at(-1)?.event, 'seedance_request_failed');
  assert.equal(events.at(-1)?.requestId, 'local-request-3');
});

test('rejects malformed successful responses from the provider', async () => {
  const fetchStub: typeof fetch = async () => Response.json({ status: 'queued' });
  const client = new SeedanceClient({
    apiKey: 'test-key', model: 'test-model', fetch: fetchStub, log: () => {},
  });

  await assert.rejects(
    () => client.createTask({ prompt: 'test', requestId: 'local-request-4' }),
    (error: unknown) => error instanceof SeedanceError && error.code === 'INVALID_PROVIDER_RESPONSE',
  );
});

test('rejects a succeeded provider task with a non-HTTPS video URL', async () => {
  const client = new SeedanceClient({
    apiKey: 'test-key',
    model: 'test-model',
    fetch: async () => new Response(JSON.stringify({
      id: 'task-unsafe-video',
      status: 'succeeded',
      content: { video_url: 'javascript:alert(1)' },
    }), { status: 200 }),
    log: () => undefined,
  });

  await assert.rejects(
    () => client.getTask('task-unsafe-video', 'local-unsafe-video'),
    (error: unknown) => error instanceof SeedanceError && error.code === 'INVALID_PROVIDER_RESPONSE',
  );
});
