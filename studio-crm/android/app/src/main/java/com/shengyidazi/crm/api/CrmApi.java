package com.shengyidazi.crm.api;

import android.os.*;
import com.google.gson.*;
import okhttp3.*;
import java.io.IOException;
import java.io.File;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class CrmApi {
    private final String base,token;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
            .readTimeout(50,TimeUnit.SECONDS).callTimeout(55,TimeUnit.SECONDS).retryOnConnectionFailure(false).build();
    private final Set<Call> active=Collections.synchronizedSet(new HashSet<>());
    private boolean closed;
    public interface Result { void success(JsonObject value);void failure(ApiError error); }
    public CrmApi(String base,String token) { this.base=base.replaceAll("/+$","");this.token=token; }
    public void request(String method,String path,JsonObject body,String key,Result result) {
        if(closed) return;
        Request.Builder b=new Request.Builder().url(base+"/v1"+path).header("Authorization","Bearer "+token).header("Accept","application/json");
        if(key!=null) b.header("Idempotency-Key",key);
        RequestBody content=body==null?null:RequestBody.create(body.toString(),MediaType.get("application/json; charset=utf-8"));
        b.method(method,content);
        execute(b.build(),result);
    }
    public void analyzeImage(byte[] jpeg,Result result) {
        if(closed)return;
        RequestBody body=new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file","image.jpg",RequestBody.create(jpeg,MediaType.get("image/jpeg"))).build();
        execute(new Request.Builder().url(base+"/v1/media/images/analyze").header("Authorization","Bearer "+token)
                .header("Accept","application/json").post(body).build(),result);
    }
    public Call transcribeAudio(File wav,Result result) {
        if(closed)return null;
        RequestBody body=new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file","recording.wav",RequestBody.create(wav,MediaType.get("audio/wav"))).build();
        return execute(new Request.Builder().url(base+"/v1/media/audio/transcriptions")
                .header("Authorization","Bearer "+token).header("Accept","application/json").post(body).build(),result);
    }
    private Call execute(Request request,Result result) {
        Call call=http.newCall(request);active.add(call);
        call.enqueue(new Callback() {
            public void onFailure(Call c,IOException e) {
                active.remove(c);
                deliver(()->result.failure(new ApiError(0,"NETWORK_ERROR","连接失败，尚未确认保存。请检查网络后重试，输入已保留。",new JsonObject(),"")));
            }
            public void onResponse(Call c,Response response) {
                active.remove(c);
                try(response) {
                    JsonObject value=JsonParser.parseString(response.body()==null?"{}":response.body().string()).getAsJsonObject();
                    if(response.isSuccessful()) deliver(()->result.success(value));
                    else {
                        ApiError error=new ApiError(response.code(),ApiModels.text(value,"code"),ApiModels.text(value,"message"),
                                value.has("details") && value.get("details").isJsonObject()?value.getAsJsonObject("details"):new JsonObject(),ApiModels.text(value,"requestId"));
                        deliver(()->result.failure(error));
                    }
                } catch(Exception e) {
                    deliver(()->result.failure(new ApiError(0,"INVALID_RESPONSE","服务响应格式异常，尚未确认保存，请稍后重试。",new JsonObject(),"")));
                }
            }
        });
        return call;
    }
    private void deliver(Runnable r) { main.post(()->{ if(!closed) r.run(); }); }
    public void close() { closed=true;synchronized(active){active.forEach(Call::cancel);active.clear();}http.connectionPool().evictAll();http.dispatcher().executorService().shutdown(); }
    public static String query(String value) {
        try {return java.net.URLEncoder.encode(value,"UTF-8");}
        catch(java.io.UnsupportedEncodingException e){throw new IllegalStateException(e);}
    }
    public static class Submission {
        private String content,key;
        public String key(JsonObject body) {
            String now=body.toString();
            if(!now.equals(content)) {content=now;key=UUID.randomUUID().toString();}
            return key;
        }
        public void reset() { content=null;key=null; }
        public void save(JsonObject state) {
            if(content!=null){state.addProperty("_submissionContent",content);state.addProperty("_submissionKey",key);}
        }
        public void restore(JsonObject state) {
            if(state!=null && state.has("_submissionContent") && state.has("_submissionKey")){
                content=ApiModels.text(state,"_submissionContent");key=ApiModels.text(state,"_submissionKey");
            }
        }
    }
}
