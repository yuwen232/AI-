import { VideoProviderError } from './video-provider.ts';

const DEFAULT_BASE_URL = 'https://ark.cn-beijing.volces.com/api/v3';
const TASKS_PATH = '/contents/generations/tasks';
const TASK_STATUSES = new Set(['queued', 'running', 'cancelled', 'succeeded', 'failed', 'expired']);

export interface ProviderLogEvent {
  event: 'seedance_request_started' | 'seedance_request_succeeded' | 'seedance_request_failed';
  provider: 'seedance';
  operation: 'create_task' | 'get_task' | 'cancel_task';
  requestId: string;
  durationMs?: number;
  statusCode?: number;
  providerRequestId?: string;
  errorCode?: string;
  retryable?: boolean;
}

export interface SeedanceClientOptions {
  apiKey: string;
  model: string;
  baseUrl?: string;
  timeoutMs?: number;
  fetch?: typeof fetch;
  log?: (event: ProviderLogEvent) => void;
}

export interface CreateSeedanceTaskInput {
  prompt: string;
  imageUrls?: string[];
  requestId: string;
  generateAudio?: boolean;
  ratio?: string;
  duration?: number;
  watermark?: boolean;
}

export interface SeedanceTask {
  providerTaskId: string;
  status: 'queued' | 'running' | 'cancelled' | 'succeeded' | 'failed' | 'expired';
  videoUrl?: string;
  totalTokens?: number;
  errorCode?: string;
  errorMessage?: string;
  providerRequestId?: string;
}

export class SeedanceError extends VideoProviderError {
  constructor(options: {
    code: string;
    message: string;
    status?: number;
    providerRequestId?: string;
    retryable?: boolean;
  }) {
    super(options);
    this.name = 'SeedanceError';
  }
}

interface ProviderResponse {
  payload: unknown;
  statusCode: number;
  providerRequestId?: string;
  startedAt: number;
}

export class SeedanceClient {
  readonly #apiKey: string;
  readonly #model: string;
  readonly #baseUrl: string;
  readonly #timeoutMs: number;
  readonly #fetch: typeof fetch;
  readonly #log: (event: ProviderLogEvent) => void;

  constructor(options: SeedanceClientOptions) {
    this.#apiKey = options.apiKey;
    this.#model = options.model;
    this.#baseUrl = normalizeProviderBaseUrl(options.baseUrl ?? DEFAULT_BASE_URL);
    this.#timeoutMs = options.timeoutMs ?? 30000;
    this.#fetch = options.fetch ?? fetch;
    this.#log = options.log ?? ((event) => console.log(JSON.stringify(event)));
  }

  async createTask(input: CreateSeedanceTaskInput): Promise<{
    providerTaskId: string;
    providerRequestId?: string;
  }> {
    const content: unknown[] = [{ type: 'text', text: input.prompt }];
    for (const url of input.imageUrls ?? []) {
      content.push({ type: 'image_url', image_url: { url }, role: 'reference_image' });
    }
    const response = await this.#send('create_task', TASKS_PATH, input.requestId, {
      method: 'POST',
      body: JSON.stringify({
        model: this.#model,
        content,
        generate_audio: input.generateAudio ?? false,
        ratio: input.ratio ?? 'adaptive',
        duration: input.duration ?? 5,
        watermark: input.watermark ?? false,
      }),
    });
    const payload = asRecord(response.payload);
    if (payload == null || typeof payload.id !== 'string' || payload.id.length === 0) {
      throw this.#invalidResponse('create_task', input.requestId, response);
    }
    this.#success('create_task', input.requestId, response);
    return { providerTaskId: payload.id, providerRequestId: response.providerRequestId };
  }

  async getTask(providerTaskId: string, requestId: string): Promise<SeedanceTask> {
    const response = await this.#send(
      'get_task',
      `${TASKS_PATH}/${encodeURIComponent(providerTaskId)}`,
      requestId,
      { method: 'GET' },
    );
    const payload = asRecord(response.payload);
    if (payload == null || typeof payload.id !== 'string' || typeof payload.status !== 'string'
      || !TASK_STATUSES.has(payload.status)) {
      throw this.#invalidResponse('get_task', requestId, response);
    }
    const content = asRecord(payload.content);
    const videoUrl = typeof content?.video_url === 'string' ? content.video_url : undefined;
    if (payload.status === 'succeeded' && (videoUrl == null || !isHttpsUrl(videoUrl))) {
      throw this.#invalidResponse('get_task', requestId, response);
    }
    const usage = asRecord(payload.usage);
    const error = asRecord(payload.error);
    this.#success('get_task', requestId, response);
    const task: SeedanceTask = {
      providerTaskId: payload.id,
      status: payload.status as SeedanceTask['status'],
    };
    if (videoUrl != null) task.videoUrl = videoUrl;
    if (typeof usage?.total_tokens === 'number') task.totalTokens = usage.total_tokens;
    if (typeof error?.code === 'string') task.errorCode = error.code;
    if (typeof error?.message === 'string') task.errorMessage = error.message;
    if (response.providerRequestId != null) task.providerRequestId = response.providerRequestId;
    return task;
  }

  async cancelTask(providerTaskId: string, requestId: string): Promise<{ providerRequestId?: string }> {
    const response = await this.#send(
      'cancel_task',
      `${TASKS_PATH}/${encodeURIComponent(providerTaskId)}`,
      requestId,
      { method: 'DELETE' },
    );
    this.#success('cancel_task', requestId, response);
    return response.providerRequestId == null ? {} : { providerRequestId: response.providerRequestId };
  }

  async #send(
    operation: ProviderLogEvent['operation'],
    path: string,
    requestId: string,
    init: RequestInit,
  ): Promise<ProviderResponse> {
    const startedAt = Date.now();
    this.#log({ event: 'seedance_request_started', provider: 'seedance', operation, requestId });
    let response: Response;
    try {
      response = await this.#fetch(`${this.#baseUrl}${path}`, {
        ...init,
        headers: {
          authorization: `Bearer ${this.#apiKey}`,
          'content-type': 'application/json',
          'x-request-id': requestId,
          ...init.headers,
        },
        signal: AbortSignal.timeout(this.#timeoutMs),
      });
    } catch (error) {
      const timedOut = error instanceof Error && (error.name === 'TimeoutError' || error.name === 'AbortError');
      const providerError = new SeedanceError({
        code: timedOut ? 'SEEDANCE_TIMEOUT' : 'SEEDANCE_NETWORK_ERROR',
        message: timedOut ? 'Seedance 请求超时' : '无法连接 Seedance',
        retryable: true,
      });
      this.#failure(operation, requestId, startedAt, providerError);
      throw providerError;
    }

    const providerRequestId = response.headers.get('x-request-id') ?? undefined;
    const payload = await safeJson(response);
    if (!response.ok) {
      const body = asRecord(payload);
      const providerErrorBody = asRecord(body?.error);
      const providerError = new SeedanceError({
        code: typeof providerErrorBody?.code === 'string'
          ? providerErrorBody.code
          : `SEEDANCE_HTTP_${response.status}`,
        message: typeof providerErrorBody?.message === 'string'
          ? providerErrorBody.message
          : 'Seedance 请求失败',
        status: response.status,
        providerRequestId,
        retryable: response.status === 408 || response.status === 429 || response.status >= 500,
      });
      this.#failure(operation, requestId, startedAt, providerError);
      throw providerError;
    }
    return { payload, statusCode: response.status, providerRequestId, startedAt };
  }

  #invalidResponse(
    operation: ProviderLogEvent['operation'],
    requestId: string,
    response: ProviderResponse,
  ): SeedanceError {
    const error = new SeedanceError({
      code: 'INVALID_PROVIDER_RESPONSE',
      message: 'Seedance 返回了无法识别的数据',
      status: response.statusCode,
      providerRequestId: response.providerRequestId,
    });
    this.#failure(operation, requestId, response.startedAt, error);
    return error;
  }

  #success(operation: ProviderLogEvent['operation'], requestId: string, response: ProviderResponse): void {
    this.#log({
      event: 'seedance_request_succeeded',
      provider: 'seedance',
      operation,
      requestId,
      durationMs: Date.now() - response.startedAt,
      statusCode: response.statusCode,
      providerRequestId: response.providerRequestId,
    });
  }

  #failure(
    operation: ProviderLogEvent['operation'],
    requestId: string,
    startedAt: number,
    error: SeedanceError,
  ): void {
    this.#log({
      event: 'seedance_request_failed',
      provider: 'seedance',
      operation,
      requestId,
      durationMs: Date.now() - startedAt,
      statusCode: error.status,
      providerRequestId: error.providerRequestId,
      errorCode: error.code,
      retryable: error.retryable,
    });
  }
}

function asRecord(value: unknown): Record<string, unknown> | null {
  return value != null && typeof value === 'object' && !Array.isArray(value)
    ? value as Record<string, unknown>
    : null;
}

async function safeJson(response: Response): Promise<unknown> {
  try { return await response.json(); }
  catch { return null; }
}

function normalizeProviderBaseUrl(value: string): string {
  let url: URL;
  try { url = new URL(value); }
  catch {
    throw new SeedanceError({
      code: 'INVALID_SEEDANCE_BASE_URL',
      message: 'Seedance Base URL 必须是有效的 HTTPS 地址',
    });
  }
  if (url.protocol !== 'https:') {
    throw new SeedanceError({
      code: 'INVALID_SEEDANCE_BASE_URL',
      message: 'Seedance Base URL 必须使用 HTTPS',
    });
  }
  return url.toString().replace(/\/$/, '');
}

function isHttpsUrl(value: string): boolean {
  try { return new URL(value).protocol === 'https:'; }
  catch { return false; }
}
