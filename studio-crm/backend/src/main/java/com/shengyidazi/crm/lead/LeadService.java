package com.shengyidazi.crm.lead;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.integration.BusinessEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.shengyidazi.crm.lead.LeadDtos.*;

@Service
public class LeadService {
    private final LeadRepository repo; private final ObjectMapper json; private final BusinessEventRepository events;
    public LeadService(LeadRepository repo,ObjectMapper json,BusinessEventRepository events) { this.repo=repo;this.json=json;this.events=events; }
    public Lead get(UUID id) { return repo.get(id,false); }
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> list(String filter,String q,String cursor,int limit) { return repo.list(filter,q,cursor,limit); }
    @Transactional public Lead create(JsonNode input) {
        Lead lead=repo.create(validate(input));events.append(lead.id(),lead.version(),"contact.created",Map.of("lead",lead));return lead;
    }
    @Transactional public Lead patch(UUID id,Patch patch) {
        Lead old=repo.get(id,true);version(patch.expectedVersion(),old);
        whitelist(patch.changes(),FIELDS);
        if(patch.changes().isEmpty()) throw ApiException.invalid("请选择需要修改的字段");
        ObjectNode merged=json.valueToTree(old);
        List<String> remove=new ArrayList<>();merged.fieldNames().forEachRemaining(k->{if(!FIELDS.contains(k)) remove.add(k);});remove.forEach(merged::remove);
        patch.changes().fields().forEachRemaining(e->merged.set(e.getKey(),e.getValue()));
        Lead lead=repo.update(id,validate(merged));
        events.append(id,lead.version(),"contact.updated",Map.of("lead",lead));
        if(!old.status().equals(lead.status())) events.append(id,lead.version(),"contact.status_changed",Map.of("lead",lead,"previousStatus",old.status()));
        return lead;
    }
}
