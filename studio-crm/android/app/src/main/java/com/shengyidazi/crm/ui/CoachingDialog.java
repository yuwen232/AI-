package com.shengyidazi.crm.ui;

import android.app.AlertDialog;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;

public class CoachingDialog {
    private final MainActivity host;private final JsonObject plan,restored;
    public CoachingDialog(MainActivity host,JsonObject plan){this(host,plan,null);}
    public CoachingDialog(MainActivity host,JsonObject plan,JsonObject restored){this.host=host;this.plan=plan;this.restored=restored;}
    public void show(){
        LinearLayout form=NativeUi.column(host);
        form.addView(NativeUi.text(host,"练习回应，不计为实际跟进，也不会对外发送。",13,NativeUi.MUTED));
        EditText topic=NativeUi.field(form,"陪练话题（必填）",ApiModels.text(restored,"topic"),false);
        EditText text=NativeUi.field(form,"我的回应 / 补充背景",ApiModels.text(restored,"userText"),true);
        TextView answer=NativeUi.text(host,ApiModels.text(restored,"answer"),15,NativeUi.INK),error=NativeUi.text(host,"",13,NativeUi.WARM);
        form.addView(error);NativeUi.gap(form,12);form.addView(answer);
        AlertDialog dialog=NativeUi.dialog(host,"异议陪练",form);Button[] ask={null};
        ask[0]=NativeUi.button(host,"请帮我练习回应",true,()->{
            if(topic.getText().toString().isBlank()){NativeUi.error(error,"请填写陪练话题");return;}
            JsonObject body=new JsonObject();body.addProperty("topic",topic.getText().toString().trim());body.addProperty("userText",text.getText().toString());
            String submitted=body.toString();ask[0].setEnabled(false);error.setText("正在生成陪练回应…");
            host.api.request("POST","/follow-up/plans/"+ApiModels.text(plan,"id")+"/coaching",body,null,new CrmApi.Result(){
                public void success(JsonObject n){
                    if(!dialog.isShowing())return;ask[0].setEnabled(true);
                    JsonObject current=new JsonObject();current.addProperty("topic",topic.getText().toString().trim());current.addProperty("userText",text.getText().toString());
                    if(!current.toString().equals(submitted)){error.setText("输入已变化，请重新提交。");return;}
                    error.setText("");answer.setText(ApiModels.text(n,"response")+"\n\n"+ApiModels.joined(n,"questions")+"\n"+ApiModels.joined(n,"warnings"));
                }
                public void failure(ApiError e){if(dialog.isShowing()){ask[0].setEnabled(true);host.error(e,error);}}
            });
        });NativeUi.gap(form,12);form.addView(ask[0],new LinearLayout.LayoutParams(-1,-2));
        host.registerForm(dialog,()->{
            JsonObject n=new JsonObject();n.addProperty("type","coaching");n.add("plan",plan);
            n.addProperty("topic",topic.getText().toString());n.addProperty("userText",text.getText().toString());n.addProperty("answer",answer.getText().toString());return n;
        });
    }
}
