package com.shengyidazi.crm.integration;

import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class IntegrationController {
    private final BusinessEventRepository events;
    public IntegrationController(BusinessEventRepository events) { this.events=events; }
    @GetMapping("/v1/integration/events")
    public Map<String,Object> events(@RequestParam(defaultValue="0") long afterSequence,@RequestParam(defaultValue="20") int limit) {
        return events.list(afterSequence,limit);
    }
}
