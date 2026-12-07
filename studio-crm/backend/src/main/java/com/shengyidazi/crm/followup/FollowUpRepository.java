package com.shengyidazi.crm.followup;

import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.session.StudioContext;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
import static com.shengyidazi.crm.followup.FollowUpDtos.*;

@Repository
public class FollowUpRepository {
    private final JdbcTemplate db; private final Cursors cursors;
    public FollowUpRepository(JdbcTemplate db,Cursors cursors) { this.db=db;this.cursors=cursors; }
    private final RowMapper<Log> mapper=(r,n)->new Log(r.getObject("id",UUID.class),r.getObject("contact_id",UUID.class),
            r.getObject("occurred_at",OffsetDateTime.class),r.getString("result"),r.getString("status"),r.getBoolean("needs_follow_up"),
            r.getObject("next_follow_up_date",LocalDate.class),r.getObject("plan_id",UUID.class),r.getObject("confirmed_at",OffsetDateTime.class));
    public Log append(UUID id,RecordInput input) {
        UUID logId=UUID.randomUUID();
        db.update("INSERT INTO crm.follow_up_log(id,studio_id,contact_id,occurred_at,result,status,needs_follow_up,next_follow_up_date,plan_id) VALUES (?,?,?,?,?,?,?,?,?)",
                logId,StudioContext.id(),id,input.occurredAt(),input.result().trim(),input.status(),input.needsFollowUp(),
                input.needsFollowUp()?input.nextFollowUpDate():null,input.planId());
        return db.queryForObject("SELECT * FROM crm.follow_up_log WHERE studio_id=? AND id=?",mapper,StudioContext.id(),logId);
    }
    public Map<String,Object> list(UUID id,String cursor,int limit) {
        Cursors.limit(limit);String scope="logs:"+id;
        String where="studio_id=? AND contact_id=?";
        List<Object> args=new ArrayList<>(List.of(StudioContext.id(),id));
        long total=db.queryForObject("SELECT count(*) FROM crm.follow_up_log WHERE "+where,Long.class,args.toArray());
        var c=cursors.decode(cursor,scope);
        if(c!=null) {
            where+=" AND (occurred_at,id)<(?,?)";
            try { args.add(OffsetDateTime.parse(c.value())); } catch(Exception e) { throw ApiException.invalid("游标时间无效"); }
            args.add(c.id());
        }
        args.add(limit+1);
        List<Log> items=new ArrayList<>(db.query("SELECT * FROM crm.follow_up_log WHERE "+where+" ORDER BY occurred_at DESC,id DESC LIMIT ?",mapper,args.toArray()));
        String next=null;
        if(items.size()>limit) { items.remove(limit);Log last=items.get(items.size()-1);next=cursors.encode(scope,last.occurredAt().toString(),last.id()); }
        Map<String,Object> page=new LinkedHashMap<>();page.put("items",items);page.put("total",total);page.put("nextCursor",next);return page;
    }
}
