package com.shengyidazi.crm.lead;

import com.fasterxml.jackson.databind.JsonNode;
import com.shengyidazi.crm.api.ApiException;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class LeadDtos {
    public static final Set<String> FIELDS=Set.of("displayName","service","status","source","budgetAmount","notes","needsFollowUp","nextFollowUpDate");
    public static final Set<String> SERVICES=Set.of("UNKNOWN","WEDDING_PLANNING","WEDDING_DRESS","WEDDING_PHOTOGRAPHY","WEDDING_MAKEUP");
    public static final Set<String> STATUSES=Set.of("PENDING_DISCUSSION","PENDING_REPLY","PENDING_DEAL","WON","CLOSED");
    public static final Set<String> SOURCES=Set.of("UNKNOWN","XIAOHONGSHU","DOUYIN","KUAISHOU","WECHAT_CHANNELS","REFERRAL","OTHER");
    public record Patch(Long expectedVersion, JsonNode changes) {}
    public record Lead(UUID id, UUID contactId, String displayName,String service,String status,String source,
                       String budgetAmount,String notes,boolean needsFollowUp,LocalDate nextFollowUpDate,
                       long version,OffsetDateTime createdAt,OffsetDateTime updatedAt) {}
    public record Values(String displayName,String service,String status,String source,BigDecimal budgetAmount,
                         String notes,boolean needsFollowUp,LocalDate nextFollowUpDate) {}
    public static Values validate(JsonNode n) {
        whitelist(n,FIELDS);
        String name=text(n,"displayName",32,true).trim();
        String service=choice(n,"service",SERVICES), status=choice(n,"status",STATUSES), source=choice(n,"source",SOURCES);
        String notes=text(n,"notes",10000,false);
        if (!n.has("needsFollowUp") || !n.get("needsFollowUp").isBoolean()) throw ApiException.invalid("需要跟进必须为布尔值");
        boolean needs=n.get("needsFollowUp").booleanValue();
        BigDecimal amount=null;
        if (n.hasNonNull("budgetAmount")) {
            JsonNode a=n.get("budgetAmount");
            if (!a.isTextual() || !a.asText().matches("\\d{1,12}(\\.\\d{1,2})?")) throw ApiException.invalid("报价应为非负金额，最多两位小数");
            amount=new BigDecimal(a.asText()).setScale(2);
        }
        LocalDate date=null;
        if (n.hasNonNull("nextFollowUpDate")) {
            if (!n.get("nextFollowUpDate").isTextual()) throw ApiException.invalid("跟进日期格式应为YYYY-MM-DD");
            try { date=LocalDate.parse(n.get("nextFollowUpDate").asText()); }
            catch (Exception e) { throw ApiException.invalid("跟进日期格式应为YYYY-MM-DD"); }
        }
        if (needs && date==null) throw ApiException.invalid("需要二次跟进时，请填写日期");
        if (!needs) date=null;
        return new Values(name,service,status,source,amount,notes,needs,date);
    }
    public static void whitelist(JsonNode n,Set<String> fields) {
        if (n==null || !n.isObject()) throw ApiException.invalid("应提交JSON对象");
        n.fieldNames().forEachRemaining(k -> { if(!fields.contains(k)) throw ApiException.invalid("不支持字段："+k); });
    }
    public static String text(JsonNode n,String key,int max,boolean required) {
        JsonNode v=n.get(key);
        if(v==null || !v.isTextual() || v.asText().codePointCount(0,v.asText().length())>max || (required && v.asText().isBlank()))
            throw ApiException.invalid(key+" 缺失或超出长度");
        return v.asText();
    }
    public static String choice(JsonNode n,String key,Set<String> values) {
        String value=text(n,key,60,true);
        if(!values.contains(value)) throw ApiException.invalid(key+" 选项不正确");
        return value;
    }
    public static void version(Long expected,Lead current) {
        if(expected==null || expected<1) throw ApiException.invalid("请提供有效expectedVersion");
        if(expected!=current.version()) throw new ApiException(409,"VERSION_CONFLICT","客户记录已更新，请核对后保存",
                Map.of("currentVersion",current.version(),"current",current));
    }
}
