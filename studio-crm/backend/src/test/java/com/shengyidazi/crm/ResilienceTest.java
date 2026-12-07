package com.shengyidazi.crm;

import com.shengyidazi.crm.resilience.*;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.media.ImageAnalysisService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class ResilienceTest {
    @Test void rateRefillsWithoutUnboundedKeyGrowth() {
        AtomicLong clock=new AtomicLong();
        TokenBuckets buckets=new TokenBuckets(2,2,1,Duration.ofMinutes(10),clock::get);
        assertEquals(0,buckets.take("a"));assertEquals(0,buckets.take("a"));assertEquals(1,buckets.take("a"));
        assertEquals(0,buckets.take("b"));assertEquals(30,buckets.take("c"));assertEquals(2,buckets.size());
        clock.addAndGet(Duration.ofSeconds(1).toNanos());assertEquals(0,buckets.take("a"));
        clock.addAndGet(Duration.ofMinutes(11).toNanos());assertEquals(0,buckets.take("c"));assertEquals(1,buckets.size());
    }
    @Test void concurrentAdmissionsReleaseExactlyOnce() throws Exception {
        ModelAdmission model=new ModelAdmission();UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID();
        var one=model.acquire(a);var two=model.acquire(a);
        assertEquals("AI_BUSY",assertThrows(ApiException.class,()->model.acquire(a)).code);
        var three=model.acquire(b);var four=model.acquire(b);
        assertEquals("AI_BUSY",assertThrows(ApiException.class,()->model.acquire(c)).code);
        ExecutorService threads=Executors.newFixedThreadPool(8);
        try {
            var tasks=new ArrayList<Callable<Void>>();
            for(int i=0;i<8;i++)tasks.add(()->{one.close();return null;});
            for(var result:threads.invokeAll(tasks))result.get();
            try(var fifth=model.acquire(c)){
                assertEquals("AI_BUSY",assertThrows(ApiException.class,()->model.acquire(UUID.randomUUID())).code);
            }
        } finally {threads.shutdownNow();two.close();three.close();four.close();one.close();}
        try(var lease=model.acquire(a)){}
        assertEquals("AI_RATE_LIMITED",assertThrows(ApiException.class,()->model.acquire(a)).code);
        try(var lease=model.acquire(UUID.randomUUID())){}
    }
    @Test void circuitUsesOneProbeAndIgnoresOlderSuccess() {
        AtomicLong clock=new AtomicLong();ProviderCircuit circuit=new ProviderCircuit(clock::get);
        var old=circuit.enter();
        for(int i=0;i<3;i++){try(var call=circuit.enter()){call.failure();}}
        old.success();old.close();
        assertEquals(503,assertThrows(ApiException.class,circuit::enter).status);
        clock.addAndGet(Duration.ofSeconds(30).toNanos());
        var probe=circuit.enter();assertThrows(ApiException.class,circuit::enter);
        probe.failure();probe.close();assertThrows(ApiException.class,circuit::enter);
        clock.addAndGet(Duration.ofSeconds(30).toNanos());
        try(var good=circuit.enter()){good.success();}
        try(var next=circuit.enter()){next.success();}
    }
    @Test void rejectsDisguisedImagesAndCustomerFields() throws Exception {
        assertThrows(ApiException.class,()->ImageAnalysisService.validateImage("not an image".getBytes()));
        BufferedImage bitmap=new BufferedImage(48,24,BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(bitmap,"png",out);
        assertEquals("image/png",ImageAnalysisService.validateImage(out.toByteArray()));
        out.reset();ImageIO.write(bitmap,"gif",out);
        assertThrows(ApiException.class,()->ImageAnalysisService.validateImage(out.toByteArray()));
        ObjectMapper json=new ObjectMapper();
        assertThrows(ApiException.class,()->ImageAnalysisService.validateOutput(json.readTree(
                "{\"text\":\"\",\"observations\":[],\"warnings\":[],\"displayName\":\"虚构客户\"}")));
    }
}
