package com.shengyidazi.crm.media;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.config.AppSettings;
import com.shengyidazi.crm.resilience.*;
import com.shengyidazi.crm.session.StudioContext;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

@Component
public final class SiliconFlowClient {
    private final AppSettings settings;private final ObjectMapper json;private final ModelAdmission admission;
    // Independent of DeepSeek: one provider's failures must not trip the other.
    private final ProviderCircuit circuit=new ProviderCircuit();
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public SiliconFlowClient(AppSettings settings,ObjectMapper json,ModelAdmission admission) {
        this.settings=settings;this.json=json;this.admission=admission;
    }
    public String transcribe(byte[] wav) {
        if(settings.speechKey().isBlank())throw new ApiException(503,"ASR_NOT_CONFIGURED",
                "语音转写尚未配置，请填写后端 SILICONFLOW_API_KEY 后重启；原输入已保留");
        URI uri;
        try {
            uri=URI.create(settings.speechBase().replaceAll("/+$","")+"/audio/transcriptions");
            if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null ||
                    uri.getQuery()!=null || uri.getFragment()!=null ||
                    !Set.of("FunAudioLLM/SenseVoiceSmall","TeleAI/TeleSpeechASR").contains(settings.speechModel()))
                throw new IllegalArgumentException();
        } catch(Exception e){throw new ApiException(503,"ASR_CONFIG_INVALID","请检查后端硅基流动地址和语音模型配置");}
        try(var lease=admission.acquire(StudioContext.id());var ticket=circuit.enter()) {
            try {
                String boundary="crm-audio-"+UUID.randomUUID();
                byte[] before=("--"+boundary+"\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n"+
                        settings.speechModel()+"\r\n--"+boundary+
                        "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"recording.wav\"\r\n"+
                        "Content-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8);
                byte[] after=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
                HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(45))
                        .header("Authorization","Bearer "+settings.speechKey())
                        .header("Content-Type","multipart/form-data; boundary="+boundary).header("Accept","application/json")
                        .POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(before),
                                HttpRequest.BodyPublishers.ofByteArray(wav),HttpRequest.BodyPublishers.ofByteArray(after))).build();
                HttpResponse<String> response=send(request);
                if(response.statusCode()>=500)ticket.failure();else ticket.success();
                int status=response.statusCode();
                if(status==401 || status==403 || status==402)throw new ApiException(503,"ASR_AUTH_FAILED","硅基流动鉴权或余额受阻，请检查后端密钥和账户");
                if(status==429)throw new ApiException(429,"ASR_RATE_LIMITED","硅基流动请求受限，请稍后主动重试",
                        Map.of("retryAfterSeconds",retryAfter(response.headers())));
                if(status<200 || status>=300)throw new ApiException(503,"ASR_UNAVAILABLE","硅基流动暂未完成转写，请检查模型和音频后重试");
                return parseText(response.body());
            } catch(ApiException e){throw e;}
            catch(HttpTimeoutException e){ticket.failure();throw new ApiException(504,"ASR_TIMEOUT","语音转写超时，录音已保留，请主动重试");}
            catch(InterruptedException e){ticket.failure();Thread.currentThread().interrupt();throw new ApiException(503,"ASR_UNAVAILABLE","语音转写已中断，请主动重试");}
            catch(IOException e) {
                for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause instanceof BodyTooLarge){ticket.success();throw invalid();}
                ticket.failure();throw new ApiException(503,"ASR_UNAVAILABLE","无法连接硅基流动，录音已保留，请检查后端网络后重试");
            } catch(Exception e){throw new ApiException(503,"ASR_CONFIG_INVALID","硅基流动请求配置异常，请检查后端配置");}
        }
    }
    private HttpResponse<String> send(HttpRequest request) throws IOException,InterruptedException {
        CompletableFuture<HttpResponse<String>> pending=http.sendAsync(request,info->new LimitedBody());
        try{return pending.get(45,TimeUnit.SECONDS);}
        catch(TimeoutException e){pending.cancel(true);throw new HttpTimeoutException("ASR request deadline");}
        catch(InterruptedException e){pending.cancel(true);throw e;}
        catch(ExecutionException e) {
            if(e.getCause() instanceof IOException io)throw io;
            throw new IOException("ASR request failed",e.getCause());
        }
    }
    public String parseText(String body) {
        try {
            if(body==null || body.length()>200000)throw invalid();
            JsonNode root=json.readTree(body);
            if(root==null || !root.isObject() || !root.path("text").isTextual())throw invalid();
            String text=root.path("text").asText().strip();
            if(text.isBlank() || text.length()>10000)throw invalid();
            return text;
        } catch(ApiException e){throw e;}catch(Exception e){throw invalid();}
    }
    private int retryAfter(HttpHeaders headers) {
        String value=headers.firstValue("Retry-After").orElse("30");
        try{return (int)Math.max(1,Math.min(3600,Long.parseLong(value)));}
        catch(Exception e) {
            try{return (int)Math.max(1,Math.min(3600,Duration.between(Instant.now(),
                    ZonedDateTime.parse(value,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).getSeconds()));}
            catch(Exception ignored){return 30;}
        }
    }
    private static ApiException invalid(){return new ApiException(502,"ASR_INVALID_RESPONSE","未得到有效转写文字，录音已保留，请重试或重新录音");}
    private static final class BodyTooLarge extends IOException {}
    private static final class LimitedBody implements HttpResponse.BodySubscriber<String> {
        private final HttpResponse.BodySubscriber<String> delegate=HttpResponse.BodySubscribers.ofString(StandardCharsets.UTF_8);
        private Flow.Subscription subscription;private long bytes;
        public CompletionStage<String> getBody(){return delegate.getBody();}
        public void onSubscribe(Flow.Subscription s){subscription=s;delegate.onSubscribe(s);}
        public void onNext(List<ByteBuffer> buffers){
            for(ByteBuffer b:buffers)bytes+=b.remaining();
            if(bytes>200000){subscription.cancel();delegate.onError(new BodyTooLarge());return;}
            delegate.onNext(buffers);
        }
        public void onError(Throwable t){delegate.onError(t);}
        public void onComplete(){delegate.onComplete();}
    }
}
