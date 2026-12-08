package com.shengyidazi.app.aigc;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Handler;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AigcApiClient {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(String message);
    }

    public static final class Job {
        public final String id;
        public final String status;
        public final String mode;
        public final String videoUrl;
        Job(String id, String status, String mode, String videoUrl) {
            this.id = id;
            this.status = status;
            this.mode = mode;
            this.videoUrl = videoUrl;
        }
    }

    private final String baseUrl;
    private final Handler mainHandler;
    private final ContentResolver contentResolver;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public AigcApiClient(String baseUrl, Handler mainHandler, ContentResolver contentResolver) {
        this.baseUrl = baseUrl;
        this.mainHandler = mainHandler;
        this.contentResolver = contentResolver;
    }

    public void createJob(Set<String> services, Set<String> platforms, String style,
            String topic, List<Uri> assetUris, String idempotencyKey, Callback<Job> callback) {
        executor.execute(() -> {
            try {
                List<String> assetDataUrls = ReferenceImageEncoder.encode(contentResolver, assetUris);
                JSONObject body = new JSONObject()
                        .put("services", new JSONArray(services))
                        .put("platforms", new JSONArray(platforms))
                        .put("style", style)
                        .put("topic", topic)
                        .put("assetCount", assetUris.size())
                        .put("assetUrls", new JSONArray(assetDataUrls));
                success(callback, parseJob(request("POST", "/api/v1/generation-jobs", body,
                        idempotencyKey)));
            } catch (Exception error) { failure(callback, friendlyMessage(error)); }
        });
    }

    public void getJob(String id, Callback<Job> callback) {
        executor.execute(() -> {
            try { success(callback, parseJob(request("GET", "/api/v1/generation-jobs/" + id, null, null))); }
            catch (Exception error) { failure(callback, friendlyMessage(error)); }
        });
    }

    public void cancelJob(String id, Callback<Job> callback) {
        executor.execute(() -> {
            try { success(callback, parseJob(request("POST", "/api/v1/generation-jobs/" + id + "/cancel", null, null))); }
            catch (Exception error) { failure(callback, friendlyMessage(error)); }
        });
    }

    private JSONObject request(String method, String path, JSONObject body, String idempotencyKey)
            throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(4000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "application/json");
        if (idempotencyKey != null) connection.setRequestProperty("Idempotency-Key", idempotencyKey);
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) { output.write(bytes); }
        }
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
        String text = read(stream);
        connection.disconnect();
        JSONObject json = new JSONObject(text);
        if (status < 200 || status >= 300) {
            JSONObject error = json.optJSONObject("error");
            throw new IOException(error == null ? "接口请求失败（" + status + "）"
                    : error.optString("message", "接口请求失败"));
        }
        return json;
    }

    private static Job parseJob(JSONObject response) throws Exception {
        JSONObject data = response.getJSONObject("data");
        JSONObject meta = response.optJSONObject("meta");
        return new Job(data.getString("id"), data.getString("status"),
                meta == null ? "mock" : meta.optString("mode", "mock"),
                data.optString("videoUrl", ""));
    }

    private static String read(InputStream input) throws IOException {
        if (input == null) return "{}";
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private <T> void success(Callback<T> callback, T value) { mainHandler.post(() -> callback.onSuccess(value)); }
    private <T> void failure(Callback<T> callback, String message) { mainHandler.post(() -> callback.onError(message)); }

    private static String friendlyMessage(Exception error) {
        if (error instanceof java.net.ConnectException) return "无法连接开发服务，请先启动 server";
        if (error instanceof java.net.SocketTimeoutException) return "开发服务响应超时，请稍后重试";
        String message = error.getMessage();
        return message == null || message.isBlank() ? "请求失败，请稍后重试" : message;
    }

    public void close() { executor.shutdownNow(); }
}
