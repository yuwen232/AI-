package com.shengyidazi.crm.resilience;

import com.shengyidazi.crm.api.ApiException;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.*;

@Component
public class ModelAdmission {
    private final TokenBuckets rates=new TokenBuckets(4096,3,12d/60,Duration.ofMinutes(10));
    private final Map<UUID,Integer> active=new HashMap<>();
    private int total;
    public synchronized Lease acquire(UUID studio) {
        if(total>=4 || active.getOrDefault(studio,0)>=2)
            throw new ApiException(429,"AI_BUSY","AI正在处理其他请求，请稍后重试",Map.of("retryAfterSeconds",2));
        int retry=rates.take(studio.toString());
        if(retry>0) throw new ApiException(429,"AI_RATE_LIMITED","本工作室AI调用过于频繁，请稍后重试",Map.of("retryAfterSeconds",retry));
        total++;active.merge(studio,1,Integer::sum);return new Lease(studio);
    }
    public final class Lease implements AutoCloseable {
        private final UUID studio;private boolean closed;
        private Lease(UUID studio){this.studio=studio;}
        public void close() {
            synchronized(ModelAdmission.this) {
                if(closed)return;closed=true;total--;
                int left=active.get(studio)-1;if(left==0)active.remove(studio);else active.put(studio,left);
            }
        }
    }
}
