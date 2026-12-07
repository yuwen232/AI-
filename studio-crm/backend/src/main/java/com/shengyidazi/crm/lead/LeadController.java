package com.shengyidazi.crm.lead;

import com.fasterxml.jackson.databind.JsonNode;
import com.shengyidazi.crm.command.IdempotencyService;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.*;

@RestController
@RequestMapping("/v1/leads")
public class LeadController {
    private final LeadService leads; private final IdempotencyService commands;
    public LeadController(LeadService leads,IdempotencyService commands) { this.leads=leads;this.commands=commands; }
    @GetMapping public Object list(@RequestParam(defaultValue="ALL") String filter,@RequestParam(defaultValue="") String q,
                                  @RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return leads.list(filter,q,cursor,limit);
    }
    @GetMapping("/{id}") public Object get(@PathVariable UUID id) { return leads.get(id); }
    @PostMapping public ResponseEntity<?> create(@RequestHeader("Idempotency-Key") String key,@RequestBody JsonNode body) {
        return commands.execute(key,"POST /leads",body,201,()->leads.create(body));
    }
    @PatchMapping("/{id}") public ResponseEntity<?> patch(@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@RequestBody LeadDtos.Patch body) {
        return commands.execute(key,"PATCH /leads/"+id,body,200,()->leads.patch(id,body));
    }
}
