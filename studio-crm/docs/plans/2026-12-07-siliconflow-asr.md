# SiliconFlow ASR Implementation Plan

**Goal:** 将硅基流动语音转写实际接入安卓和 Java 后端，准备好密钥配置；填写密钥并重启即可使用。

**Architecture:** 手机录制 16kHz / 单声道 / PCM16 WAV，经带工作室鉴权的 Java multipart 接口转发硅基流动。密钥仅在后端，复用模型并发与限流，供应商熔断独立；转写不修改业务数据。文字先核对，录音失败可主动重试，成功/取消/离开后删除临时录音。

**Tech Stack:** Android Java / AudioRecord、Spring Boot / Java HttpClient、PostgreSQL、SiliconFlow `FunAudioLLM/SenseVoiceSmall`。

用户已明确要求实际接入，本计划直接执行，不再等待确认。无 Git 仓库，不提交代码。沿用花影工作台原生控件，不新增视觉体系。

## 1. 配置与后端

- [x] 修改 `config/AppSettings.java`、`.env.example`、`scripts/common.sh`、`scripts/write-local-config.py`；只追加缺失配置，不覆盖用户的密钥或数据库身份：

```dotenv
SILICONFLOW_API_KEY=
SILICONFLOW_BASE_URL=https://api.siliconflow.cn/v1
SILICONFLOW_ASR_MODEL=FunAudioLLM/SenseVoiceSmall
```

- [x] 新增 `media/WavAudio.java`，校验真实 RIFF/WAVE、PCM16、16kHz、单声道、非空、时长 ≤60 秒、文件 ≤2 MiB。拒绝伪装格式、截断和超长文件；Android 仅上传此格式。
- [x] 新增 `media/SiliconFlowClient.java`，发送真实 `POST <base>/audio/transcriptions`，Bearer 后端密钥，multipart `file`（二进制）和 `model`。连接 10 秒、完整请求 45 秒、响应最多 200000 字节；核验 JSON `text` 是非空字符串且 ≤10000 字。
- [x] 客户端复用 `ModelAdmission`；独立 `ProviderCircuit`。401/403/402→503 ASR_AUTH_FAILED，429→429 ASR_RATE_LIMITED + Retry-After，5xx/连接失败触发熔断，超时→504，空转写/格式异常→502。不自动重试、不打印密钥或录音。
- [x] 新增 `media/AudioController.java`：`POST /v1/media/audio/transcriptions`，multipart `file`，成功仅返回 `{"text":"..."}`。扩展 `RequestProtectionFilter` 的上传路由；复用上传请求 5 MiB 上限，语音文件自身上限 2 MiB。`SessionController` 增加 `speechConfigured`。

## 2. 安卓录音与核对

- [x] 新增 `media/WavRecorder.java`：真实 AudioRecord、后台录音线程、正确 WAV 头、样本数计时；最多 60 秒、读取错误及时停止、释放麦克风、仅保存应用私有缓存。
- [x] 新增 `media/CloudSpeechInput.java`：录音状态、开始、结束并转写、重录、重试与取消。录音/上传期间禁用重复动作；失败保留音频与已有文字；取消/成功/销毁删除文件。上传使用 `CrmApi.transcribeAudio(File, Result)`。
- [x] 修改 `SpeechInput` 作为现有按钮的入口，硅基流动为首个选项，保留明确选择的本机识别。未配置时提示准确配置键并保留文字，不偷偷切换服务。
- [x] 修改 `MainActivity` 权限回调与生命周期；后台、返回或销毁时关闭录音，避免后台麦克风残留。所有旧的语音补充按钮通过同一入口接入，录入仍进入 `InputReviewDialog`，跟进补充仍只追加待核对文字。

## 3. 验证、构建与记录

- [x] 后端真实 HTTP / 隔离 PostgreSQL 测试：有效 WAV 上传在未配置时明确 503；伪 WAV、截断、超时长、超过 2 MiB、缺文件与未授权拒绝；客户/跟进/事件均不因转写修改。不得以固定转写替代供应商返回。
- [x] 录音格式与停止/资源释放测试；安卓验证未配置提示保留原输入及本机识别选择。设备实际录音验证文件与上传；供应商验证另外执行。
- [x] 新增 `scripts/verify-speech.sh`，接收真实 WAV 文件路径，使用已配置密钥进行一次真实供应商调用；使用隔离 PostgreSQL，不重试、不写客户。执行期间检测到密钥已填，实际调用通过。
- [x] 运行 `scripts/verify-backend.sh`，必要安卓针对性测试；构建 1.2.0 APK/JAR，验签并扫描凭据。重启原开发后端，安装最终 APK，核对原数据库未进入测试数据。
- [x] 更新 OpenAPI、根 README、项目 README、语音说明与验收记录。明确代码已接入、密钥已填写、真实供应商验证状态，不再只交付调查文档。

结果：后端15项全过；安卓语音3项全过，首轮等待错误已修正且保留原始报告；8.20秒标准中文合成语音经真实硅基流动返回36字，未写业务。APK1.2.0/v3安装、v2验签和凭据扫描通过；开发库五类业务表均0，`speechConfigured=true`。真机口述、噪声和准确率尚需验收，详见 [验收记录](../验收记录.md)。
