# Seedance API 开发交接

更新时间：2026-12-08

> **恢复开发后的最新状态：** 下文第 2、4、5、6 节保留了恢复开发前的历史快照。当前代码已经完成 Seedance 创建、查询、排队取消、运行配置接入，以及 Android 场景参考图 Base64 上传和结果视频入口；默认仍为 Mock，尚未发起任何真实付费请求。后端现有 27 项测试全部通过。当前仍未完成的是 PostgreSQL Repository、成功视频长期转存、生产鉴权/限流，以及安装 JDK 后的 Android APK 构建验证。最新操作说明以同目录 `README.md` 为准。

## 1. 当前目标

在现有 Android 原生应用（Java + Android SDK）和 TypeScript + Node.js 后端中接入火山方舟 Seedance 视频生成 API。

当前阶段只完成了“真实供应商客户端与配置骨架”，还没有把真实调用接进现有业务接口，也没有产生真实 API 费用。

## 2. Git 状态

- 仓库：`https://github.com/yuwen232/AI-.git`
- 工作分支：`feat/aigc-video`
- 远端已推送到：`2b49e42 Add wedding video prompt choreography`
- 本地新增、尚未推送的提交：
  - `675832e Add Seedance provider client`
  - `4127f76 Document Seedance client setup`
- 尚未提交的代码审查修正：
  - `studio-aigc/server/src/provider/seedance-client.ts`
  - `studio-aigc/server/test/runtime-config.test.ts`
  - `studio-aigc/server/test/seedance-client.test.ts`

不要直接丢弃上述未提交修改。它们补充了 Seedance 基础地址必须使用 HTTPS 的校验，以及相应测试。

## 3. 已完成内容

### 3.1 提示词工程

文件：`studio-aigc/server/src/prompt/video-prompt.ts`

已具备：

- 婚礼视频的正向提示词与负向约束。
- 三段式、有变化的运镜编排，避免单调推进。
- 参考图保真约束，减少主体、空间结构和风格漂移。
- 默认封装摄影与镜头专业参数，不要求普通用户选择。
- 生成任务中会保存提示词包，便于后续追踪和调优。

### 3.2 Seedance 运行配置

文件：`studio-aigc/server/src/config/runtime-config.ts`

已具备：

- 默认使用 `mock`，不会意外产生真实费用。
- 仅在 `AIGC_PROVIDER=seedance` 时要求 API Key 和模型 ID。
- 校验 API 地址必须为 HTTPS。
- 校验请求超时时间。

环境变量示例：`studio-aigc/server/.env.example`

```dotenv
AIGC_PROVIDER=mock
ARK_API_KEY=
ARK_VIDEO_MODEL=
ARK_BASE_URL=https://ark.cn-beijing.volces.com/api/v3
ARK_REQUEST_TIMEOUT_MS=30000
```

真实密钥只能保存在本机 `.env`，不得提交到 Git。`.gitignore` 已忽略 `.env` 与 `.env.*`，并保留 `.env.example`。

### 3.3 Seedance API 客户端

文件：`studio-aigc/server/src/provider/seedance-client.ts`

已具备：

- 创建任务：`POST /contents/generations/tasks`
- 查询任务：`GET /contents/generations/tasks/{id}`
- 支持文字和参考图输入。
- 支持 `generate_audio`、`ratio`、`duration`、`watermark` 参数。
- 将供应商状态映射为内部状态。
- 对超时、网络异常、408、429 和 5xx 标记为可重试错误。
- 校验第三方返回结构，避免异常数据污染业务层。
- 记录结构化日志，但不记录 API Key、完整提示词或完整请求体。
- 支持注入 `fetch` 和日志器，便于测试。

### 3.4 测试

目前共 17 项测试，全部通过，包括：

- 配置缺失和非法配置。
- HTTPS 地址限制。
- 创建与查询任务。
- 状态映射。
- 非法返回结构。
- 超时、限流和服务器错误。
- 日志脱敏。

验证命令：

```bash
cd studio-aigc/server
npm test
```

## 4. 当前尚未完成的关键部分

### 4.1 真实客户端尚未接入主服务

当前 `main.ts` 和路由仍然走 Mock 数据。`loadRuntimeConfig` 与 `SeedanceClient` 已存在，但尚未在服务启动与任务路由中使用。

下一步应增加统一的 Provider 接口或工厂：

- `mock`：继续保留，作为默认开发模式。
- `seedance`：仅显式配置后启用。

不要删除 Mock，否则本地演示和无费用测试会变得困难。

### 4.2 `.env` 尚未自动加载

当前配置读取 `process.env`，但启动脚本尚未加载本地 `.env`。可以使用 Node 自带的 `--env-file=.env`，或在启动入口显式加载；不必为了这一点新增重量级依赖。

### 4.3 幂等控制必须前置

真实视频生成是付费调用。相同请求重试时，如果先调用 Seedance、再写入本地任务，可能重复扣费。

必须在调用供应商之前，以原子方式占用或创建幂等键；同一幂等键只能触发一次付费创建请求。并发请求也必须受到保护。

### 4.4 参考图不能直接传 Android 本地 URI

Android 选择图片后通常得到 `content://...` URI，Seedance 服务无法访问它。真实接入前需要：

1. App 将图片上传到后端或对象存储。
2. 后端获得 Seedance 可访问的 HTTPS URL，或按官方支持格式转成输入。
3. 再创建视频任务。

不要把手机本地路径或 `content://` URI 直接发送给 Seedance。

### 4.5 任务数据还需要扩展

建议为生成任务增加：

- `provider`
- `providerTaskId`
- `providerRequestId`
- `videoUrl`
- `errorCode`
- `errorMessage`
- `totalTokens`
- `createdAt`、`updatedAt`

比赛阶段可以先用内存仓库跑通，再接 PostgreSQL；但接口层最好先通过 Repository 抽象，避免以后重写路由。

### 4.6 成品视频需要及时落盘

Seedance 返回的视频地址通常有有效期。任务成功后应尽快把视频下载到自己的对象存储，并保存长期 URL。不要把供应商临时 URL 当作永久资源。

## 5. 建议实施顺序

1. 检查并提交当前三处未提交的 HTTPS 安全修正。
2. 增加统一 Provider 接口与工厂，默认仍为 Mock。
3. 在服务启动入口加载运行配置，并注入 Provider。
4. 调整任务模型和 Repository，先解决付费调用前的原子幂等占位。
5. 接通创建任务路由：组装现有提示词包，调用 Seedance，并保存 `providerTaskId`。
6. 接通查询任务路由：查询 Seedance，映射状态并保存结果。
7. 增加参考图上传流程，确保得到外网可访问的 HTTPS URL。
8. 成功后下载视频到自有存储，避免临时 URL 失效。
9. 补充取消任务、错误提示、超时与有限重试策略。
10. 完成单元测试和 Mock 集成测试后，再进行一次真实 5 秒视频冒烟测试。
11. 真实测试必须由用户明确授权，因为会产生费用。
12. 验证无误后提交并推送到 `feat/aigc-video`，再发 PR。

## 6. 建议的业务流程

```text
Android 选择参考图
  -> 上传图片
  -> 后端返回 HTTPS 资源地址
  -> Android 提交生成参数
  -> 后端先占用幂等键
  -> 后端组装提示词
  -> Seedance 创建任务
  -> 后端保存 providerTaskId
  -> Android 轮询本地任务接口
  -> 后端查询 Seedance 并同步状态
  -> 成功后下载视频到自有存储
  -> Android 展示长期视频地址
```

## 7. 需要坚持的安全边界

- API Key 只能在后端保存，Android APK 中不能出现密钥。
- 不要在日志、报错或 Git 中输出密钥。
- 默认 Provider 必须保持为 `mock`。
- 自动重试创建任务前必须确认幂等性，否则可能重复扣费。
- 429 与 5xx 可以有限退避重试；业务参数错误不要盲目重试。
- 没有用户明确授权时，不执行真实生成请求。
- 不要将完整用户图片、完整提示词或第三方响应写入普通日志。

## 8. 官方 API 约定（当前实现依据）

- Base URL：`https://ark.cn-beijing.volces.com/api/v3`
- 创建任务：`POST /contents/generations/tasks`
- 查询任务：`GET /contents/generations/tasks/{id}`
- 创建成功返回任务 `id`。
- 常见状态：`queued`、`running`、`cancelled`、`succeeded`、`failed`、`expired`。
- 成功结果通常位于 `content.video_url`。
- 用量通常位于 `usage.total_tokens`。

正式联调前应再次核对火山方舟当前官方文档，尤其是模型 ID、取消接口、图片格式限制和任务有效期，避免接口版本变化。

## 9. 接手后先执行

```bash
git status --short
git log --oneline -5
cd studio-aigc/server
npm test
```

确认 17 项测试仍全部通过，再开始改主流程。

## 10. 下一阶段完成标准

- Mock 模式不受影响。
- Seedance 仅在显式配置后启用。
- 密钥不进入客户端、日志或 Git。
- 同一幂等键不会创建两次付费任务。
- 参考图可通过 HTTPS 被 Seedance 访问。
- 创建、查询、失败和成功流程均有测试。
- 成品视频不依赖短期临时 URL。
- 在一次明确授权的低成本真实测试通过后，推送分支并发起 PR。
