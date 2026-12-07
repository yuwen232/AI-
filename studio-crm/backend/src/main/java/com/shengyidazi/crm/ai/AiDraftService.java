package com.shengyidazi.crm.ai;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.config.AppSettings;
import com.shengyidazi.crm.followup.FollowUpDtos.*;
import com.shengyidazi.crm.lead.*;
import com.shengyidazi.crm.session.StudioContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.io.ClassPathResource;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Service
public class AiDraftService {
    private final DeepSeekClient model; private final DraftValidator validator; private final LeadRepository leads;
    private final JdbcTemplate db;private final ObjectMapper json;private final AppSettings settings;private final TransactionTemplate tx;
    public AiDraftService(DeepSeekClient model,DraftValidator validator,LeadRepository leads,JdbcTemplate db,ObjectMapper json,AppSettings settings,TransactionTemplate tx) {
        this.model=model;this.validator=validator;this.leads=leads;this.db=db;this.json=json;this.settings=settings;this.tx=tx;
    }
    public JsonNode extract(ExtractInput input) {
        validateText(input.text(),10000,"请先填写或核对原文");validateTime(input.occurredAt());
        if(!Set.of("TEXT","VOICE","OCR","IMAGE").contains(input.inputType()==null?"":input.inputType())) throw ApiException.invalid("输入方式不正确");
        checkReference(input.leadId(),input.expectedVersion(),false);
        String facts=encode(Map.of("text",input.text(),"inputType",input.inputType(),"occurredAt",input.occurredAt(),"timezone","Asia/Shanghai"));
        JsonNode output=validator.extraction(model.generate(prompt("extraction"),facts),input.text(),input.occurredAt());
        checkReference(input.leadId(),input.expectedVersion(),false);
        return output;
    }
    public Map<String,Object> plan(PlanInput input) {
        validateText(input.brief(),10000,"请填写已核对的客户简况");
        if(!Set.of("EMPATHETIC","CONSULTATIVE","DIRECT","CUSTOM").contains(input.style()==null?"":input.style())) throw ApiException.invalid("销售风格不正确");
        if(input.style().equals("CUSTOM")) validateText(input.customStyle(),60,"自定义风格为必填，最多60字");
        else if(input.customStyle()!=null && input.customStyle().length()>60) throw ApiException.invalid("自定义风格最多60字");
        LeadDtos.Lead lead=checkReference(input.leadId(),input.expectedVersion(),false);
        Map<String,Object> context=new LinkedHashMap<>();context.put("brief",input.brief());context.put("style",input.style());
        context.put("customStyle",input.customStyle());context.put("lead",lead);
        String facts=encode(context);
        JsonNode output=validator.plan(model.generate(prompt("plan"),facts),facts);
        UUID id=UUID.randomUUID();
        tx.executeWithoutResult(status->{
            checkReference(input.leadId(),input.expectedVersion(),true);
            db.update("INSERT INTO crm.follow_up_plan(id,studio_id,contact_id,contact_version,brief,style,custom_style,output,model) VALUES (?,?,?,?,?,?,?,?::jsonb,?)",
                    id,StudioContext.id(),input.leadId(),input.expectedVersion(),input.brief(),input.style(),input.customStyle(),encode(output),settings.aiModel());
        });
        return getPlan(id);
    }
    private LeadDtos.Lead checkReference(UUID id,Long version,boolean lock) {
        if(id==null) { if(version!=null) throw ApiException.invalid("无关联客户时不能提供版本");return null; }
        LeadDtos.Lead lead=leads.get(id,lock);LeadDtos.version(version,lead);return lead;
    }
    public Map<String,Object> getPlan(UUID id) {
        var rows=db.query("SELECT * FROM crm.follow_up_plan WHERE studio_id=? AND id=?",(r,n)->{
            Map<String,Object> p=new LinkedHashMap<>();
            p.put("id",r.getString("id"));p.put("leadId",r.getString("contact_id"));
            p.put("expectedVersion",r.getObject("contact_version"));p.put("brief",r.getString("brief"));
            p.put("style",r.getString("style"));p.put("customStyle",r.getString("custom_style"));
            p.put("output",decode(r.getString("output")));p.put("model",r.getString("model"));
            p.put("createdAt",r.getObject("created_at",OffsetDateTime.class));return p;
        },StudioContext.id(),id);
        if(rows.isEmpty()) throw ApiException.notFound();
        var p=rows.get(0);
        boolean stale=p.get("leadId")!=null && leads.get(UUID.fromString((String)p.get("leadId")),false).version()!=((Number)p.get("expectedVersion")).longValue();
        p.put("stale",stale);return p;
    }
    public void validatePlanLink(UUID planId,UUID contactId,long version) {
        var p=getPlan(planId);
        if(p.get("leadId")==null || !contactId.toString().equals(p.get("leadId"))) throw ApiException.invalid("沟通草稿未关联当前客户，请取消草稿关联后保存");
        if((Boolean)p.get("stale") || ((Number)p.get("expectedVersion")).longValue()!=version)
            throw new ApiException(409,"PLAN_STALE","客户信息已变化，请核对简况后重新生成，或取消草稿关联直接记录");
    }
    public JsonNode coach(UUID id,CoachingInput input) {
        validateText(input.topic(),200,"请选择或填写陪练话题");
        if(input.userText()!=null && input.userText().length()>3000) throw ApiException.invalid("陪练输入最多3000字");
        var p=getPlan(id);
        if((Boolean)p.get("stale")) throw new ApiException(409,"PLAN_STALE","草稿引用的客户信息已变化，请重新核对");
        Map<String,Object> facts=new LinkedHashMap<>();facts.put("plan",p);facts.put("topic",input.topic());facts.put("userText",input.userText());
        JsonNode output=validator.coaching(model.generate(prompt("coaching"),encode(facts)));
        if((Boolean)getPlan(id).get("stale")) throw new ApiException(409,"PLAN_STALE","客户信息已变化，请重新核对");
        return output;
    }
    private String prompt(String name) {
        try(var in=new ClassPathResource("prompts/"+name+".txt").getInputStream()) { return new String(in.readAllBytes(),StandardCharsets.UTF_8); }
        catch(Exception e) { throw new IllegalStateException(e); }
    }
    private String encode(Object value) { try { return json.writeValueAsString(value); } catch(Exception e) { throw new IllegalStateException(e); } }
    private JsonNode decode(String value) { try { return json.readTree(value); } catch(Exception e) { throw new IllegalStateException(e); } }
    public static void validateText(String text,int max,String message) {
        if(text==null || text.isBlank() || text.codePointCount(0,text.length())>max) throw ApiException.invalid(message);
    }
    public static void validateTime(OffsetDateTime time) {
        if(time==null || time.isAfter(OffsetDateTime.now().plusMinutes(5))) throw ApiException.invalid("请填写有效的实际沟通时间，不能在未来");
    }
}
