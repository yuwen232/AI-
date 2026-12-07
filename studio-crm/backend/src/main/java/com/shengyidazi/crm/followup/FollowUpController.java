package com.shengyidazi.crm.followup;

import com.shengyidazi.crm.command.IdempotencyService;
import com.shengyidazi.crm.ai.AiDraftService;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.*;
import static com.shengyidazi.crm.followup.FollowUpDtos.*;

@RestController
@RequestMapping("/v1")
public class FollowUpController {
    private final FollowUpService follow;private final IdempotencyService commands;private final AiDraftService ai;
    public FollowUpController(FollowUpService follow,IdempotencyService commands,AiDraftService ai) { this.follow=follow;this.commands=commands;this.ai=ai; }
    @GetMapping("/leads/{id}/follow-ups") public Object logs(@PathVariable UUID id,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return follow.list(id,cursor,limit);
    }
    @PostMapping("/leads/{id}/follow-ups") public ResponseEntity<?> record(@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@RequestBody RecordInput body) {
        return commands.execute(key,"POST /leads/"+id+"/follow-ups",body,201,()->follow.record(id,body));
    }
    @PostMapping("/leads/drafts") public Object extract(@RequestBody ExtractInput body) { return ai.extract(body); }
    @PostMapping("/follow-up/plans") public ResponseEntity<?> plan(@RequestBody PlanInput body) { return ResponseEntity.status(201).body(ai.plan(body)); }
    @GetMapping("/follow-up/plans/{id}") public Object plan(@PathVariable UUID id) { return ai.getPlan(id); }
    @PostMapping("/follow-up/plans/{id}/coaching") public Object coach(@PathVariable UUID id,@RequestBody CoachingInput body) { return ai.coach(id,body); }
}
