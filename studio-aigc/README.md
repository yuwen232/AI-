# 生意搭子 Android — AIGC 视频工作台

本仓库是生意搭子 Android 原生项目中的 AIGC 视频模块首个可联调版本。

## 当前完成范围

- Java + Android SDK 原生界面，风格选用“花影工作台”。
- 选择图片/视频素材、服务类型、发布平台、视频风格和选题。
- Android 通过 HTTP 创建、轮询和取消生成任务。
- TypeScript + Node.js Mock 服务，包含参数校验、幂等控制和任务状态流转。
- 后端自动生成 `wedding-video-v1` 提示词包，默认包含三段式运镜、参考素材保真和负面约束，不向用户暴露摄影专业参数。
- PostgreSQL 首版迁移脚本。
- 不调用真实生视频 API，不产生供应商费用。

## 本地联调

要求：JDK 17、Android SDK 35、Node.js 22.18 或更高版本。

1. 启动后端：进入 `server` 后执行 `npm start`，服务监听 `8787` 端口。
2. 用 Android 模拟器运行 Debug 包。Debug 包通过 `10.0.2.2:8787` 访问宿主机。
3. 在 App 中提交任务，界面会从服务端读取 `queued / scripting / storyboarding / rendering / ready` 状态，也支持取消。

创建任务后，Mock API 会在 `data.prompt` 返回 `version / positive / negative`，便于联调和在接入 Seedance 前直接复制到真实模型测试。用户选择的服务、平台、风格和选题会进入提示词，复杂运镜由后端模板自动补齐。

运行测试：

```text
cd server && npm test
./gradlew testDebugUnitTest assembleDebug
```

## 接入真实视频 API 前

需要补齐供应商选型、异步回调验签、素材对象存储、失败重试、限流、费用控制和 PostgreSQL repository。正式环境必须替换 `BuildConfig.AIGC_API_BASE_URL`，并使用 HTTPS。

## Seedance API 模块（第一阶段）

后端已提供 Seedance 创建任务和查询任务客户端，接口按火山方舟异步任务模型实现，并校验第三方响应。当前业务路由仍默认使用 Mock，不会产生供应商费用。

本地配置步骤：

1. 将 `server/.env.example` 复制为 `server/.env`。
2. 保持 `AIGC_PROVIDER=mock`，或在真实联调时改为 `seedance` 并填写 `ARK_API_KEY` 与 `ARK_VIDEO_MODEL`。
3. `.env` 已被 Git 忽略；只能提交不含密钥的 `.env.example`。

外部调用日志只记录本地 `requestId`、火山方舟 `providerRequestId`、耗时、状态码和错误码，不记录 API Key、提示词或完整请求体。排查问题时优先使用两个 request ID 串联本地任务和供应商请求。

下一阶段会把该客户端接入现有创建/轮询路由，并增加素材公网存储；在此之前，即使本地配置了 Key，现有 App 请求仍走 Mock。
