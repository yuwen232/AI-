import test from 'node:test';
import assert from 'node:assert/strict';
import { createJob } from '../src/domain/generation-job.ts';
import { buildVideoPrompt, PROMPT_VERSION } from '../src/prompt/video-prompt.ts';
import { composeProviderPrompt } from '../src/prompt/video-prompt.ts';

const input = {
  services: ['婚礼策划', '婚礼摄影'],
  platforms: ['小红书', '抖音'],
  style: '电影感',
  topic: '新中式山水婚礼',
  assetCount: 1,
};

test('builds a three-stage camera movement prompt from business inputs', () => {
  const prompt = buildVideoPrompt(input);

  assert.equal(prompt.version, PROMPT_VERSION);
  assert.match(prompt.positive, /新中式山水婚礼/);
  assert.match(prompt.positive, /小红书、抖音/);
  assert.match(prompt.positive, /低位.*推进/s);
  assert.match(prompt.positive, /环绕.*抬升/s);
  assert.match(prompt.positive, /减速.*停住/s);
});

test('preserves the reference image and blocks monotonous or unstable motion', () => {
  const prompt = buildVideoPrompt(input);

  assert.match(prompt.positive, /参考图.*视觉基准/s);
  assert.match(prompt.positive, /人物身份.*服装.*场景结构/s);
  assert.match(prompt.negative, /固定镜头/);
  assert.match(prompt.negative, /匀速直推/);
  assert.match(prompt.negative, /无意义旋转/);
  assert.match(prompt.negative, /抖动/);
  assert.match(prompt.negative, /新增人物/);
});

test('attaches the versioned prompt package to every generation job', () => {
  const job = createJob({ ...input, topic: '' }, new Date('2026-01-01T00:00:00.000Z'));

  assert.equal(job.prompt.version, PROMPT_VERSION);
  assert.doesNotMatch(job.prompt.positive, /undefined/);
  assert.doesNotMatch(job.prompt.positive, /选题：\s*[，。]/);
});

test('composes a Seedance prompt within the documented 500-character limit', () => {
  const prompt = buildVideoPrompt({ ...input, topic: '新中式山水婚礼'.repeat(20) });
  const providerPrompt = composeProviderPrompt(prompt);
  assert.ok(providerPrompt.length <= 500);
  assert.match(providerPrompt, /三段式运镜/);
  assert.match(providerPrompt, /负向约束/);
  assert.match(providerPrompt, /人物变脸/);
});
