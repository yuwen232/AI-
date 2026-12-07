# 生意搭子 Android

## 团队模块

| 目录 | 内容 | 当前状态 |
| --- | --- | --- |
| `studio-crm/` | 线索管理与跟进线索 | Java 原生安卓端、Spring Boot 后端、PostgreSQL |
| `studio-aigc/` | AIGC 婚礼视频工作台 | Java 原生安卓端、TypeScript Mock API、PostgreSQL 迁移 |

AIGC 模块当前用于跑通选择素材、配置需求、创建任务、轮询进度和取消任务。真实 Seedance 调用、素材对象存储及异步回调尚未启用，详情见 [AIGC 模块说明](studio-aigc/README.md)。

## 线索管理与跟进线索

本人负责「线索管理」「跟进线索」的安卓端与后端。界面采用花影工作台的米白与橄榄绿，使用 Java + Android SDK 原生控件；后端为 Java 17 / Spring Boot / JDBC，数据保存在 PostgreSQL 17。DeepSeek 由后端调用，密钥不进入 APK。

业务库从空库开始，没有默认客户、演示账户、固定识别结果或固定 AI 回复。本工程独立放在 `studio-crm/`，版本库收录本模块源码、测试、脚本与工程文档。PRD、交互画布、两张页面截图、本地密钥与构建产物不提交。

## 启动

以下脚本适用于本机 macOS + Homebrew；数据库、日志和构建缓存放在工作区外。

```bash
cd studio-crm
./scripts/setup-local.sh
./scripts/start-local.sh
```

首次设置自动创建 `.env`，生成实际工作室 UUID、随机访问令牌和数据库密码，不覆盖已有配置。可用编辑器打开 `.env`，修改 `STUDIO_NAME`，将自己的 DeepSeek 密钥填到 `DEEPSEEK_API_KEY`，硅基流动密钥填到 `SILICONFLOW_API_KEY`。新增语音项只追加缺失配置，保留已有身份和密钥。不要把 `.env` 发给他人或加入版本管理。

```bash
./scripts/stop-local.sh
./scripts/start-local.sh
```

环境变量优先于 `.env`。本地脚本读取 `KEY=value` 格式，值无需包裹引号。后端默认 `4319`，数据库只监听 `127.0.0.1:5433`，避免与经营分析端口 `4318` 冲突。数据库使用 SCRAM 密码认证，脚本不会启用全局 brew services。

## 安卓使用

运行 `./scripts/build-android.sh` 后，安装本地生成的 `studio-crm/deliverables/线索与跟进-debug.apk`，打开「连接设置」。模拟器后端地址为 `http://10.0.2.2:4319`；真机填写电脑的局域网地址，例如 `http://<电脑IP>:4319`，设备需在同一网络。访问令牌从自己的 `.env` 中复制 `STUDIO_ACCESS_TOKEN` 的值。

验证连接成功后，可以：

1. 在线索页选择手动录入，填写称呼、服务、状态、来源、可接受报价、备注及下次跟进日期，核对后保存。
2. 按称呼或备注搜索，切换全部、需跟进、已到期或业务状态筛选，点击「查询 / 刷新」。列表和历史支持分页。
3. 详情中查看完整备注和追加的跟进历史；修改时只提交明确改动的字段，版本冲突先核对最新记录。
4. 将客户带入跟进页，核对简况、选择沟通风格，再生成真实沟通草稿、朗读开场或进行异议陪练。
5. 随时直接记录实际跟进，无须先生成方案。保存会追加日志并同步客户状态、下次日期及业务事件。

语音按钮提供「硅基流动转写」与「本机语音识别」。前者用 AudioRecord 录制真实 PCM16/16kHz/单声道 WAV，经 Java 调用硅基流动；每段最多60秒/2 MiB，说完点「结束并转写」。失败保留音频供主动重试，成功/取消/离开后删除；转写只补入待核对文字，不自动保存。朗读使用系统 TTS。图片可选“图片文字识别（本机）”或“上传图片给 DeepSeek 分析”：前者用 ML Kit 中文 OCR、不上传；后者先在手机压缩、转正，再调用后端 `deepseek-flash` 原生视觉能力。识别原文可修改，画面描述单独展示，候选字段需再次核对，不自动保存客户。

1.2.0 已实现硅基流动转写。后端本地 `.env` 使用以下项，仓库仅提供不含密钥的 [配置模板](studio-crm/.env.example)：

```dotenv
SILICONFLOW_API_KEY=
SILICONFLOW_BASE_URL=https://api.siliconflow.cn/v1
SILICONFLOW_ASR_MODEL=FunAudioLLM/SenseVoiceSmall
```

填写密钥后停止/启动后端，再在 APK 重新验证工作室连接即可使用。本机已经读取填写的密钥，并完成一次真实供应商转写；云端 TTS 不在这次范围，仍用系统朗读。配置、错误处理与真实验收步骤见 [语音说明](studio-crm/docs/硅基流动语音接入约定.md)。缺麦克风权限或设备服务时仍保留文字操作。

没有 DeepSeek 密钥时，后端返回明确的 `AI_NOT_CONFIGURED`，手动录入与跟进保存仍可用。不会显示虚构生成结果。debug APK 允许本地 HTTP；release 构建禁止明文网络。

## 数据与接口

共用契约：[openapi.yaml](studio-crm/docs/openapi.yaml)；团队接入说明：[团队集成约定](studio-crm/docs/团队集成约定.md)。

APK 按 `APK → Java /v1 接口 → PostgreSQL` 读取实际数据。后端的 `.env` 决定数据库地址、用户名与密码；APK 的访问令牌决定读取哪个工作室。默认连接电脑的 `studio_crm` 库、`crm.contact` 等表；另一数据库或另一组表不会自动显示，需要先迁移字段及客户/工作室 ID。详细连接与保护策略见 [工程稳定性与连接说明](studio-crm/docs/工程稳定性与连接说明.md)。

| 目录 | 内容 |
| --- | --- |
| `studio-crm/backend/` | Java 后端、数据库迁移、模型提示词、隔离测试 |
| `studio-crm/android/` | Java 原生安卓工程、Gradle wrapper、设备测试 |
| `studio-crm/scripts/` | 安装、启动、停止、构建及真实验收脚本 |
| `studio-crm/deliverables/` | 本地构建的 APK 和后端 JAR，不提交 Git |
| `studio-crm/docs/` | 接口契约、团队约定与验收记录 |

| 数据表 | 职责 |
| --- | --- |
| `crm.studio` / `studio_access` | 工作室与访问令牌哈希 |
| `crm.contact` | 客户、可空报价、安排、行版本 |
| `crm.follow_up_log` | 追加实际沟通与确认结果 |
| `crm.follow_up_plan` | 真实模型生成的待确认草稿与引用版本 |
| `crm.business_event` | 可增量消费的业务事件 |
| `crm.command_receipt` | 提交键、摘要与已保存响应 |

| 路径（统一 `/v1`） | 用途 |
| --- | --- |
| `GET /health` / `GET /session` | 数据库就绪、当前工作室与模型配置状态 |
| `GET/POST /leads` | 筛选分页、新增线索 |
| `GET/PATCH /leads/{id}` | 查看及按版本更新客户 |
| `GET/POST /leads/{id}/follow-ups` | 历史分页、原子追加跟进 |
| `POST /leads/drafts` | 原文候选提取，不写客户 |
| `POST /media/images/analyze` | JPEG/PNG 图片真实分析，不写客户 |
| `POST /media/audio/transcriptions` | WAV录音经硅基流动转写，不写客户 |
| `POST /follow-up/plans` / `GET /follow-up/plans/{id}` | 生成、读取沟通草稿 |
| `POST /follow-up/plans/{id}/coaching` | 真实异议陪练，不计实际跟进 |
| `GET /integration/events` | 当前工作室的增量事件 |

客户 `id` 与跨模块 `contactId` 为同一 UUID。报价使用十进制字符串或 null，不把未知报价变成 0。日期为 `YYYY-MM-DD`，实际沟通时间带时区。需要跟进时必须填写日期；取消跟进清空日期；已成交/关闭不进入待跟进。

业务写入带 UUID `Idempotency-Key`。原请求重试返回已保存结果，改输入需新键；修改和记录跟进检查 `expectedVersion`。客户、日志、事件和回执在同一个数据库事务中写入，失败全部回滚。

1.1.0 新增来源与工作室限流、模型并发与频率保护、供应商熔断、JSON/图片大小限制及统一 429/413。数据库锁等待 3 秒、单语句 8 秒；列表和历史使用只读 Repeatable Read，令牌轮换使用事务。限流为单 JVM 状态，多实例部署还需共享限流或统一网关；本轮没有进行容量压测。

## 构建与验证

```bash
./scripts/verify-backend.sh
./scripts/build-backend.sh
./scripts/build-android.sh
./scripts/setup-emulator.sh
# 在另一终端启动专用模拟器：
./scripts/start-emulator.sh
# 模拟器启动后在原终端执行：
./scripts/verify-android.sh
# 已填写自己的 DeepSeek 密钥时，可执行真实模型验收：
./scripts/verify-ai.sh
# 硅基流动密钥填写后，传入真实说话的标准 WAV，一次真实转写：
./scripts/verify-speech.sh "/绝对路径/真实录音.wav"
# 仅复验设备语音流程与未配置分支：
CRM_ANDROID_TEST_CLASS=com.shengyidazi.crm.SpeechFlowTest ./scripts/verify-android.sh
# 验证手机实际上传、返回核对页与页面重建（一次额外真实模型调用）：
CRM_VERIFY_ANDROID_VISION=1 ./scripts/verify-android.sh
# 检查交付物没有本地凭据和测试代码：
./scripts/verify-deliverables.sh
```

后端、安卓和模型验收各自使用独立临时 PostgreSQL，测试输入不进入业务库。模型脚本每次最多请求提取、方案、陪练、PNG 视觉各一次，不自动重试，会使用已配置密钥并产生实际 API 用量。图片测试的 Pillow 在独立缓存虚拟环境安装。安卓默认不使用模型，只有显式设置 `CRM_VERIFY_ANDROID_VISION=1` 才验收真实上传。完整日志位于：

```text
~/Library/Application Support/studio-crm/logs/
```

开发数据库位于同目录 `postgres/`，构建缓存位于 `~/Library/Caches/studio-crm/`，SDK 位于 `~/Library/Android/sdk/`。工程、数据库状态与缓存目录均已迁移为 `studio-crm`，保留原数据库和 `.env`；安卓包名与工作室 ID 保持原值。

后端当前 15 项测试全部通过：真实 HTTP / PostgreSQL 读写、持久化、版本与幂等冲突、失败回滚、工作室隔离、历史及候选校验，以及确定时钟令牌桶、模型并发释放、熔断单探测、真实 HTTP 429/413、分块请求拒绝和真实持锁超时回滚。新增语音覆盖真实 WAV 结构、未配置503、伪装/截断/超长/超大文件、缺文件、无鉴权及转写不写业务数据；未用固定转写代替供应商。

2026-12-07 已验证三个安卓场景：真实保存与断网恢复、实际 PNG 中文 OCR、实际图片压缩上传给 DeepSeek 并恢复核对页。首轮整套测试的保存用例因滚动未结束就点击而失败，补上界面就绪等待后单项复验通过；原始失败记录保留。无语音服务用例因镜像有识别服务而跳过，真实说话、麦克风拒绝和中文朗读尚需真机确认。

DeepSeek 官方 API（`deepseek-flash`）最终四次真实调用全部通过：候选提取、草稿入库读回、陪练、PNG 视觉分析，验证生成不修改客户版本、不追加实际跟进。本轮有一次早期提取响应被严格核验拒绝且未写客户；模型输出具有随机性，保留拒绝与人工修订流程。日期解析支持「明天跟进」「下周三再联系」，不明确日期仍交给商家确认。

1.2.0 安卓语音3项全部通过：未配置提示保留已有文字、两次实际 AudioRecord 录音与麦克风释放、真实 WAV 上传503后保留文件及取消删除。首轮有两项测试等待失败，修正返回键误触与点击后等待后通过，原始报告保留。硅基流动 `FunAudioLLM/SenseVoiceSmall` 一次真实调用通过：8.20秒中文 TTS 生成音频，返回36字有效文字，未写客户或事件；真机口述、噪声与准确率待确认。

APK 版本升级为 1.2.0 / versionCode 3，包名 `com.shengyidazi.crm`，最低 Android 8.0 / API 26，目标 API 35。交付为开发调试签名；正式发布需团队提供 release 签名与 HTTPS 服务地址。最终安装、验签及开发库检查见验收记录。

详细证据与未验收范围见 [验收记录](studio-crm/docs/验收记录.md)。运行后端构建脚本后，产物为本地 `studio-crm/deliverables/线索与跟进-backend.jar`。两张页面截图仅保留在本机，不上传仓库。

在 Agent 管理的终端中持续运行后端，可使用 `./scripts/start-local.sh --foreground`。终端自启模式使用默认启动命令；停止仍用 `./scripts/stop-local.sh`。

## 团队接入

已实现的对接范围为本安卓端与本 Java 后端。经营分析服务只有另一份 README，没有其源码、地址或凭据，尚未进行跨团队服务联调。接入时需要统一团队身份、导航和既有客户 ID，通过事件接口消费变更。

商家标记「已成交」不是已核验合同；客户来源不是作品归因；录入时间不是实际首询时间。本模块不会把这些字段自动变为经营分析签约或归因事实。本期也不包含后台经营巡检、短信登录、收费或自动对外发送。
