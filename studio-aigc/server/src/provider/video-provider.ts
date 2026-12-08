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
}
