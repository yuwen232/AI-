package com.shengyidazi.crm.session;

import com.shengyidazi.crm.config.AppSettings;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/v1")
public class SessionController {
    private final JdbcTemplate db; private final AppSettings settings;
    public SessionController(JdbcTemplate db, AppSettings settings) { this.db=db; this.settings=settings; }
    @GetMapping("/health") public Map<String,Object> health() {
        db.queryForObject("SELECT 1", Integer.class);
        return Map.of("status","UP");
    }
    @GetMapping("/session") public Map<String,Object> session() {
        return db.queryForObject("SELECT id,name,timezone FROM crm.studio WHERE id=?", (r,n) ->
                Map.of("studioId",r.getString("id"),"studioName",r.getString("name"),
                        "timezone",r.getString("timezone"),"aiConfigured", !settings.aiKey().isBlank(),
                        "imageConfigured", !settings.aiKey().isBlank() && settings.aiModel().equals("deepseek-flash"),
                        "speechConfigured", !settings.speechKey().isBlank()), StudioContext.id());
    }
}
