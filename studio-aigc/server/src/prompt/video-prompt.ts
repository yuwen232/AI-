export const PROMPT_VERSION = 'wedding-video-v1';

export interface VideoPromptInput {
  services: string[];
  platforms: string[];
  style: string;
  topic?: string;
  assetCount: number;
}

export interface VideoPrompt {
  version: typeof PROMPT_VERSION;
  positive: string;
  negative: string;
}

const PROVIDER_PROMPT_LIMIT = 500;

export function buildVideoPrompt(input: VideoPromptInput): VideoPrompt {
  const topic = input.topic?.trim();
  const businessContext = [
    `业务类型：${input.services.join('、')}`,
    `发布平台：${input.platforms.join('、')}`,
    `整体风格：${input.style}`,
    topic ? `内容选题：${topic}` : null,
  ].filter((item): item is string => item != null).join('；');

  const referenceRule = input.assetCount > 0
    ? '以用户上传的参考图作为视觉基准，保持人物身份、五官、服装、婚礼场景结构、主色调和核心装置稳定。'
    : '如果后续提供参考图，以参考图作为视觉基准，保持人物身份、服装和场景结构稳定。';

  const positive = [
    `生成一支高级、有叙事推进感的婚礼短视频。${businessContext}。`,
    referenceRule,
    '采用连续且有层次的三段式运镜：开场从前景遮挡或场景细节后方低位缓慢推进，先建立空间氛围，再自然显露婚礼主体；中段沿主体右侧平滑环绕并轻微抬升，利用前景、中景与背景的视差依次揭示舞台装置、花艺、灯光和人物关系；结尾继续靠近核心人物或标志性装置，镜头逐步减速后自然停住，形成有记忆点的收束画面。',
    '画面中的纱幔、烛火、水面倒影、花叶和衣摆只做轻柔自然的动态响应；主体动作克制真实，镜头运动平滑连贯，转场由遮挡、景深变化或主体经过画面自然完成。',
    '整体保持婚礼现场的真实空间感、精致材质和情绪氛围，开头有吸引力，中段有信息揭示，结尾有情绪落点。',
  ].join('\n');

  const negative = [
    '固定镜头、单调的匀速直推、从头到尾同一速度、无意义旋转、突然变焦、甩镜、手持抖动、镜头瞬移、运动方向反复跳变。',
    '人物变脸、五官漂移、肢体畸形、服装变形、主体穿模、场景结构改变、物体凭空出现或消失、新增人物。',
    '过度特效、廉价光效、画面闪烁、曝光突变、颜色漂移、文字、水印、品牌标识。',
  ].join('\n');

  return { version: PROMPT_VERSION, positive, negative };
}

export function composeProviderPrompt(prompt: VideoPrompt): string {
  const negativeSection = `\n\n负向约束：\n${prompt.negative}`;
  const positiveLimit = PROVIDER_PROMPT_LIMIT - negativeSection.length;
  const positive = prompt.positive.length > positiveLimit
    ? prompt.positive.slice(0, positiveLimit).trimEnd()
    : prompt.positive;
  return `${positive}${negativeSection}`;
}
