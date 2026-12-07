package com.shengyidazi.crm.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shengyidazi.crm.session.StudioContext;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.transaction.support.TransactionTemplate;
import com.shengyidazi.crm.resilience.RequestProtectionFilter;
import com.shengyidazi.crm.api.ApiException;
import java.io.IOException;
import java.util.*;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE+20)
public class AuthenticationFilter extends OncePerRequestFilter {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final RequestProtectionFilter protection;
    public AuthenticationFilter(JdbcTemplate db, ObjectMapper json,RequestProtectionFilter protection) { this.db=db; this.json=json;this.protection=protection; }
    @Bean ApplicationRunner bootstrap(AppSettings settings,TransactionTemplate tx) {
        return args -> {
            tx.executeWithoutResult(status->{
            db.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,"studio-bootstrap:"+settings.studioId());
            db.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,"studio-token:"+AppSettings.hash(settings.token()));
            var existing=db.queryForList("SELECT studio_id FROM crm.studio_access WHERE token_hash=?",AppSettings.hash(settings.token()));
            if(!existing.isEmpty() && !settings.studioId().equals(existing.get(0).get("studio_id")))
                throw new IllegalStateException("访问令牌已属于其他工作室，请生成新的令牌");
            db.update("INSERT INTO crm.studio(id,name) VALUES (?,?) ON CONFLICT(id) DO UPDATE SET name=EXCLUDED.name",
                    settings.studioId(), settings.studioName());
            // Rotate this standalone studio's token without leaving the former token active.
            db.update("UPDATE crm.studio_access SET enabled=false WHERE studio_id=?", settings.studioId());
            db.update("INSERT INTO crm.studio_access(token_hash,studio_id) VALUES (?,?) ON CONFLICT(token_hash) DO UPDATE SET enabled=true",
                    AppSettings.hash(settings.token()), settings.studioId());
            });
        };
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith("/v1/") || request.getRequestURI().equals("/v1/health")) {
            chain.doFilter(request,response); return;
        }
        try {
            String header = request.getHeader("Authorization");
            List<UUID> ids = header != null && header.startsWith("Bearer ") && header.length() <= 512
                    ? db.query("SELECT studio_id FROM crm.studio_access WHERE token_hash=? AND enabled",
                    (r,n) -> r.getObject(1,UUID.class), AppSettings.hash(header.substring(7))) : List.of();
            if (ids.isEmpty()) { error(response,request,401,"UNAUTHORIZED","工作室令牌缺失或失效，请重新连接"); return; }
            protection.admitStudio(ids.get(0));
            StudioContext.set(ids.get(0));
            chain.doFilter(request,response);
        } catch(ApiException e) {
            RequestProtectionFilter.writeError(json,request,response,e);
        } catch (org.springframework.dao.DataAccessException e) {
            error(response,request,503,"DATABASE_UNAVAILABLE","数据库暂不可用，请稍后重试");
        } finally { StudioContext.clear(); }
    }
    private void error(HttpServletResponse r,HttpServletRequest q,int status,String code,String message) throws IOException {
        r.setStatus(status); r.setContentType("application/json;charset=UTF-8");
        json.writeValue(r.getOutputStream(), Map.of("code",code,"message",message,"details",Map.of(),"requestId",q.getAttribute("requestId")));
    }
}
