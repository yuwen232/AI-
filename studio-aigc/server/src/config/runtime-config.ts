export type RuntimeConfig =
  | { provider: 'mock' }
  | {
      provider: 'seedance';
      apiKey: string;
      model: string;
      baseUrl: string;
      timeoutMs: number;
    };

type Environment = Record<string, string | undefined>;

export class ConfigError extends Error {
  readonly code: string;

  constructor(code: string, message: string) {
    super(message);
    this.name = 'ConfigError';
    this.code = code;
  }
}

export function loadRuntimeConfig(env: Environment = process.env): RuntimeConfig {
  const provider = env.AIGC_PROVIDER?.trim() || 'mock';
  if (provider === 'mock') return { provider: 'mock' };
  if (provider !== 'seedance') {
    throw new ConfigError('INVALID_AIGC_PROVIDER', 'AIGC_PROVIDER 仅支持 mock 或 seedance');
  }

  const apiKey = required(env.ARK_API_KEY, 'MISSING_ARK_API_KEY', '缺少 ARK_API_KEY');
  const model = required(env.ARK_VIDEO_MODEL, 'MISSING_ARK_VIDEO_MODEL', '缺少 ARK_VIDEO_MODEL');
  const baseUrl = normalizeBaseUrl(env.ARK_BASE_URL ?? 'https://ark.cn-beijing.volces.com/api/v3');
  const timeoutMs = positiveInteger(env.ARK_REQUEST_TIMEOUT_MS ?? '30000', 'ARK_REQUEST_TIMEOUT_MS');

  return { provider: 'seedance', apiKey, model, baseUrl, timeoutMs };
}

function required(value: string | undefined, code: string, message: string): string {
  const normalized = value?.trim();
  if (!normalized) throw new ConfigError(code, message);
  return normalized;
}

function normalizeBaseUrl(value: string): string {
  let url: URL;
  try { url = new URL(value); }
  catch { throw new ConfigError('INVALID_ARK_BASE_URL', 'ARK_BASE_URL 必须是有效的 HTTPS 地址'); }
  if (url.protocol !== 'https:') {
    throw new ConfigError('INVALID_ARK_BASE_URL', 'ARK_BASE_URL 必须使用 HTTPS');
  }
  return url.toString().replace(/\/$/, '');
}

function positiveInteger(value: string, field: string): number {
  const parsed = Number(value);
  if (!Number.isInteger(parsed) || parsed < 1000 || parsed > 120000) {
    throw new ConfigError(`INVALID_${field}`, `${field} 必须是 1000 到 120000 之间的整数`);
  }
  return parsed;
}
