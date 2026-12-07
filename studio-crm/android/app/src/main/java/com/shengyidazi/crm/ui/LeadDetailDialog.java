package com.shengyidazi.crm.ui;

import android.app.AlertDialog;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;

public class LeadDetailDialog {
    private final MainActivity host;private final String id;private LinearLayout form,history;private AlertDialog dialog;
    private TextView error;private String cursor;
    public LeadDetailDialog(MainActivity host,String id){this.host=host;this.id=id;}
    public void show(){
        form=NativeUi.column(host);error=NativeUi.text(host,"正在读取…",14,NativeUi.MUTED);form.addView(error);
        dialog=NativeUi.dialog(host,"客户详情",form);
        host.api.request("GET","/leads/"+id,null,null,new CrmApi.Result(){
            public void success(JsonObject lead){
                if(!dialog.isShowing())return;error.setText("");form.addView(NativeUi.text(host,summary(lead),16,NativeUi.INK));
                NativeUi.addButton(form,"修改客户",false,()->{dialog.dismiss();new LeadEditDialog(host,lead,null,null).show();});
                NativeUi.addButton(form,"语音 / 图片补充",false,()->{dialog.dismiss();host.inputOptions(lead);});
                if(ApiModels.open(lead))NativeUi.addButton(form,"带入跟进",true,()->{dialog.dismiss();host.navigate("follow",id);});
                NativeUi.addButton(form,"记录实际跟进",false,()->{dialog.dismiss();new FollowLogDialog(host,lead,null,null).show();});
                NativeUi.gap(form,20);form.addView(NativeUi.text(host,"跟进历史",18,NativeUi.INK));
                history=NativeUi.column(host);form.addView(history);loadLogs();
            }
            public void failure(ApiError e){if(dialog.isShowing())host.error(e,error);}
        });
    }
    private void loadLogs(){
        host.api.request("GET","/leads/"+id+"/follow-ups?limit=20"+(cursor==null?"":"&cursor="+CrmApi.query(cursor)),null,null,new CrmApi.Result(){
            public void success(JsonObject page){
                if(!dialog.isShowing())return;
                if(history.getChildCount()>0 && history.getChildAt(history.getChildCount()-1) instanceof Button)history.removeViewAt(history.getChildCount()-1);
                JsonArray logs=page.getAsJsonArray("items");
                if(logs.isEmpty() && history.getChildCount()==0)history.addView(NativeUi.text(host,"还没有实际跟进记录",14,NativeUi.MUTED));
                for(JsonElement value:logs){
                    JsonObject log=value.getAsJsonObject();LinearLayout card=NativeUi.card(history);
                    card.addView(NativeUi.text(host,ApiModels.text(log,"occurredAt"),12,NativeUi.MUTED));
                    NativeUi.gap(card,6);card.addView(NativeUi.text(host,ApiModels.text(log,"result"),15,NativeUi.INK));
                    card.addView(NativeUi.text(host,ApiModels.label(ApiModels.STATUSES,ApiModels.STATUS_LABELS,ApiModels.text(log,"status"))+
                            (ApiModels.bool(log,"needsFollowUp")?" · 下次 "+ApiModels.text(log,"nextFollowUpDate"):" · 无下次安排"),12,NativeUi.OLIVE));
                }
                cursor=ApiModels.text(page,"nextCursor");if(cursor.isEmpty())cursor=null;
                if(cursor!=null)NativeUi.addButton(history,"更多跟进历史",false,()->loadLogs());
            }
            public void failure(ApiError e){if(dialog.isShowing()){host.error(e,error);NativeUi.addButton(history,"重试读取历史",false,()->loadLogs());}}
        });
    }
    public static String summary(JsonObject lead){
        String amount=ApiModels.text(lead,"budgetAmount");
        return ApiModels.text(lead,"displayName")+"\n"+
                ApiModels.label(ApiModels.SERVICES,ApiModels.SERVICE_LABELS,ApiModels.text(lead,"service"))+" · "+
                ApiModels.label(ApiModels.STATUSES,ApiModels.STATUS_LABELS,ApiModels.text(lead,"status"))+"\n来源："+ApiModels.label(ApiModels.SOURCES,ApiModels.SOURCE_LABELS,ApiModels.text(lead,"source"))+
                "\n可接受报价："+(amount.isBlank()?"待确认":"¥ "+amount)+
                "\n下次跟进："+(ApiModels.bool(lead,"needsFollowUp")?ApiModels.text(lead,"nextFollowUpDate"):"未安排")+
                "\n\n备注\n"+(ApiModels.text(lead,"notes").isBlank()?"暂无备注":ApiModels.text(lead,"notes"));
    }
}
