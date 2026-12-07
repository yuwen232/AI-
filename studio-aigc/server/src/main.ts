import { buildServer } from './http/server-app.ts';

const port = Number(process.env.PORT ?? 8787);
const host = process.env.HOST ?? '0.0.0.0';
buildServer().listen(port, host, () => {
  console.log(`AIGC Mock API listening on http://${host}:${port}`);
});
