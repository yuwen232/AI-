package com.shengyidazi.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.shengyidazi.app.aigc.AigcApiClient;
import com.shengyidazi.app.aigc.GenerationFormValidator;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int REQUEST_ASSETS = 1001;
    private static final int BG = Color.rgb(248, 247, 241);
    private static final int SURFACE = Color.rgb(255, 254, 249);
    private static final int PRIMARY = Color.rgb(66, 99, 68);
    private static final int SOFT = Color.rgb(230, 236, 217);
    private static final int TEXT = Color.rgb(52, 64, 57);
    private static final int MUTED = Color.rgb(105, 113, 106);
    private static final int BORDER = Color.rgb(217, 221, 206);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AigcApiClient apiClient = new AigcApiClient(BuildConfig.AIGC_API_BASE_URL, handler);
    private final String[] styles = {"画风唯美", "真实", "电影感", "纪实风"};
    private TextView assetCountText;
    private TextView formErrorText;
    private TextView taskStatusText;
    private TextView taskHelpText;
    private LinearLayout taskCard;
    private Button createButton;
    private Button cancelButton;
    private Spinner styleSpinner;
    private EditText topicInput;
    private CheckBox[] services;
    private CheckBox[] platforms;
    private int assetCount;
    private String jobId;
    private boolean jobRunning;
    private boolean pollInFlight;

    private final Runnable pollTick = new Runnable() {
        @Override public void run() {
            if (!jobRunning || jobId == null || pollInFlight) return;
            pollInFlight = true;
            apiClient.getJob(jobId, new AigcApiClient.Callback<>() {
                @Override public void onSuccess(AigcApiClient.Job job) {
                    pollInFlight = false;
                    renderStatus(job.status);
                    if (isTerminal(job.status)) finishJob();
                    else handler.postDelayed(pollTick, 900);
                }
                @Override public void onError(String message) {
                    pollInFlight = false;
                    taskHelpText.setText(message + "；将自动重试");
                    handler.postDelayed(pollTick, 1500);
                }
            });
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        setContentView(buildPage());
    }

    private View buildPage() {
        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.addView(buildTopBar(), matchWrap(64));

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = column();
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        content.addView(label("花影工作台", 32, true, TEXT));
        TextView subtitle = label("把真实作品，变成下一条可发布的视频内容", 15, false, MUTED);
        subtitle.setPadding(0, dp(4), 0, 0);
        content.addView(subtitle);

        TextView notice = label("当前为 Mock 联调模式，不会调用真实生视频 API，也不会产生费用。", 14, false, PRIMARY);
        notice.setPadding(dp(14), dp(12), dp(14), dp(12));
        notice.setBackground(roundRect(SOFT, 14, 0, 0));
        content.addView(notice, marginTop(matchWrap(0), 16));
        content.addView(buildAssetCard(), marginTop(matchWrap(0), 16));
        content.addView(buildSettingsCard(), marginTop(matchWrap(0), 16));
        taskCard = buildTaskCard();
        content.addView(taskCard, marginTop(matchWrap(0), 16));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return root;
    }

    private View buildTopBar() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), 0, dp(12), 0);
        Button back = smallButton("‹ 返回", false);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(-2, dp(48)));
        TextView title = label("AIGC 工作台", 21, true, TEXT);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button analytics = smallButton("✧ 聊经营", true);
        analytics.setOnClickListener(v -> Toast.makeText(this,
                "经营分析由队友模块承接，当前入口已预留", Toast.LENGTH_SHORT).show());
        bar.addView(analytics, new LinearLayout.LayoutParams(-2, dp(48)));
        return bar;
    }

    private View buildAssetCard() {
        LinearLayout card = card();
        card.addView(label("参考素材", 22, true, TEXT));
        card.addView(spaced(label("选择婚礼照片或短视频，最多 10 个素材。", 14, false, MUTED), 6));
        Button choose = fullButton("从相册选择", false);
        choose.setOnClickListener(v -> openAssetPicker());
        card.addView(choose, marginTop(matchHeight(52), 14));
        assetCountText = label("尚未选择素材", 14, false, MUTED);
        assetCountText.setGravity(Gravity.CENTER);
        card.addView(assetCountText, marginTop(matchWrap(0), 10));
        return card;
    }

    private View buildSettingsCard() {
        LinearLayout card = card();
        card.addView(label("生成设置", 22, true, TEXT));
        card.addView(spaced(label("服务内容", 16, true, TEXT), 16));
        services = new CheckBox[] { option("婚礼策划", true), option("婚纱", false),
                option("婚礼摄影", false), option("婚礼妆容", false) };
        card.addView(optionRow(services[0], services[1]));
        card.addView(optionRow(services[2], services[3]));
        card.addView(spaced(label("发布平台", 16, true, TEXT), 12));
        platforms = new CheckBox[] { option("小红书", true), option("抖音", false),
                option("视频号", false), option("快手", false) };
        card.addView(optionRow(platforms[0], platforms[1]));
        card.addView(optionRow(platforms[2], platforms[3]));
        card.addView(spaced(label("视频风格", 16, true, TEXT), 12));

        styleSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, styles);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        styleSpinner.setAdapter(adapter);
        styleSpinner.setSelection(3);
        styleSpinner.setPadding(dp(12), 0, dp(12), 0);
        styleSpinner.setBackground(roundRect(SURFACE, 12, 1, BORDER));
        card.addView(styleSpinner, marginTop(matchHeight(52), 8));

        card.addView(spaced(label("这条视频想讲什么", 16, true, TEXT), 16));
        topicInput = new EditText(this);
        topicInput.setHint("例如：80 人晚宴，2.8 万怎么分");
        topicInput.setGravity(Gravity.TOP);
        topicInput.setMaxLines(4);
        topicInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        topicInput.setBackground(roundRect(SURFACE, 12, 1, BORDER));
        card.addView(topicInput, marginTop(matchHeight(96), 8));
        formErrorText = label("", 14, false, Color.rgb(161, 66, 53));
        formErrorText.setVisibility(View.GONE);
        card.addView(formErrorText, marginTop(matchWrap(0), 10));
        createButton = fullButton("生成脚本与样片", true);
        createButton.setOnClickListener(v -> createMockJob());
        card.addView(createButton, marginTop(matchHeight(54), 14));
        return card;
    }

    private LinearLayout buildTaskCard() {
        LinearLayout card = card();
        card.setVisibility(View.GONE);
        card.addView(label("●  本次生成任务", 21, true, TEXT));
        taskStatusText = label("等待创建任务", 19, true, PRIMARY);
        card.addView(taskStatusText, marginTop(matchWrap(0), 16));
        taskHelpText = label("阶段来自服务端状态，不使用虚假百分比。", 14, false, MUTED);
        card.addView(taskHelpText, marginTop(matchWrap(0), 8));
        cancelButton = fullButton("取消任务", false);
        cancelButton.setOnClickListener(v -> cancelMockJob());
        card.addView(cancelButton, marginTop(matchHeight(52), 16));
        return card;
    }

    private void openAssetPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, REQUEST_ASSETS);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQUEST_ASSETS || result != RESULT_OK || data == null) return;
        ClipData clips = data.getClipData();
        assetCount = clips == null ? (data.getData() == null ? 0 : 1) : Math.min(clips.getItemCount(), 10);
        assetCountText.setText("已选择 " + assetCount + " 个素材");
    }

    private void createMockJob() {
        Map<String, String> errors = GenerationFormValidator.validate(
                checked(services), checked(platforms), String.valueOf(styleSpinner.getSelectedItem()),
                topicInput.getText().toString().trim(), assetCount);
        if (!errors.isEmpty()) {
            formErrorText.setText(String.join("；", errors.values()));
            formErrorText.setVisibility(View.VISIBLE);
            return;
        }
        formErrorText.setVisibility(View.GONE);
        taskCard.setVisibility(View.VISIBLE);
        cancelButton.setVisibility(View.VISIBLE);
        createButton.setEnabled(false);
        createButton.setText("正在提交…");
        apiClient.createJob(checked(services), checked(platforms),
                String.valueOf(styleSpinner.getSelectedItem()), topicInput.getText().toString().trim(),
                assetCount, new AigcApiClient.Callback<>() {
                    @Override public void onSuccess(AigcApiClient.Job job) {
                        jobId = job.id;
                        jobRunning = true;
                        renderStatus(job.status);
                        handler.removeCallbacks(pollTick);
                        handler.postDelayed(pollTick, 700);
                    }
                    @Override public void onError(String message) {
                        jobRunning = false;
                        createButton.setEnabled(true);
                        createButton.setText("重新提交");
                        cancelButton.setVisibility(View.GONE);
                        taskStatusText.setText("提交失败");
                        taskHelpText.setText(message);
                    }
                });
    }

    private void cancelMockJob() {
        if (!jobRunning || jobId == null) return;
        cancelButton.setEnabled(false);
        apiClient.cancelJob(jobId, new AigcApiClient.Callback<>() {
            @Override public void onSuccess(AigcApiClient.Job job) {
                cancelButton.setEnabled(true);
                renderStatus(job.status);
                finishJob();
            }
            @Override public void onError(String message) {
                cancelButton.setEnabled(true);
                taskHelpText.setText(message);
            }
        });
    }

    private void renderStatus(String status) {
        taskStatusText.setText(labelFor(status));
        taskHelpText.setText("ready".equals(status)
                ? "Mock 分镜结果已就绪；接入供应商 API 后，这里会展示真实视频。"
                : "阶段来自服务端状态，不使用虚假百分比。");
    }

    private String labelFor(String status) {
        switch (status) {
            case "queued": return "已提交，等待开始";
            case "scripting": return "正在整理脚本";
            case "storyboarding": return "正在编排画面";
            case "rendering": return "正在生成 Mock 样片";
            case "ready": return "Mock 分镜已准备好";
            case "cancelled": return "任务已取消";
            default: return "正在同步任务状态";
        }
    }

    private boolean isTerminal(String status) {
        return "ready".equals(status) || "cancelled".equals(status);
    }

    private void finishJob() {
        jobRunning = false;
        pollInFlight = false;
        handler.removeCallbacks(pollTick);
        createButton.setEnabled(true);
        createButton.setText("再生成一条");
        cancelButton.setVisibility(View.GONE);
    }

    private Set<String> checked(CheckBox[] boxes) {
        Set<String> values = new LinkedHashSet<>();
        for (CheckBox box : boxes) if (box.isChecked()) values.add(box.getText().toString());
        return values;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackground(roundRect(SURFACE, 20, 1, BORDER));
        return card;
    }
    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); return v; }
    private LinearLayout optionRow(CheckBox a, CheckBox b) { LinearLayout r = row(); r.addView(a, new LinearLayout.LayoutParams(0, dp(48), 1)); r.addView(b, new LinearLayout.LayoutParams(0, dp(48), 1)); return r; }
    private CheckBox option(String value, boolean checked) { CheckBox c = new CheckBox(this); c.setText(value); c.setTextColor(TEXT); c.setChecked(checked); c.setButtonTintList(android.content.res.ColorStateList.valueOf(PRIMARY)); return c; }
    private TextView label(String value, int size, boolean bold, int color) { TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t; }
    private View spaced(View view, int top) { view.setPadding(view.getPaddingLeft(), dp(top), view.getPaddingRight(), view.getPaddingBottom()); return view; }
    private Button fullButton(String text, boolean primary) { Button b = new Button(this); b.setText(text); b.setTextSize(16); b.setAllCaps(false); b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setTextColor(primary ? Color.WHITE : PRIMARY); b.setBackground(roundRect(primary ? PRIMARY : SOFT, 12, primary ? 0 : 1, BORDER)); b.setStateListAnimator(null); return b; }
    private Button smallButton(String text, boolean soft) { Button b = fullButton(text, false); b.setTextSize(15); b.setBackground(roundRect(soft ? SOFT : SURFACE, 12, soft ? 0 : 1, BORDER)); return b; }
    private GradientDrawable roundRect(int fill, int radius, int stroke, int strokeColor) { GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); if (stroke > 0) d.setStroke(dp(stroke), strokeColor); return d; }
    private LinearLayout.LayoutParams matchWrap(int ignored) { return new LinearLayout.LayoutParams(-1, -2); }
    private LinearLayout.LayoutParams matchHeight(int height) { return new LinearLayout.LayoutParams(-1, dp(height)); }
    private LinearLayout.LayoutParams marginTop(LinearLayout.LayoutParams p, int top) { p.topMargin = dp(top); return p; }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() {
        handler.removeCallbacks(pollTick);
        apiClient.close();
        super.onDestroy();
    }
}
