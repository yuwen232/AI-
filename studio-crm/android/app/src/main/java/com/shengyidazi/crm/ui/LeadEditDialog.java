package com.shengyidazi.crm.ui;

import android.app.AlertDialog;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import java.util.*;

public class LeadEditDialog {
    private final MainActivity host;private JsonObject original;private final JsonObject candidate,restored;
    public LeadEditDialog(MainActivity host,JsonObject original,JsonObject candidate,JsonObject restored){
        this.host=host;this.original=original;this.candidate=candidate;this.restored=restored;
    }
    public void show(){
        LinearLayout form=NativeUi.column(host);
        form.addView(NativeUi.text(host,"核对后保存到工作室。报价未知可以留空。",14,NativeUi.MUTED));
        JsonObject initial=original==null?new JsonObject():original.deepCopy();
        if(candidate!=null) {
            form.addView(NativeUi.text(host,"以下为识别候选，请逐项核对。",14,NativeUi.WARM));
            if(candidate.has("changes"))for(var e:candidate.getAsJsonObject("changes").entrySet())initial.add(e.getKey(),e.getValue());
            form.addView(NativeUi.text(host,evidence(candidate),12,NativeUi.MUTED));
        }
        if(restored!=null)initial=restored;
        LeadFields fields=new LeadFields(form,initial);
        TextView error=NativeUi.text(host,"",13,NativeUi.WARM);NativeUi.gap(form,10);form.addView(error);
        AlertDialog dialog=NativeUi.dialog(host,original==null?"录入线索 · 核对":"修改线索 · 核对",form);
        CrmApi.Submission submission=new CrmApi.Submission();
        submission.restore(restored);
        final Button[] save={null};
        save[0]=NativeUi.button(host,"确认保存",true,()->{
            String invalid=fields.validate();if(invalid!=null){NativeUi.error(error,invalid);return;}
            JsonObject values=fields.values(),body;
            String path="/leads",method="POST";
            if(original!=null){
                JsonObject changes=diff(original,values);
                if(changes.size()==0){NativeUi.message(host,"没有需要修改的字段");dialog.dismiss();return;}
                body=new JsonObject();body.addProperty("expectedVersion",ApiModels.version(original));body.add("changes",changes);
                path+="/"+ApiModels.text(original,"id");method="PATCH";
            } else body=values;
            save[0].setEnabled(false);error.setText("正在保存…");
            JsonObject submitted=body;
            host.api.request(method,path,body,submission.key(body),new CrmApi.Result(){
                public void success(JsonObject n){
                    if(!dialog.isShowing())return;
                    NativeUi.message(host,"线索已保存");dialog.dismiss();host.refresh();
                }
                public void failure(ApiError e){
                    if(!dialog.isShowing())return;
                    save[0].setEnabled(true);host.error(e,error);
                    if(e.code.equals("VERSION_CONFLICT") && e.details.has("current")){
                        JsonObject current=e.details.getAsJsonObject("current");
                        new AlertDialog.Builder(host).setTitle("客户已有更新，请核对")
                                .setMessage(LeadDetailDialog.summary(current)+"\n\n继续后会保留你明确修改的字段，其他字段使用最新记录。")
                                .setPositiveButton("核对后继续编辑",(d,w)->{
                                    JsonObject merged=current.deepCopy();
                                    submitted.getAsJsonObject("changes").entrySet().forEach(edit->merged.add(edit.getKey(),edit.getValue()));
                                    original=current;fields.apply(merged);submission.reset();error.setText("已载入最新记录，请再核对后保存。");
                                }).setNegativeButton("保留输入",null).show();
                    }
                }
            });
        });
        NativeUi.gap(form,12);form.addView(save[0],new LinearLayout.LayoutParams(-1,-2));
        host.registerForm(dialog,()->{
            JsonObject draft=new JsonObject();draft.addProperty("type","lead");if(original!=null)draft.add("lead",original);
            JsonObject values=fields.values();submission.save(values);draft.add("values",values);return draft;
        });
    }
    private static JsonObject diff(JsonObject before,JsonObject after){
        JsonObject result=new JsonObject();
        after.entrySet().forEach(e->{
            JsonElement old=before.has(e.getKey())?before.get(e.getKey()):JsonNull.INSTANCE;
            boolean same=Objects.equals(old,e.getValue());
            if(e.getKey().equals("budgetAmount") && !old.isJsonNull() && !e.getValue().isJsonNull()){
                try{same=new java.math.BigDecimal(old.getAsString()).compareTo(new java.math.BigDecimal(e.getValue().getAsString()))==0;}catch(Exception ignored){}
            }
            if(!same)result.add(e.getKey(),e.getValue());
        });return result;
    }
    private String evidence(JsonObject n){
        List<String> lines=new ArrayList<>();
        if(n.has("evidence"))n.getAsJsonArray("evidence").forEach(e->lines.add("原文："+ApiModels.text(e.getAsJsonObject(),"quote")));
        if(n.has("questions"))n.getAsJsonArray("questions").forEach(e->lines.add("待核对："+e.getAsString()));
        return String.join("\n",lines);
    }
}
