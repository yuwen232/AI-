package com.shengyidazi.crm.ui;

import android.app.AlertDialog;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import java.time.*;

public class FollowLogDialog {
    private final MainActivity host;private JsonObject lead,plan;private final JsonObject restored;
    public FollowLogDialog(MainActivity host,JsonObject lead,JsonObject plan,JsonObject restored){this.host=host;this.lead=lead;this.plan=plan;this.restored=restored;}
    public void show(){
        if(lead==null){NativeUi.message(host,"请先关联客户");return;}
        LinearLayout form=NativeUi.column(host);
        TextView context=NativeUi.text(host,"客户："+ApiModels.text(lead,"displayName"),18,NativeUi.INK);form.addView(context);
        form.addView(NativeUi.text(host,"只记录实际发生的沟通。保存后追加历史，不覆盖之前的记录。",13,NativeUi.MUTED));
        EditText time=NativeUi.field(form,"实际沟通时间（带时区）",OffsetDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0).toString(),false);
        EditText result=NativeUi.field(form,"实际沟通记录（必填）","",true);
        NativeUi.addButton(form,"语音补充记录",false,()->host.speech.start(text->{
            result.setText(result.getText().toString()+(result.getText().length()==0?"":"\n")+text);
        }));
        Spinner status=NativeUi.select(form,"沟通后状态",ApiModels.STATUS_LABELS,ApiModels.index(ApiModels.STATUSES,ApiModels.text(lead,"status")));
        CheckBox needs=NativeUi.check(form,"需要二次跟进",ApiModels.bool(lead,"needsFollowUp"));EditText date=NativeUi.date(form,ApiModels.text(lead,"nextFollowUpDate"));
        date.setEnabled(needs.isChecked());needs.setOnCheckedChangeListener((v,checked)->{date.setEnabled(checked);if(!checked)date.setText("");});
        CheckBox link=NativeUi.check(form,"关联本次沟通草稿",plan!=null);link.setVisibility(plan==null?android.view.View.GONE:android.view.View.VISIBLE);
        if(restored!=null){
            time.setText(ApiModels.text(restored,"occurredAt"));result.setText(ApiModels.text(restored,"result"));
            status.setSelection(ApiModels.index(ApiModels.STATUSES,ApiModels.text(restored,"status")));needs.setChecked(ApiModels.bool(restored,"needsFollowUp"));
            date.setText(ApiModels.text(restored,"nextFollowUpDate"));
            link.setChecked(restored.has("planId") && plan!=null);
        }
        TextView error=NativeUi.text(host,"",13,NativeUi.WARM);form.addView(error);
        AlertDialog dialog=NativeUi.dialog(host,"保存跟进结果",form);
        CrmApi.Submission submission=new CrmApi.Submission();Button[] save={null};
        submission.restore(restored);
        java.util.function.Supplier<JsonObject> values=()->{
            JsonObject n=new JsonObject();n.addProperty("expectedVersion",ApiModels.version(lead));n.addProperty("occurredAt",time.getText().toString().trim());
            n.addProperty("result",result.getText().toString().trim());n.addProperty("status",ApiModels.STATUSES[status.getSelectedItemPosition()]);
            n.addProperty("needsFollowUp",needs.isChecked());n.add("nextFollowUpDate",needs.isChecked()?new JsonPrimitive(date.getText().toString()):JsonNull.INSTANCE);
            if(plan!=null && link.isChecked())n.addProperty("planId",ApiModels.text(plan,"id"));return n;
        };
        save[0]=NativeUi.button(host,"确认保存跟进",true,()->{
            JsonObject body=values.get();
            if(result.getText().toString().isBlank() || result.getText().length()>10000){NativeUi.error(error,"请填写实际沟通记录，最多10000字");return;}
            try{
                OffsetDateTime occurred=OffsetDateTime.parse(time.getText().toString().trim());
                if(occurred.isAfter(OffsetDateTime.now().plusMinutes(5)))throw new IllegalArgumentException();
            }catch(Exception e){NativeUi.error(error,"请输入实际沟通时间，如 2026-12-07T14:30:00+08:00");return;}
            if(needs.isChecked())try{LocalDate.parse(date.getText().toString());}catch(Exception e){NativeUi.error(error,"需要二次跟进时，请选择日期");return;}
            save[0].setEnabled(false);error.setText("正在保存…");
            host.api.request("POST","/leads/"+ApiModels.text(lead,"id")+"/follow-ups",body,submission.key(body),new CrmApi.Result(){
                public void success(JsonObject n){
                    if(!dialog.isShowing())return;
                    dialog.dismiss();NativeUi.message(host,"跟进已保存");host.navigate("leads",null);
                }
                public void failure(ApiError e){
                    if(!dialog.isShowing())return;save[0].setEnabled(true);host.error(e,error);
                    if(e.code.equals("VERSION_CONFLICT") && e.details.has("current")){
                        JsonObject latest=e.details.getAsJsonObject("current");
                        new AlertDialog.Builder(host).setTitle("客户信息已更新").setMessage(LeadDetailDialog.summary(latest)+"\n\n请核对本次跟进后状态及日期，再确认保存。")
                                .setPositiveButton("核对后继续",(d,w)->{lead=latest;plan=null;link.setChecked(false);submission.reset();error.setText("输入已保留，请核对安排后保存。");})
                                .setNegativeButton("保留输入",null).show();
                    }
                    if(e.code.equals("PLAN_STALE"))NativeUi.error(error,e.getMessage()+"。可取消「关联本次沟通草稿」后保存。");
                }
            });
        });
        NativeUi.gap(form,12);form.addView(save[0],new LinearLayout.LayoutParams(-1,-2));
        host.registerForm(dialog,()->{
            JsonObject n=new JsonObject();n.addProperty("type","log");n.add("lead",lead);
            if(plan!=null)n.add("plan",plan);
            JsonObject input=values.get();submission.save(input);n.add("values",input);return n;
        });
    }
}
