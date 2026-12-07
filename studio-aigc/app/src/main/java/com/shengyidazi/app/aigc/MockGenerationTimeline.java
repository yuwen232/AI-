package com.shengyidazi.app.aigc;

public final class MockGenerationTimeline {
    public enum Stage { QUEUED, SCRIPTING, STORYBOARDING, RENDERING, READY, CANCELLED }
    private MockGenerationTimeline() {}

    public static Stage stageAt(long elapsedMs) {
        if (elapsedMs < 1500) return Stage.QUEUED;
        if (elapsedMs < 3000) return Stage.SCRIPTING;
        if (elapsedMs < 5000) return Stage.STORYBOARDING;
        if (elapsedMs < 8000) return Stage.RENDERING;
        return Stage.READY;
    }

    public static String labelFor(Stage stage) {
        return switch (stage) {
            case QUEUED -> "已提交，等待开始";
            case SCRIPTING -> "正在整理脚本";
            case STORYBOARDING -> "正在编排画面";
            case RENDERING -> "正在生成 Mock 样片";
            case READY -> "Mock 分镜已准备好";
            case CANCELLED -> "任务已取消";
        };
    }

    public static boolean isTerminal(Stage stage) {
        return stage == Stage.READY || stage == Stage.CANCELLED;
    }
}
