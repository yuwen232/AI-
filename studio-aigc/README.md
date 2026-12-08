# 生意搭子 Android — AIGC 视频工作台

本仓库是生意搭子 Android 原生项目中的 AIGC 视频模块首个可联调版本。

## 当前完成范围

- Java + Android SDK 原生界面，风格选用“花影工作台”。
- 选择婚礼场景参考图、服务类型、发布平台、视频风格和选题。
- Android 通过 HTTP 创建、轮询和取消生成任务，并可打开生成结果。
- Android 会把选中的 JPEG、PNG 或 WebP 场景参考图转成 Base64 交给后端；单张上限 4 MB，总计上限 10 MB。
- TypeScript + Node.js 服务包含参数校验、幂等控制、任务状态流转，以及可选的 Seedance 真实供应商接入。
- 后端自动生成 `wedding-video-v1` 提示词包，默认包含三段式运镜、参考素材保真和负面约束，不向用户暴露摄影专业参数。
- PostgreSQL 首版迁移脚本。
- 默认仍为 Mock，不产生供应商费用；只有后端明确配置 `AIGC_PROVIDER=seedance` 才会调用真实接口。

## 本地联调

要求：JDK 17、Android SDK 35、Node.js 22.18 或更高版本。

1. 启动后端：进入 `server` 后执行 `npm start`，服务监听 `8787` 端口。没有 `.env` 时默认使用 Mock。
2. 用 Android 模拟器运行 Debug 包。Debug 包通过 `10.0.2.2:8787` 访问宿主机。
3. 在 App 中提交任务，界面会从服务端读取 `queued / scripting / storyboarding / rendering / ready / failed` 状态，也支持取消。

创建任务后，Mock API 会在 `data.prompt` 返回 `version / positive / negative`，便于联调和在接入 Seedance 前直接复制到真实模型测试。用户选择的服务、平台、风格和选题会进入提示词，复杂运镜由后端模板自动补齐。

运行测试：

```text
cd server && npm test
./gradlew testDebugUnitTest assembleDebug
```

## 上线前仍需补齐

比赛联调版使用图片 Base64，暂时不依赖对象存储。正式上线前仍需增加用户鉴权、限流、费用预算、PostgreSQL repository，并把成功视频及时转存到自有存储。Seedance 返回的视频 URL 通常只有 24 小时有效。Release 必须替换 `BuildConfig.AIGC_API_BASE_URL` 并使用 HTTPS。

## Seedance API 模块（第一阶段）

后端已把 Seedance 创建、查询和取消任务接入现有业务路由，接口按火山方舟异步任务模型实现，并校验第三方响应。业务仍默认使用 Mock，不会意外产生供应商费用。

本地配置步骤：

1. 将 `server/.env.example` 复制为 `server/.env`。
2. 保持 `AIGC_PROVIDER=mock`，或在真实联调时改为 `seedance` 并填写 `ARK_API_KEY` 与 `ARK_VIDEO_MODEL`。
3. `.env` 已被 Git 忽略；只能提交不含密钥的 `.env.example`。

外部调用日志只记录本地 `requestId`、火山方舟 `providerRequestId`、耗时、状态码和错误码，不记录 API Key、提示词、图片 Base64 或完整请求体。排查问题时优先使用两个 request ID 串联本地任务和供应商请求。

参考图会以官方支持的图片 Base64 格式传给 Seedance，并标记为 `reference_image`。根据火山方舟当前规则，普通参考图不应包含未经支持流程授权的清晰真人脸；比赛演示优先使用婚礼空间、花艺、舞台和装置场景图。
