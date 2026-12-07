package com.shengyidazi.crm.command;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.config.AppSettings;
import com.shengyidazi.crm.session.StudioContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.function.Supplier;

@Service
public class IdempotencyService {
    private final JdbcTemplate db; private final ObjectMapper json;
    public IdempotencyService(JdbcTemplate db,ObjectMapper json) { this.db=db;this.json=json; }
    @Transactional
    public ResponseEntity<?> execute(String key,String operation,Object request,int status,Supplier<?> action) {
        UUID uuid;
        try { uuid=UUID.fromString(key); if(!uuid.toString().equalsIgnoreCase(key)) throw new IllegalArgumentException(); }
        catch(Exception e) { throw ApiException.invalid("Idempotency-Key应为UUID"); }
        String hash=AppSettings.hash(operation+"\n"+canonical(json.valueToTree(request)));
        String lock=StudioContext.id()+":"+uuid;
        db.query("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",r->{},lock);
        var rows=db.queryForList("SELECT request_hash,http_status,response::text FROM crm.command_receipt WHERE studio_id=? AND command_key=?",StudioContext.id(),uuid);
        if(!rows.isEmpty()) {
            var row=rows.get(0);
            if(!hash.equals(row.get("request_hash"))) throw new ApiException(409,"IDEMPOTENCY_CONFLICT","本次提交键已用于不同内容，请重新提交");
            try { return ResponseEntity.status((Integer)row.get("http_status")).body(json.readTree((String)row.get("response"))); }
            catch(Exception e) { throw new IllegalStateException(e); }
        }
        Object result=action.get();
        try {
            db.update("INSERT INTO crm.command_receipt(studio_id,command_key,request_hash,http_status,response) VALUES (?,?,?,?,?::jsonb)",
                    StudioContext.id(),uuid,hash,status,json.writeValueAsString(result));
        } catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
        return ResponseEntity.status(status).body(result);
    }
    private String canonical(JsonNode n) {
        if(n.isObject()) {
            List<String> names=new ArrayList<>();n.fieldNames().forEachRemaining(names::add);Collections.sort(names);
            return "{"+String.join(",",names.stream().map(k->"\""+k+"\":"+canonical(n.get(k))).toList())+"}";
        }
        if(n.isArray()) { List<String> values=new ArrayList<>();n.forEach(v->values.add(canonical(v)));return "["+String.join(",",values)+"]"; }
        return n.toString();
    }
}
