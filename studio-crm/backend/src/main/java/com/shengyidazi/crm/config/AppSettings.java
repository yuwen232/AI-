package com.shengyidazi.crm.config;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.util.UUID;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

@Component
public class AppSettings {
    private final Environment env;
    public AppSettings(Environment env) { this.env = env; }
    public UUID studioId() { return UUID.fromString(required("STUDIO_ID")); }
    public String studioName() { return env.getProperty("STUDIO_NAME", "我的工作室"); }
    public String token() {
        String token = required("STUDIO_ACCESS_TOKEN");
        if (token.length() < 32) throw new IllegalStateException("工作室令牌至少32字符");
        return token;
    }
    public String aiKey() { return env.getProperty("DEEPSEEK_API_KEY", "").trim(); }
    public String aiBase() { return env.getProperty("DEEPSEEK_BASE_URL", "https://api.deepseek.com"); }
    public String aiModel() { return env.getProperty("DEEPSEEK_MODEL", "deepseek-flash"); }
    public String speechKey() { return env.getProperty("SILICONFLOW_API_KEY", "").trim(); }
    public String speechBase() { return env.getProperty("SILICONFLOW_BASE_URL", "https://api.siliconflow.cn/v1").trim(); }
    public String speechModel() { return env.getProperty("SILICONFLOW_ASR_MODEL", "FunAudioLLM/SenseVoiceSmall").trim(); }
    private String required(String key) {
        String value = env.getProperty(key, "");
        if (value.isBlank()) throw new IllegalStateException("缺少配置 " + key + "，请先运行 setup-local.sh");
        return value;
    }
    public static String hash(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
