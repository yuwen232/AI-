import type { RuntimeConfig } from './runtime-config.ts';
import { SeedanceClient, type SeedanceClientOptions } from '../provider/seedance-client.ts';
import type { VideoProvider } from '../provider/video-provider.ts';
import type { ServerRuntime } from '../http/server-app.ts';

type SeedanceFactory = (options: SeedanceClientOptions) => VideoProvider;

export function createServerRuntime(
  config: RuntimeConfig,
  factory: SeedanceFactory = (options) => new SeedanceClient(options),
): ServerRuntime {
  if (config.provider === 'mock') return { mode: 'mock' };
  return {
    mode: 'seedance',
    provider: factory({
      apiKey: config.apiKey,
      model: config.model,
      baseUrl: config.baseUrl,
      timeoutMs: config.timeoutMs,
    }),
  };
}
