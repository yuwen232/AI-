# Studio CRM 稳定性与图片接入实施计划

目标：保留实际数据库、工作室身份和原生页面，统一英文工程路径，补齐单实例服务的限流与资源保护，并接入已配置 DeepSeek 的真实图片分析。

架构：APK 只持有工作室访问令牌，经 Java HTTP 服务读写 PostgreSQL；模型密钥只留在后端。客户、跟进、业务事件和幂等回执继续在同一事务中提交。模型调用不持有业务数据库事务；生成后再次核对客户版本。

技术栈：Java 17、Spring Boot、JDBC、PostgreSQL 17、原生 Android Java、OkHttp、DeepSeek `deepseek-flash`。

## 决策与范围

- [x] 工程目录、外部状态与缓存统一为 `studio-crm`；迁移原目录而不重新初始化数据库。包名、数据库名称、工作室 UUID、访问令牌不因重命名而变化。
- [x] 增加 `resilience/TokenBuckets.java`、`RequestProtectionFilter.java`：入口和工作室分别限制请求速率，认证前限制来源请求，限制 JSON 和图片上传大小；返回统一 429 / 413 与 Retry-After。限制器状态有容量和过期上限，不信任未配置代理的 X-Forwarded-For。
- [x] 增加 `resilience/ModelAdmission.java`：模型调用全局并发 4、单工作室 2、单工作室每分钟 12 次并允许短时突发 3 次；使用有限令牌桶和立即拒绝，不让 HTTP 线程排队等待付费模型。
- [x] 增加 `resilience/ProviderCircuit.java`：连续 3 次连接失败、超时或服务端 5xx 后，30 秒内快速拒绝；恢复阶段只允许一个探测。不在后台自动重试，不把内容校验失败视为网络故障。
- [x] 修改 `DeepSeekClient`：连接 10 秒、完整请求 45 秒、响应体有上限，发送工作室 UUID 作为 `user_id`；保留 JSON 结构及 finish_reason 核验，映射上游 429、认证、超时和无效输出。
- [x] 修改 `application.yml`：限制 Tomcat 工作线程、连接队列与数据库池；数据库锁等待 3 秒、单语句 8 秒、闲置事务 15 秒。列表及跟进历史使用只读 Repeatable Read，避免一次响应中的条数与列表来自不同快照。
- [x] 修改 `AuthenticationFilter`：工作室初始化和访问令牌轮换使用同一事务，防止轮换期间出现部分启停状态。
- [x] 增加 `media/ImageAnalysisService.java` 与 `/v1/media/images/analyze`：只接受 JPEG / PNG、最多 4 MiB、单边最多 8192、总像素最多 1600 万；采用内嵌 base64 图片，不允许服务端下载任意 URL。返回转写文本、视觉描述和不确定事项，不直接新增或修改客户。图像解码另限制并发 2，获得模型额度后才编码 base64。
- [x] 安卓新增 DeepSeek 图片分析入口；图片在手机按最长 2048 像素采样、转正、压缩后上传，商家明确选择上传。视觉描述与客户字段分开，识别文本仍进入可修改原文及候选核对流程。保留本机 OCR。
- [x] 更新 OpenAPI、根 README、团队集成约定、稳定性说明及实际验收记录。

## 必要验收

1. `scripts/verify-backend.sh` 在隔离 PostgreSQL 执行原有持久化、幂等、并发、版本冲突、跨工作室、分页与回滚测试。
2. 新增确定时钟的令牌桶测试、并发租约释放测试、熔断开关与半开探测测试；真实 HTTP 测试验证 429 / Retry-After、工作室隔离、过大 JSON 与图片拒绝。
3. 真实 PostgreSQL 持锁，验证等待超过约 3 秒会终止，客户、事件和幂等回执均未部分提交。
4. `scripts/verify-ai.sh` 使用已配置密钥进行候选、方案、陪练；增加一个真实 PNG 图片的视觉请求，检查转写和结构。测试输入仅在临时测试库，不进入开发库。
5. `scripts/verify-android.sh` 验证实际 HTTP 保存、断网恢复、页面重建及实际图片识别；构建、安装和验签新 APK。最终开发库检查仍为真实数据原状。

## 硅基流动语音调查

本轮核对接口和落地约定，未要求将现有系统语音立即替换为云端录音。官方转写接口为 `POST https://api.siliconflow.cn/v1/audio/transcriptions`，使用 multipart 的 `file` 与 `model`，输出 JSON `text`；可选模型 `FunAudioLLM/SenseVoiceSmall`、`TeleAI/TeleSpeechASR`。官方限制音频不超过 1 小时、50 MB；本产品建议单次录音不超过 60 秒和 5 MiB。

后续接入可评估 APK 录音为 AAC/M4A，经 Java 后端转发，密钥使用后端 `SILICONFLOW_API_KEY`；官方接口页未完整列出编码/容器支持，需要先用真实录音验证兼容性。转写只返回可核对文字，不记录实际跟进；拒绝权限、超时、空文本、429、503 均保留原输入。当前 `.env` 未配置硅基流动密钥，云端语音未实现或联调。

截图中的“创建文本转语音请求”是另一条 `POST /v1/audio/speech`，返回音频二进制；不能用它代替音频转写。首轮可保留系统 TTS，若后续接入云端朗读再独立配置 TTS 模型。

官方依据：[DeepSeek Vision](https://api-docs.deepseek.com/guides/vision.md)、[DeepSeek Rate Limit](https://api-docs.deepseek.com/quick_start/rate_limit)、[硅基流动转写](https://api-docs.siliconflow.cn/docs/api/audio-transcriptions-post)、[硅基流动朗读](https://api-docs.siliconflow.cn/docs/api/audio-speech-post)。

## 完成证据

最终后端 12 项全部通过；真实模型最终四次调用通过，PNG 视觉与安卓实际上传、核对页重建通过。安卓保存用例首轮界面等待失败，补上滚动就绪等待后单项复验通过，原始失败报告保留；系统语音真机未验收。最终 APK 1.1.0 安装与 v2 验签通过，APK/JAR 未发现本地凭据或临时诊断。原开发库五类业务表均为 0，模拟器已连接原工作室，后端运行于 4319。详细日志及未验证范围见 [验收记录](../验收记录.md)。
