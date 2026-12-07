package com.shengyidazi.app.aigc;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class GenerationFormValidator {
    private static final Set<String> SERVICES = Set.of("婚礼策划", "婚纱", "婚礼摄影", "婚礼妆容");
    private static final Set<String> PLATFORMS = Set.of("小红书", "抖音", "视频号", "快手");
    private static final Set<String> STYLES = Set.of("画风唯美", "真实", "电影感", "纪实风");

    private GenerationFormValidator() {}

    public static Map<String, String> validate(Set<String> services, Set<String> platforms,
            String style, String topic, int assetCount) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (services.isEmpty()) errors.put("services", "请至少选择一项服务");
        else if (!SERVICES.containsAll(services)) errors.put("services", "包含不支持的服务类型");
        if (platforms.isEmpty()) errors.put("platforms", "请至少选择一个发布平台");
        else if (!PLATFORMS.containsAll(platforms)) errors.put("platforms", "包含不支持的发布平台");
        if (style == null || !STYLES.contains(style)) errors.put("style", "请选择视频风格");
        if (topic != null && topic.length() > 120) errors.put("topic", "选题不能超过 120 个字符");
        if (assetCount < 0 || assetCount > 10) errors.put("assets", "最多选择 10 个素材");
        return errors;
    }
}
