package com.shengyidazi.crm.resilience;

import java.time.Duration;
import java.util.*;
import java.util.function.LongSupplier;

/** Bounded key storage; denied requests never create fresh full buckets by evicting active keys. */
public final class TokenBuckets {
    private record Bucket(double tokens,long updated,long seen) {}
    private final Map<String,Bucket> buckets=new HashMap<>();
    private final int capacity,burst; private final double perNano; private final long ttl;
    private final LongSupplier clock;
    private long nextSweep;
    public TokenBuckets(int capacity,int burst,double perSecond,Duration ttl) {
        this(capacity,burst,perSecond,ttl,System::nanoTime);
    }
    public TokenBuckets(int capacity,int burst,double perSecond,Duration ttl,LongSupplier clock) {
        this.capacity=capacity;this.burst=burst;this.perNano=perSecond/1_000_000_000d;this.ttl=ttl.toNanos();this.clock=clock;
    }
    /** Zero grants admission; positive value is the minimum retry delay in seconds. */
    public synchronized int take(String key) {
        long now=clock.getAsLong();
        if(now>=nextSweep) { buckets.entrySet().removeIf(e->now-e.getValue().seen>=ttl);nextSweep=now+Duration.ofSeconds(30).toNanos(); }
        Bucket old=buckets.get(key);
        if(old==null && buckets.size()>=capacity) return 30;
        double tokens=old==null?burst:Math.min(burst,old.tokens+Math.max(0,now-old.updated)*perNano);
        boolean allowed=tokens>=1;
        buckets.put(key,new Bucket(allowed?tokens-1:tokens,now,now));
        return allowed?0:Math.max(1,(int)Math.ceil((1-tokens)/perNano/1_000_000_000d));
    }
    public synchronized int size() { return buckets.size(); }
}
