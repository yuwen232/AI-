package com.shengyidazi.crm.api;

import com.google.gson.*;
import java.util.*;

public final class ApiModels {
    public static final String[] SERVICES={"UNKNOWN","WEDDING_PLANNING","WEDDING_DRESS","WEDDING_PHOTOGRAPHY","WEDDING_MAKEUP"};
    public static final String[] SERVICE_LABELS={"待确认","婚礼策划","婚纱","婚礼摄影","婚礼妆容"};
    public static final String[] STATUSES={"PENDING_DISCUSSION","PENDING_REPLY","PENDING_DEAL","WON","CLOSED"};
    public static final String[] STATUS_LABELS={"待详谈","待回复","待成交","已成交","已关闭"};
    public static final String[] SOURCES={"UNKNOWN","XIAOHONGSHU","DOUYIN","KUAISHOU","WECHAT_CHANNELS","REFERRAL","OTHER"};
    public static final String[] SOURCE_LABELS={"未知","小红书","抖音","快手","视频号","转介绍","其他"};
    public static final String[] STYLES={"EMPATHETIC","CONSULTATIVE","DIRECT","CUSTOM"};
    public static final String[] STYLE_LABELS={"温柔共情","专业顾问","干脆高效","自定义"};
    public static String text(JsonObject n,String key) {
        return n!=null && n.has(key) && !n.get(key).isJsonNull()?n.get(key).getAsString():"";
    }
    public static boolean bool(JsonObject n,String key) { return n!=null && n.has(key) && !n.get(key).isJsonNull() && n.get(key).getAsBoolean(); }
    public static long version(JsonObject n) { return n.get("version").getAsLong(); }
    public static int index(String[] values,String key) {
        for(int i=0;i<values.length;i++) if(values[i].equals(key)) return i;
        return 0;
    }
    public static String label(String[] values,String[] labels,String key) { return labels[index(values,key)]; }
    public static boolean open(JsonObject n) { return !Set.of("WON","CLOSED").contains(text(n,"status")); }
    public static String joined(JsonObject n,String key) {
        if(n==null || !n.has(key) || !n.get(key).isJsonArray()) return "";
        List<String> values=new ArrayList<>();n.getAsJsonArray(key).forEach(v->values.add("· "+v.getAsString()));
        return String.join("\n",values);
    }
}
