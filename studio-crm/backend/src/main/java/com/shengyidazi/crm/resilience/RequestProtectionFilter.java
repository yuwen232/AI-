package com.shengyidazi.crm.resilience;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shengyidazi.crm.api.ApiException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;
import java.time.Duration;
import java.util.*;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE+10)
public class RequestProtectionFilter extends OncePerRequestFilter {
    private final ObjectMapper json;private final boolean enabled;
    private final TokenBuckets global=new TokenBuckets(1,120,60,Duration.ofMinutes(10));
    private final TokenBuckets sources=new TokenBuckets(4096,60,30,Duration.ofMinutes(10));
    private final TokenBuckets studios;
    public RequestProtectionFilter(ObjectMapper json,Environment env) {
        this.json=json;enabled=env.getProperty("crm.protection.enabled",Boolean.class,true);
        studios=new TokenBuckets(4096,env.getProperty("crm.protection.studio-burst",Integer.class,30),
                env.getProperty("crm.protection.studio-per-second",Double.class,5d),Duration.ofMinutes(10));
    }
    public void admitStudio(UUID id) {
        if(enabled) reject(studios.take(id.toString()));
    }
    private void reject(int seconds) {
        if(seconds>0) throw new ApiException(429,"RATE_LIMITED","请求过于频繁，请稍后重试",Map.of("retryAfterSeconds",seconds));
    }
    @Override protected void doFilterInternal(HttpServletRequest q,HttpServletResponse r,FilterChain chain) throws IOException,ServletException {
        if(!q.getRequestURI().startsWith("/v1/")) {chain.doFilter(q,r);return;}
        q.setAttribute("requestId",UUID.randomUUID().toString());
        r.setHeader("X-Request-Id",q.getAttribute("requestId").toString());
        try {
            if(enabled) {reject(global.take("all"));reject(sources.take(q.getRemoteAddr()));}
            boolean upload=Set.of("/v1/media/images/analyze","/v1/media/audio/transcriptions").contains(q.getRequestURI());
            int limit=upload?5*1024*1024:64*1024;
            if(q.getContentLengthLong()>limit) throw tooLarge(upload);
            // Also bound chunked requests. Servlet multipart parsing remains responsible for form handling.
            if(!upload && !Set.of("GET","HEAD","OPTIONS").contains(q.getMethod())) {
                byte[] body=q.getInputStream().readNBytes(limit+1);
                if(body.length>limit) throw tooLarge(upload);
                q=new BufferedRequest(q,body);
            }
            chain.doFilter(q,r);
        } catch(ApiException e) {writeError(json,q,r,e);}
    }
    private ApiException tooLarge(boolean upload) {
        return new ApiException(413,"PAYLOAD_TOO_LARGE",upload?"文件上传请求最多5 MiB":"请求正文最多64 KiB");
    }
    public static void writeError(ObjectMapper json,HttpServletRequest q,HttpServletResponse r,ApiException e) throws IOException {
        if(r.isCommitted())return;
        r.setStatus(e.status);r.setContentType("application/json;charset=UTF-8");
        if(e.details.containsKey("retryAfterSeconds"))r.setHeader("Retry-After",e.details.get("retryAfterSeconds").toString());
        json.writeValue(r.getOutputStream(),Map.of("code",e.code,"message",e.getMessage(),"details",e.details,
                "requestId",String.valueOf(q.getAttribute("requestId"))));
    }
    private static final class BufferedRequest extends HttpServletRequestWrapper {
        private final byte[] body;
        BufferedRequest(HttpServletRequest q,byte[] body) {super(q);this.body=body;}
        @Override public ServletInputStream getInputStream() {
            ByteArrayInputStream in=new ByteArrayInputStream(body);
            return new ServletInputStream() {
                public int read(){return in.read();}
                public int read(byte[] b,int off,int len){return in.read(b,off,len);}
                public boolean isFinished(){return in.available()==0;}
                public boolean isReady(){return true;}
                public void setReadListener(ReadListener listener){throw new UnsupportedOperationException("Synchronous JSON input");}
            };
        }
        @Override public BufferedReader getReader(){return new BufferedReader(new InputStreamReader(getInputStream(),java.nio.charset.StandardCharsets.UTF_8));}
    }
}
