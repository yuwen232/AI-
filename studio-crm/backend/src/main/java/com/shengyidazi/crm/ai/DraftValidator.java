package com.shengyidazi.crm.ai;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.shengyidazi.crm.lead.LeadDtos;
import org.springframework.stereotype.Component;
import java.time.OffsetDateTime;
import java.util.*;

@Component
public class DraftValidator {
    private final ObjectMapper json; private final RelativeDateResolver dates;
    public DraftValidator(ObjectMapper json,RelativeDateResolver dates) { this.json=json;this.dates=dates; }
    public JsonNode extraction(JsonNode n,String input,OffsetDateTime occurredAt) {
        try {
            LeadDtos.whitelist(n,Set.of("changes","evidence","questions","dateText"));
            var changes=n.path("changes");
            LeadDtos.whitelist(changes,LeadDtos.FIELDS);
            if(changes.has("nextFollowUpDate")) throw new IllegalArgumentException();
            strings(n,"questions",20,500);
            JsonNode evidence=n.path("evidence");
            if(!evidence.isArray() || evidence.size()>20) throw new IllegalArgumentException();
            Map<String,String> quotes=new HashMap<>();
            for(JsonNode e:evidence) {
                LeadDtos.whitelist(e,Set.of("field","quote"));
                String field=LeadDtos.text(e,"field",60,true), quote=LeadDtos.text(e,"quote",2000,true);
                if(!LeadDtos.FIELDS.contains(field) && !field.equals("dateText")) throw new IllegalArgumentException();
                if(!input.contains(quote) || quotes.put(field,quote)!=null) throw new IllegalArgumentException();
            }
            changes.fields().forEachRemaining(e->{
                String k=e.getKey();JsonNode value=e.getValue();
                if(!quotes.containsKey(k)) throw new IllegalArgumentException();
                if(k.equals("budgetAmount")) {
                    if(!value.isNull()) {
                        if(!value.isTextual() || !value.asText().matches("\\d{1,12}(\\.\\d{1,2})?")) throw new IllegalArgumentException();
                        String quote=quotes.get(k).replace(",","");
                        if(quote.matches(".*(大概|左右|约|上下|多|少|万|千).*")) throw new IllegalArgumentException();
                        if(!java.util.regex.Pattern.compile("(?<![\\d.])"+java.util.regex.Pattern.quote(value.asText())+"(?![\\d.])").matcher(quote).find()) throw new IllegalArgumentException();
                    }
                } else if(k.equals("needsFollowUp")) {
                    if(!value.isBoolean()) throw new IllegalArgumentException();
                } else {
                    if(!value.isTextual()) throw new IllegalArgumentException();
                    Set<String> allowed=switch(k) {case "service"->LeadDtos.SERVICES;case "status"->LeadDtos.STATUSES;case "source"->LeadDtos.SOURCES;default->null;};
                    if(allowed!=null && !allowed.contains(value.asText())) throw new IllegalArgumentException();
                    if(k.equals("displayName") && (value.asText().isBlank() || value.asText().codePointCount(0,value.asText().length())>32 || !quotes.get(k).contains(value.asText()))) throw new IllegalArgumentException();
                    if(k.equals("notes") && (value.asText().length()>10000 || !input.contains(value.asText()))) throw new IllegalArgumentException();
                }
            });
            ObjectNode result=(ObjectNode)n.deepCopy();ObjectNode edits=(ObjectNode)result.get("changes");
            if(n.hasNonNull("dateText")) {
                String dateText=LeadDtos.text(n,"dateText",100,true);
                if(!input.contains(dateText) || !quotes.containsKey("dateText") || !quotes.get("dateText").contains(dateText)) throw new IllegalArgumentException();
                var resolved=dates.resolve(dateText,occurredAt);
                if(resolved!=null) {
                    edits.put("nextFollowUpDate",resolved.toString());edits.put("needsFollowUp",true);
                    ArrayNode ev=(ArrayNode)result.get("evidence");
                    ev.addObject().put("field","nextFollowUpDate").put("quote",quotes.get("dateText"));
                    if(!quotes.containsKey("needsFollowUp")) ev.addObject().put("field","needsFollowUp").put("quote",quotes.get("dateText"));
                } else ((ArrayNode)result.get("questions")).add("请确认下次跟进的完整日期："+dateText);
            }
            if(edits.has("needsFollowUp") && !edits.get("needsFollowUp").asBoolean()) edits.putNull("nextFollowUpDate");
            return result;
        } catch(Exception e) { throw DeepSeekClient.invalid(); }
    }
    public JsonNode plan(JsonNode n,String facts) {
        try {
            LeadDtos.whitelist(n,Set.of("opening","questions","baseApproach","extendedApproach","nextSteps","evidence","warnings"));
            LeadDtos.text(n,"opening",3000,true);LeadDtos.text(n,"baseApproach",3000,true);LeadDtos.text(n,"extendedApproach",3000,true);
            strings(n,"questions",12,1000);strings(n,"nextSteps",12,1000);strings(n,"warnings",12,1000);strings(n,"evidence",12,2000);
            for(JsonNode quote:n.get("evidence")) if(!facts.contains(quote.asText())) throw new IllegalArgumentException();
            if(n.get("evidence").isEmpty()) throw new IllegalArgumentException();
            return n;
        } catch(Exception e) { throw DeepSeekClient.invalid(); }
    }
    public JsonNode coaching(JsonNode n) {
        try {
            LeadDtos.whitelist(n,Set.of("response","questions","warnings"));
            LeadDtos.text(n,"response",5000,true);strings(n,"questions",12,1000);strings(n,"warnings",12,1000);return n;
        } catch(Exception e) { throw DeepSeekClient.invalid(); }
    }
    private void strings(JsonNode n,String key,int count,int length) {
        JsonNode array=n.path(key);
        if(!array.isArray() || array.size()>count) throw new IllegalArgumentException();
        for(JsonNode v:array) if(!v.isTextual() || v.asText().isBlank() || v.asText().length()>length) throw new IllegalArgumentException();
    }
}
