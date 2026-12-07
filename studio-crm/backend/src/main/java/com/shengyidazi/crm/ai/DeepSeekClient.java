package com.shengyidazi.crm.ai;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.config.AppSettings;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.io.*;
import com.shengyidazi.crm.resilience.*;
import com.shengyidazi.crm.session.StudioContext;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.Supplier;

@Component
public class DeepSeekClient {
    private final AppSettings settings; private final ObjectMapper json;
    private final ModelAdmission admission;private final ProviderCircuit circuit;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    public DeepSeekClient(AppSettings settings,ObjectMapper json,ModelAdmission admission,ProviderCircuit circuit) {
        this.settings=settings;this.json=json;this.admission=admission;this.circuit=circuit;
    }
    public JsonNode generate(String prompt,String user) {
        return generateContent(prompt,()->user);
    }
    public JsonNode analyzeImage(String prompt,String mime,byte[] bytes) {
        if(!settings.aiModel().equals("deepseek-flash"))throw new ApiException(503,"AI_VISION_NOT_CONFIGURED","请配置支持图片的 deepseek-flash 模型");
        return generateContent(prompt,()->List.of(Map.of("type","text","text","请分析图片，按要求返回JSON。"),
                Map.of("type","image_url","image_url",Map.of("url","data:"+mime+";base64,"+Base64.getEncoder().encodeToString(bytes)))));
    }
    private JsonNode generateContent(String prompt,Supplier<Object> user) {
        if(settings.aiKey().isBlank()) throw new ApiException(503,"AI_NOT_CONFIGURED","AI尚未配置，可先手动录入或保存跟进；填写后端DeepSeek密钥后重启");
        try(var lease=admission.acquire(StudioContext.id());var ticket=circuit.enter()) {
          try {
            URI base=URI.create(settings.aiBase().replaceAll("/+$","")+"/chat/completions");
            if(!"https".equals(base.getScheme()) || base.getHost()==null || base.getUserInfo()!=null) throw new IllegalStateException("DeepSeek地址必须为HTTPS");
            Map<String,Object> body=Map.of("model",settings.aiModel(),"messages",List.of(
                    Map.of("role","system","content",prompt),Map.of("role","user","content",user.get())),
                    "thinking",Map.of("type","disabled"),"response_format",Map.of("type","json_object"),"stream",false,"max_tokens",2048,
                    "user_id",StudioContext.id().toString());
            HttpRequest request=HttpRequest.newBuilder(base).timeout(Duration.ofSeconds(45)).header("Content-Type","application/json")
                    .header("Authorization","Bearer "+settings.aiKey()).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            HttpResponse<String> response=client.send(request,info->new LimitedBody());
            if(response.statusCode()>=500)ticket.failure();else ticket.success();
            if(response.statusCode()==401 || response.statusCode()==403 || response.statusCode()==402)
                throw new ApiException(503,"AI_AUTH_FAILED","DeepSeek鉴权或余额受阻，请检查后端配置");
            if(response.statusCode()==429) throw new ApiException(429,"AI_RATE_LIMITED","DeepSeek请求受限，请稍后主动重试",Map.of("retryAfterSeconds",30));
            if(response.statusCode()<200 || response.statusCode()>=300) throw new ApiException(503,"AI_UNAVAILABLE","DeepSeek暂不可用，请稍后重试");
            return parseEnvelope(response.body());
        } catch(ApiException e) { throw e; }
        catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw invalid(); }
        catch(HttpTimeoutException e) {ticket.failure();throw new ApiException(504,"AI_TIMEOUT","AI响应超时，输入已保留，请主动重试");}
        catch(InterruptedException e) { ticket.failure();Thread.currentThread().interrupt();throw new ApiException(503,"AI_UNAVAILABLE","AI请求已中断，请主动重试"); }
        catch(IOException e) {
            for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause instanceof BodyTooLarge) {ticket.success();throw invalid();}
            ticket.failure();throw new ApiException(503,"AI_UNAVAILABLE","无法连接DeepSeek，请检查后端网络和配置后重试");
        }
        catch(Exception e) { throw new ApiException(503,"AI_UNAVAILABLE","DeepSeek配置或请求异常，请检查配置"); }
        }
    }
    public JsonNode parseEnvelope(String body) {
        try {
            if(body==null || body.length()>200000) throw invalid();
            JsonNode root=json.readTree(body), choices=root.path("choices");
            if(!choices.isArray() || choices.isEmpty()) throw invalid();
            JsonNode first=choices.get(0);
            if(!"stop".equals(first.path("finish_reason").asText())) throw invalid();
            JsonNode content=first.path("message").path("content");
            if(!content.isTextual() || content.asText().isBlank()) throw invalid();
            JsonNode output=json.readTree(content.asText());
            if(!output.isObject()) throw invalid();
            return output;
        } catch(ApiException e) { throw e; }
        catch(Exception e) { throw invalid(); }
    }
    public static ApiException invalid() { return new ApiException(502,"AI_INVALID_RESPONSE","AI输出未通过核验，请重试或手动填写"); }
    private static final class BodyTooLarge extends IOException {}
    private static final class LimitedBody implements HttpResponse.BodySubscriber<String> {
        private final HttpResponse.BodySubscriber<String> delegate=HttpResponse.BodySubscribers.ofString(StandardCharsets.UTF_8);
        private Flow.Subscription subscription;private int bytes;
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
