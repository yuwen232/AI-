package com.shengyidazi.crm.followup;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.lead.*;
import com.shengyidazi.crm.integration.BusinessEventRepository;
import com.shengyidazi.crm.ai.AiDraftService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.shengyidazi.crm.followup.FollowUpDtos.*;
import static com.shengyidazi.crm.lead.LeadDtos.*;

@Service
public class FollowUpService {
    private final LeadRepository leads; private final FollowUpRepository logs; private final BusinessEventRepository events;
    private final ObjectMapper json; private final AiDraftService ai;
    public FollowUpService(LeadRepository leads,FollowUpRepository logs,BusinessEventRepository events,ObjectMapper json,AiDraftService ai) {
        this.leads=leads;this.logs=logs;this.events=events;this.json=json;this.ai=ai;
    }
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> list(UUID id,String cursor,int limit) { leads.get(id,false);return logs.list(id,cursor,limit); }
    @Transactional public Map<String,Object> record(UUID id,RecordInput input) {
        Lead old=leads.get(id,true);version(input.expectedVersion(),old);
        AiDraftService.validateText(input.result(),10000,"请填写实际沟通记录");
        AiDraftService.validateTime(input.occurredAt());
        if(input.status()==null || !STATUSES.contains(input.status()) || input.needsFollowUp()==null) throw ApiException.invalid("请选择客户状态和跟进安排");
        if(input.needsFollowUp() && input.nextFollowUpDate()==null) throw ApiException.invalid("需要二次跟进时，请填写日期");
        if(input.planId()!=null) ai.validatePlanLink(input.planId(),id,old.version());
        ObjectNode n=json.valueToTree(old);
        List<String> remove=new ArrayList<>();n.fieldNames().forEachRemaining(k->{if(!FIELDS.contains(k)) remove.add(k);});remove.forEach(n::remove);
        n.put("status",input.status());n.put("needsFollowUp",input.needsFollowUp());
        if(input.nextFollowUpDate()==null) n.putNull("nextFollowUpDate");else n.put("nextFollowUpDate",input.nextFollowUpDate().toString());
        Lead updated=leads.update(id,validate(n));
        Log log=logs.append(id,input);
        events.append(id,updated.version(),"follow_up.recorded",Map.of("lead",updated,"log",log));
        if(!old.status().equals(updated.status())) events.append(id,updated.version(),"contact.status_changed",Map.of("lead",updated,"previousStatus",old.status()));
        return Map.of("lead",updated,"log",log);
    }
}
