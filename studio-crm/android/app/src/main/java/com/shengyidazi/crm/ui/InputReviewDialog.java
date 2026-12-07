package com.shengyidazi.crm.ui;

import android.app.AlertDialog;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import java.time.OffsetDateTime;

public class InputReviewDialog {
    private final MainActivity host;private JsonObject lead;private final String text,type;
    private final JsonObject imageAnalysis;
    public InputReviewDialog(MainActivity host,JsonObject lead,String text,String type){this(host,lead,text,type,null);}
    public InputReviewDialog(MainActivity host,JsonObject lead,String text,String type,JsonObject imageAnalysis){this.host=host;this.lead=lead;this.text=text;this.type=type;this.imageAnalysis=imageAnalysis;}
    public void show(){
        LinearLayout form=NativeUi.column(host);
        form.addView(NativeUi.text(host,"先修订识别原文。只有你确认保存后才会修改客户。",14,NativeUi.MUTED));
        if(imageAnalysis!=null) {
            StringBuilder observations=new StringBuilder("画面描述（不会自动填入客户资料）\n");
            if(imageAnalysis.has("observations"))for(JsonElement n:imageAnalysis.getAsJsonArray("observations"))observations.append("• ").append(n.getAsString()).append("\n");
            if(imageAnalysis.has("warnings"))for(JsonElement n:imageAnalysis.getAsJsonArray("warnings"))observations.append("待核对：").append(n.getAsString()).append("\n");
            form.addView(NativeUi.text(host,observations.toString(),14,NativeUi.MUTED));
        }
        EditText raw=NativeUi.field(form,"识别原文",text,true);
        TextView error=NativeUi.text(host,"",13,NativeUi.WARM);form.addView(error);
        AlertDialog dialog=NativeUi.dialog(host,"核对原文",form);
        final Button[] extract={null};
        extract[0]=NativeUi.button(host,"提取客户字段",true,()->{
            String source=raw.getText().toString().trim();
            if(source.isBlank()){NativeUi.error(error,"请填写原文");return;}
            if(!ApiModels.bool(host.session,"aiConfigured")){NativeUi.error(error,"AI尚未配置，可带原文手动核对填写。");return;}
            JsonObject body=new JsonObject();body.addProperty("text",source);body.addProperty("inputType",type);body.addProperty("occurredAt",OffsetDateTime.now().toString());
            if(lead!=null){body.addProperty("leadId",ApiModels.text(lead,"id"));body.addProperty("expectedVersion",ApiModels.version(lead));}
            extract[0].setEnabled(false);error.setText("正在提取，原文会保留…");
            host.api.request("POST","/leads/drafts",body,null,new CrmApi.Result(){
                public void success(JsonObject value){
                    if(!dialog.isShowing())return;extract[0].setEnabled(true);
                    if(!source.equals(raw.getText().toString().trim())){error.setText("原文已变化，请重新提取。");return;}
                    dialog.dismiss();new LeadEditDialog(host,lead,value,null).show();
                }
                public void failure(ApiError e){
                    if(!dialog.isShowing())return;extract[0].setEnabled(true);host.error(e,error);
                    if(e.code.equals("VERSION_CONFLICT") && e.details.has("current")){
                        JsonObject current=e.details.getAsJsonObject("current");
                        new AlertDialog.Builder(host).setTitle("请核对最新客户信息").setMessage(LeadDetailDialog.summary(current))
                                .setPositiveButton("核对后继续提取",(d,w)->{lead=current;error.setText("原文已保留，客户引用已更新。");})
                                .setNegativeButton("保留原文",null).show();
                    }
                }
            });
        });
        NativeUi.gap(form,12);form.addView(extract[0],new LinearLayout.LayoutParams(-1,-2));
        NativeUi.addButton(form,"带原文手动核对",false,()->{
            JsonObject candidate=new JsonObject(),changes=new JsonObject();
            changes.addProperty("notes",raw.getText().toString());candidate.add("changes",changes);
            dialog.dismiss();new LeadEditDialog(host,lead,candidate,null).show();
        });
        host.registerForm(dialog,()->{
            JsonObject n=new JsonObject();n.addProperty("type","input");n.addProperty("text",raw.getText().toString());n.addProperty("inputType",type);
            if(imageAnalysis!=null)n.add("imageAnalysis",imageAnalysis);
            if(lead!=null)n.add("lead",lead);return n;
        });
    }
}
