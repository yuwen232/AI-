package com.shengyidazi.crm.lead;

import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.session.StudioContext;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.*;
import java.util.*;
import static com.shengyidazi.crm.lead.LeadDtos.*;

@Repository
public class LeadRepository {
    private final JdbcTemplate db; private final Cursors cursors;
    public LeadRepository(JdbcTemplate db,Cursors cursors) { this.db=db; this.cursors=cursors; }
    private final RowMapper<Lead> mapper=(r,n)->new Lead(r.getObject("id",UUID.class),r.getObject("id",UUID.class),
            r.getString("display_name"),r.getString("service"),r.getString("status"),r.getString("source"),
            r.getBigDecimal("budget_amount")==null?null:r.getBigDecimal("budget_amount").toPlainString(),
            r.getString("notes"),r.getBoolean("needs_follow_up"),r.getObject("next_follow_up_date",LocalDate.class),
            r.getLong("version"),r.getObject("created_at",OffsetDateTime.class),r.getObject("updated_at",OffsetDateTime.class));
    public Lead get(UUID id,boolean lock) {
        List<Lead> leads=db.query("SELECT * FROM crm.contact WHERE studio_id=? AND id=?"+(lock?" FOR UPDATE":""),mapper,StudioContext.id(),id);
        if(leads.isEmpty()) throw ApiException.notFound();
        return leads.get(0);
    }
    public Lead create(Values v) {
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO crm.contact(id,studio_id,display_name,service,status,source,budget_amount,notes,needs_follow_up,next_follow_up_date) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id,StudioContext.id(),v.displayName(),v.service(),v.status(),v.source(),v.budgetAmount(),v.notes(),v.needsFollowUp(),v.nextFollowUpDate());
        return get(id,false);
    }
    public Lead update(UUID id,Values v) {
        db.update("UPDATE crm.contact SET display_name=?,service=?,status=?,source=?,budget_amount=?,notes=?,needs_follow_up=?,next_follow_up_date=?,version=version+1,updated_at=clock_timestamp() WHERE studio_id=? AND id=?",
                v.displayName(),v.service(),v.status(),v.source(),v.budgetAmount(),v.notes(),v.needsFollowUp(),v.nextFollowUpDate(),StudioContext.id(),id);
        return get(id,false);
    }
    public Map<String,Object> list(String filter,String q,String cursor,int limit) {
        Cursors.limit(limit);
        if(q.length()>100) throw ApiException.invalid("搜索最多100字");
        boolean scheduled=Set.of("NEEDS_FOLLOW_UP","DUE").contains(filter);
        if(!scheduled && !filter.equals("ALL") && !STATUSES.contains(filter)) throw ApiException.invalid("筛选项不正确");
        String where=" studio_id=?";
        List<Object> args=new ArrayList<>(List.of(StudioContext.id()));
        if(scheduled) {
            where+=" AND needs_follow_up AND status NOT IN ('WON','CLOSED')";
            if(filter.equals("DUE")) { where+=" AND next_follow_up_date<=?"; args.add(LocalDate.now(ZoneId.of("Asia/Shanghai"))); }
        } else if(!filter.equals("ALL")) { where+=" AND status=?"; args.add(filter); }
        if(!q.isBlank()) { where+=" AND (display_name ILIKE ? ESCAPE '\\' OR notes ILIKE ? ESCAPE '\\')"; String pattern="%"+q.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"; args.add(pattern); args.add(pattern); }
        long total=db.queryForObject("SELECT count(*) FROM crm.contact WHERE"+where,Long.class,args.toArray());
        long due=db.queryForObject("SELECT count(*) FROM crm.contact WHERE studio_id=? AND needs_follow_up AND status NOT IN ('WON','CLOSED') AND next_follow_up_date<=?",Long.class,
                StudioContext.id(),LocalDate.now(ZoneId.of("Asia/Shanghai")));
        String scope="leads:"+filter+":"+q;
        var c=cursors.decode(cursor,scope);
        String key=scheduled?"next_follow_up_date":"updated_at";
        if(c!=null) {
            try { args.add(scheduled?LocalDate.parse(c.value()):OffsetDateTime.parse(c.value())); }
            catch(Exception e) { throw ApiException.invalid("分页游标时间不正确"); }
            args.add(c.id());
            where+=" AND ("+key+",id) "+(scheduled?">":"<")+" (?,?)";
        }
        args.add(limit+1);
        List<Lead> items=new ArrayList<>(db.query("SELECT * FROM crm.contact WHERE"+where+" ORDER BY "+key+(scheduled?" ASC,id ASC":" DESC,id DESC")+" LIMIT ?",mapper,args.toArray()));
        String next=null;
        if(items.size()>limit) {
            items.remove(limit); Lead last=items.get(items.size()-1);
            next=cursors.encode(scope,scheduled?last.nextFollowUpDate().toString():last.updatedAt().toString(),last.id());
        }
        Map<String,Object> page=new LinkedHashMap<>();page.put("items",items);page.put("nextCursor",next);page.put("total",total);page.put("dueCount",due);
        return page;
    }
}
