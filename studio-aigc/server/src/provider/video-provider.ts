export interface CreateVideoTaskInput {
  prompt: string;
  imageUrls?: string[];
  requestId: string;
  generateAudio?: boolean;
  ratio?: string;
  duration?: number;
  watermark?: boolean;
}

export interface CreatedVideoTask {
  providerTaskId: string;
  providerRequestId?: string;
}

export interface VideoTaskResult {
  providerTaskId: string;
  status: 'queued' | 'running' | 'cancelled' | 'succeeded' | 'failed' | 'expired';
  videoUrl?: string;
  totalTokens?: number;
  errorCode?: string;
  errorMessage?: string;
  providerRequestId?: string;
}

export interface VideoProvider {
  createTask(input: CreateVideoTaskInput): Promise<CreatedVideoTask>;
  getTask(providerTaskId: string, requestId: string): Promise<VideoTaskResult>;
  cancelTask?(providerTaskId: string, requestId: string): Promise<{ providerRequestId?: string }>;
}

export class VideoProviderError extends Error {
  readonly code: string;
  readonly status?: number;
  readonly providerRequestId?: string;
  readonly retryable: boolean;

  constructor(options: {
    code: string;
    message: string;
    status?: number;
    providerRequestId?: string;
    retryable?: boolean;
  }) {
    super(options.message);
    this.name = 'VideoProviderError';
    this.code = options.code;
    this.status = options.status;
    this.providerRequestId = options.providerRequestId;
    this.retryable = options.retryable ?? false;
  }
}
