# Studio CRM

「生意搭子」的线索管理与跟进模块：原生 Java Android、Java 17 / Spring Boot、PostgreSQL、DeepSeek、硅基流动语音转写。

完整记录见 [项目 README](../README.md)，接口见 [OpenAPI](docs/openapi.yaml)，工程稳定性与数据库连接见 [工程说明](docs/工程稳定性与连接说明.md)，实际测试见 [验收记录](docs/验收记录.md)。

```bash
./scripts/start-local.sh
```

运行 `./scripts/build-android.sh` 后安装本地 `deliverables/线索与跟进-debug.apk`，在连接设置填后端地址与 `.env` 中的工作室访问令牌。模拟器地址是 `http://10.0.2.2:4319`；真机使用电脑的局域网地址。构建产物、密钥、PRD、交互画布和两张截图不提交 Git。

工程名为 `studio-crm`，中文应用名与安卓包名保持。数据与密钥位于后端，APK 经 HTTP 接口读取当前工作室的数据。

1.2.0 已接入硅基流动录音转写。在本地 `.env` 填写 `SILICONFLOW_API_KEY`，默认模型 `FunAudioLLM/SenseVoiceSmall`，然后停止/启动后端并在 APK 重新验证连接；仓库只提供 [.env.example](.env.example) 模板。语音按钮选择「硅基流动转写」，说完后结束并转写，核对文字后使用。本机已读取填写的密钥，一次真实中文 WAV 转写通过；后端15项、安卓语音3项全部通过，配置和验证边界见 [语音说明](docs/硅基流动语音接入约定.md)。
