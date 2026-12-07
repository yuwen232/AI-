package com.shengyidazi.crm.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import java.util.*;
import java.nio.charset.StandardCharsets;

@Component
public class Cursors {
    private final ObjectMapper json;
    public Cursors(ObjectMapper json) { this.json=json; }
    public String encode(String scope,String value,UUID id) {
        try { return Base64.getUrlEncoder().withoutPadding().encodeToString(json.writeValueAsBytes(Map.of("s",scope,"v",value,"id",id.toString()))); }
        catch(Exception e) { throw new IllegalStateException(e); }
    }
    public record Cursor(String value,UUID id) {}
    public Cursor decode(String cursor,String scope) {
        if(cursor==null || cursor.isBlank()) return null;
        try {
            if(cursor.length()>2048) throw new IllegalArgumentException();
            var n=json.readTree(new String(Base64.getUrlDecoder().decode(cursor),StandardCharsets.UTF_8));
            if(!scope.equals(n.path("s").asText()) || !n.path("v").isTextual()) throw new IllegalArgumentException();
            return new Cursor(n.get("v").asText(),UUID.fromString(n.path("id").asText()));
        } catch(Exception e) { throw ApiException.invalid("分页游标无效，请刷新列表"); }
    }
    public static int limit(int limit) {
        if(limit<1 || limit>100) throw ApiException.invalid("limit范围为1至100");
        return limit;
    }
}
