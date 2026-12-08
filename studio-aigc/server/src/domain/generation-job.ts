import { createHash, randomUUID } from 'node:crypto';
import { buildVideoPrompt, type VideoPrompt } from '../prompt/video-prompt.ts';

export const SERVICES = new Set(['婚礼策划', '婚纱', '婚礼摄影', '婚礼妆容']);
export const PLATFORMS = new Set(['小红书', '抖音', '视频号', '快手']);
export const STYLES = new Set(['画风唯美', '真实', '电影感', '纪实风']);

export type JobStatus = 'queued' | 'scripting' | 'storyboarding' | 'rendering' | 'ready' | 'cancelled' | 'failed';

export interface CreateJobInput {
  services: string[];
  platforms: string[];
  style: string;
  topic?: string;
  assetCount: number;
  assetUrls?: string[];
}

export interface GenerationJob {
  id: string;
  services: string[];
  platforms: string[];
  style: string;
  topic?: string;
  assetCount: number;
  prompt: VideoPrompt;
  status: JobStatus;
  provider: 'mock' | 'seedance';
  providerTaskId?: string;
  providerRequestId?: string;
  videoUrl?: string;
  totalTokens?: number;
  errorCode?: string;
  errorMessage?: string;
  createdAt: string;
  updatedAt: string;
}

export class ValidationError extends Error {
  readonly code = 'VALIDATION_ERROR';
}

export function validateInput(value: unknown): CreateJobInput {
  if (value == null || typeof value !== 'object') throw new ValidationError('请求体必须是对象');
  const body = value as Record<string, unknown>;
  const services = stringArray(body.services, 'services');
  const platforms = stringArray(body.platforms, 'platforms');
  if (services.length === 0 || !services.every((item) => SERVICES.has(item))) {
    throw new ValidationError('请至少选择一项有效服务');
  }
  if (platforms.length === 0 || !platforms.every((item) => PLATFORMS.has(item))) {
    throw new ValidationError('请至少选择一个有效平台');
  }
  if (typeof body.style !== 'string' || !STYLES.has(body.style)) {
    throw new ValidationError('请选择有效的视频风格');
  }
  const topic = body.topic == null ? '' : body.topic;
  if (typeof topic !== 'string' || topic.length > 120) throw new ValidationError('选题不能超过 120 个字符');
  if (!Number.isInteger(body.assetCount) || Number(body.assetCount) < 0 || Number(body.assetCount) > 10) {
    throw new ValidationError('素材数量必须在 0 到 10 之间');
  }
  const assetUrls = optionalHttpsUrls(body.assetUrls);
  if (assetUrls.length > Number(body.assetCount)) {
    throw new ValidationError('参考素材地址不能多于素材数量');
  }
  const input: CreateJobInput = { services, platforms, style: body.style, topic, assetCount: Number(body.assetCount) };
  if (assetUrls.length > 0) input.assetUrls = assetUrls;
  return input;
}

function stringArray(value: unknown, field: string): string[] {
  if (!Array.isArray(value) || !value.every((item) => typeof item === 'string')) {
    throw new ValidationError(`${field} 必须是字符串数组`);
  }
  return [...new Set(value)];
}

export function createJob(
  input: CreateJobInput,
  now = new Date(),
  provider: GenerationJob['provider'] = 'mock',
): GenerationJob {
  const timestamp = now.toISOString();
  return {
    id: randomUUID(),
    services: input.services,
    platforms: input.platforms,
    style: input.style,
    topic: input.topic,
    assetCount: input.assetCount,
    prompt: buildVideoPrompt(input),
    status: 'queued',
    provider,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

export function currentStatus(job: GenerationJob, now = new Date()): JobStatus {
  if (job.status === 'cancelled' || job.status === 'failed' || job.status === 'ready') return job.status;
  const elapsed = Math.max(0, now.getTime() - Date.parse(job.createdAt));
  if (elapsed < 1500) return 'queued';
  if (elapsed < 3000) return 'scripting';
  if (elapsed < 5000) return 'storyboarding';
  if (elapsed < 8000) return 'rendering';
  return 'ready';
}

export function requestHash(input: CreateJobInput): string {
  return createHash('sha256').update(JSON.stringify(input)).digest('hex');
}

function optionalHttpsUrls(value: unknown): string[] {
  if (value == null) return [];
  if (!Array.isArray(value) || !value.every((item) => typeof item === 'string')) {
    throw new ValidationError('assetUrls 必须是字符串数组');
  }
  const urls = [...new Set(value)];
  if (urls.length > 10) throw new ValidationError('参考素材地址最多 10 个');
  for (const value of urls) {
    if (/^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/]+={0,2}$/.test(value)) continue;
    let url: URL;
    try { url = new URL(value); }
    catch { throw new ValidationError('参考素材必须使用公网 HTTPS 地址或图片 Base64'); }
    if (url.protocol !== 'https:') {
      throw new ValidationError('参考素材必须使用公网 HTTPS 地址或图片 Base64');
    }
  }
  return urls;
}
