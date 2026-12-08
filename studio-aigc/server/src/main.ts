import { existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { createServerRuntime } from './config/server-runtime.ts';
import { loadRuntimeConfig } from './config/runtime-config.ts';
import { buildServer } from './http/server-app.ts';

const envFile = fileURLToPath(new URL('../.env', import.meta.url));
if (existsSync(envFile)) process.loadEnvFile(envFile);

const port = Number(process.env.PORT ?? 8787);
const host = process.env.HOST ?? '0.0.0.0';
const runtime = createServerRuntime(loadRuntimeConfig());
buildServer({ runtime }).listen(port, host, () => {
  console.log(JSON.stringify({ event: 'server_started', host, port, mode: runtime.mode }));
});
