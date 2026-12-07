package com.shengyidazi.crm.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.session.StudioContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class BusinessEventRepository {
    private final JdbcTemplate db; private final ObjectMapper json;
    public BusinessEventRepository(JdbcTemplate db,ObjectMapper json) { this.db=db;this.json=json; }
    public void append(UUID contactId,long version,String type,Object payload) {
        // Serialize sequence allocation until COMMIT to keep consumers from skipping in-flight events.
        db.execute("SELECT pg_advisory_xact_lock(746829301)");
        db.update("INSERT INTO crm.business_event(event_id,studio_id,contact_id,type,version,payload) VALUES (?,?,?,?,?,?::jsonb)",
                UUID.randomUUID(),StudioContext.id(),contactId,type,version,encode(payload));
    }
    public String encode(Object value) {
        try { return json.writeValueAsString(value); } catch(Exception e) { throw new IllegalStateException(e); }
    }
    public Object decode(String value) {
        try { return json.readTree(value); } catch(Exception e) { throw new IllegalStateException(e); }
    }
    public Map<String,Object> list(long after,int limit) {
        Cursors.limit(limit);
        if(after<0) throw ApiException.invalid("事件游标不能为负");
        List<Map<String,Object>> items=db.query("SELECT * FROM crm.business_event WHERE studio_id=? AND sequence>? ORDER BY sequence LIMIT ?",(r,n)->{
            Map<String,Object> v=new LinkedHashMap<>();
            v.put("sequence",r.getLong("sequence"));v.put("eventId",r.getString("event_id"));v.put("studioId",r.getString("studio_id"));
            v.put("contactId",r.getString("contact_id"));v.put("type",r.getString("type"));v.put("occurredAt",r.getObject("occurred_at",java.time.OffsetDateTime.class));
            v.put("version",r.getLong("version"));v.put("payload",decode(r.getString("payload")));return v;
        },StudioContext.id(),after,limit);
        return Map.of("items",items,"nextSequence",items.isEmpty()?after:items.get(items.size()-1).get("sequence"));
    }
}
