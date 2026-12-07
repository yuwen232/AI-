package com.shengyidazi.crm.resilience;

import com.shengyidazi.crm.api.ApiException;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.Map;
import java.util.function.LongSupplier;

@Component
public class ProviderCircuit {
    private final LongSupplier clock;
    private int failures;private long openedAt;private boolean open,probing;
    private long epoch;
    public ProviderCircuit(){this(System::nanoTime);}
    public ProviderCircuit(LongSupplier clock){this.clock=clock;}
    public synchronized Ticket enter() {
        long now=clock.getAsLong();
        if(open) {
            long remaining=Duration.ofSeconds(30).toNanos()-(now-openedAt);
            if(remaining>0 || probing)
                throw new ApiException(503,"AI_CIRCUIT_OPEN","AI连接暂时不稳定，请稍后重试",
                        Map.of("retryAfterSeconds",remaining>0?Math.max(1,(int)Math.ceil(remaining/1e9)):2));
            probing=true;
        }
        return new Ticket(epoch,open);
    }
    public final class Ticket implements AutoCloseable {
        private final long generation;private final boolean probe;private boolean done;
        private Ticket(long generation,boolean probe){this.generation=generation;this.probe=probe;}
        public void success(){finish(false);}
        public void failure(){finish(true);}
        private void finish(boolean fault) {
            synchronized(ProviderCircuit.this) {
                if(done)return;done=true;
                if(generation!=epoch)return; // Older in-flight successes cannot close a newly opened circuit.
                if(probe)probing=false;
                if(fault) {
                    if(probe || ++failures>=3) {open=true;openedAt=clock.getAsLong();epoch++;}
                } else {failures=0;if(probe){open=false;epoch++;}}
            }
        }
        public void close(){
            synchronized(ProviderCircuit.this){
                if(done)return;done=true;
                if(probe && generation==epoch)probing=false;
            }
        }
    }
}
