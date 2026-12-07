package com.shengyidazi.crm.ui;

import android.app.AlertDialog;
import android.text.*;
import android.view.View;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import java.util.*;

public class FollowScreen {
    private final MainActivity host;private final LinearLayout root;private final String initialId;private final int generation;
    private JsonObject lead,plan;private TextView selected,error;private EditText brief,custom;
    private Spinner style;private LinearLayout output,customGroup;private Button generate;private boolean restoring;
    private int selectedStyle;
    public FollowScreen(MainActivity host,LinearLayout root,String id){this.host=host;this.root=root;initialId=id;generation=host.generation;}
    public void show(){
        NativeUi.gap(root,14);root.addView(NativeUi.title(host,"下一句话，更有分寸。"));
        NativeUi.gap(root,8);root.addView(NativeUi.text(host,"跟进线索 · 先核对，再沟通",13,NativeUi.MUTED));
        LinearLayout context=NativeUi.card(root);selected=NativeUi.text(host,"暂未关联客户",16,NativeUi.INK);context.addView(selected);
        NativeUi.addButton(context,"选择已有客户",false,()->chooseLead());
        NativeUi.addButton(context,"只填写简况",false,()->{lead=null;selected.setText("暂未关联客户");clearPlan();});
        brief=NativeUi.field(root,"已核对的客户简况","",true);
        NativeUi.addButton(root,"语音补充简况",false,()->host.speech.start(text->{
            if(host.generation==generation)brief.setText(brief.getText().toString()+(brief.getText().length()==0?"":"\n")+text);
        }));
        style=NativeUi.select(root,"沟通风格",ApiModels.STYLE_LABELS,0);
        customGroup=NativeUi.column(host);root.addView(customGroup);
        custom=NativeUi.field(customGroup,"自定义风格（最多60字）","",false);customGroup.setVisibility(View.GONE);
        style.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){
                if(i!=style.getSelectedItemPosition())return;
                customGroup.setVisibility(i==3?View.VISIBLE:View.GONE);
                if(i!=selectedStyle && !restoring)clearPlan();selectedStyle=i;
            }
            public void onNothingSelected(AdapterView<?> p){}
        });
        error=NativeUi.text(host,ApiModels.bool(host.session,"aiConfigured")?"":"AI尚未配置，仍可直接记录实际跟进。",13,NativeUi.WARM);
        NativeUi.gap(root,12);root.addView(error);
        generate=NativeUi.button(host,"生成沟通草稿",true,()->generate());
        NativeUi.gap(root,10);root.addView(generate,new LinearLayout.LayoutParams(-1,-2));
        NativeUi.addButton(root,"直接记录实际跟进",false,()->record());
        output=NativeUi.column(host);root.addView(output);
        TextWatcher watcher=new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(!restoring)clearPlan();}
            public void afterTextChanged(Editable e){}
        };brief.addTextChangedListener(watcher);custom.addTextChangedListener(watcher);
        if(initialId!=null)loadLead(initialId,true);
    }
    private void loadLead(String id,boolean fill){
        host.api.request("GET","/leads/"+id,null,null,new CrmApi.Result(){
            public void success(JsonObject value){
                if(host.generation!=generation)return;
                if(!ApiModels.open(value)){NativeUi.error(error,"该客户已成交或关闭，可以在详情查看历史");return;}
                lead=value;selected.setText(ApiModels.text(value,"displayName")+" · "+ApiModels.label(ApiModels.STATUSES,ApiModels.STATUS_LABELS,ApiModels.text(value,"status")));
                if(fill)brief.setText(LeadDetailDialog.summary(value));clearPlan();
            }
            public void failure(ApiError e){if(host.generation==generation)host.error(e,error);}
        });
    }
    private void chooseLead(){
        LinearLayout form=NativeUi.column(host);TextView status=NativeUi.text(host,"选择客户后核对简况。",14,NativeUi.MUTED);form.addView(status);
        EditText q=NativeUi.field(form,"搜索已有客户","",false);LinearLayout choices=NativeUi.column(host);
        AlertDialog dialog=NativeUi.dialog(host,"关联已有客户",form);
        final String[] cursor={null};final int[] request={0};
        Runnable[] query={null};Runnable[] more={null};
        java.util.function.Consumer<Boolean> load=reset->{
            if(reset){choices.removeAllViews();cursor[0]=null;request[0]++;}
            int requestId=request[0];
            host.api.request("GET","/leads?limit=20&q="+CrmApi.query(q.getText().toString())+(cursor[0]==null?"":"&cursor="+CrmApi.query(cursor[0])),null,null,new CrmApi.Result(){
                public void success(JsonObject page){
                    if(!dialog.isShowing() || requestId!=request[0])return;
                    if(!reset && choices.getChildCount()>0)choices.removeViewAt(choices.getChildCount()-1);
                    int added=0;
                    for(JsonElement n:page.getAsJsonArray("items")){
                        JsonObject item=n.getAsJsonObject();if(!ApiModels.open(item))continue;added++;
                        NativeUi.addButton(choices,ApiModels.text(item,"displayName"),false,()->{dialog.dismiss();loadLead(ApiModels.text(item,"id"),true);});
                    }
                    cursor[0]=ApiModels.text(page,"nextCursor");if(cursor[0].isBlank())cursor[0]=null;
                    if(cursor[0]!=null)NativeUi.addButton(choices,"更多客户",false,more[0]);
                    if(reset && added==0 && cursor[0]==null)status.setText("没有可选择的开放客户，请先在线索页录入。");
                }
                public void failure(ApiError e){if(dialog.isShowing())host.error(e,status);}
            });
        };
        query[0]=()->load.accept(true);more[0]=()->load.accept(false);
        NativeUi.addButton(form,"搜索",false,query[0]);form.addView(choices);query[0].run();
    }
    private JsonObject request(){
        JsonObject body=new JsonObject();body.addProperty("brief",brief.getText().toString().trim());body.addProperty("style",ApiModels.STYLES[style.getSelectedItemPosition()]);
        if(style.getSelectedItemPosition()==3)body.addProperty("customStyle",custom.getText().toString().trim());
        if(lead!=null){body.addProperty("leadId",ApiModels.text(lead,"id"));body.addProperty("expectedVersion",ApiModels.version(lead));}
        return body;
    }
    private void generate(){
        JsonObject body=request();
        if(ApiModels.text(body,"brief").isBlank()){NativeUi.error(error,"请填写已核对的客户简况");return;}
        if(style.getSelectedItemPosition()==3 && (custom.getText().toString().trim().isBlank() || custom.getText().length()>60)){NativeUi.error(error,"自定义风格为必填，最多60字");return;}
        if(!ApiModels.bool(host.session,"aiConfigured")){NativeUi.error(error,"AI尚未配置，可直接记录跟进。填写后端DeepSeek密钥并重连后可生成。");return;}
        generate.setEnabled(false);error.setText("正在生成沟通草稿…");String submitted=body.toString();
        host.api.request("POST","/follow-up/plans",body,null,new CrmApi.Result(){
            public void success(JsonObject value){
                if(host.generation!=generation)return;generate.setEnabled(true);
                if(!request().toString().equals(submitted)){error.setText("简况已变化，请重新生成。");return;}
                plan=value;error.setText("");renderPlan();
            }
            public void failure(ApiError e){
                if(host.generation!=generation)return;generate.setEnabled(true);host.error(e,error);
                if(e.code.equals("VERSION_CONFLICT") && e.details.has("current")){
                    JsonObject latest=e.details.getAsJsonObject("current");
                    new AlertDialog.Builder(host).setTitle("请核对最新客户资料").setMessage(LeadDetailDialog.summary(latest))
                            .setPositiveButton("保留简况并更新引用",(d,w)->{lead=latest;clearPlan();error.setText("已更新客户引用，请核对简况后再生成。");})
                            .setNegativeButton("返回",null).show();
                }
            }
        });
    }
    private void renderPlan(){
        output.removeAllViews();JsonObject result=plan.getAsJsonObject("output");
        LinearLayout card=NativeUi.card(output);
        card.addView(NativeUi.text(host,"沟通草稿 · 待你确认",18,NativeUi.OLIVE));
        section(card,"开场",ApiModels.text(result,"opening"));section(card,"进一步了解",ApiModels.joined(result,"questions"));
        section(card,"基础方案方向",ApiModels.text(result,"baseApproach"));section(card,"可选延展方向",ApiModels.text(result,"extendedApproach"));
        section(card,"下一步",ApiModels.joined(result,"nextSteps"));section(card,"引用依据",ApiModels.joined(result,"evidence"));
        section(card,"待确认",ApiModels.joined(result,"warnings"));
        NativeUi.addButton(card,"朗读开场",false,()->host.tts.speak(ApiModels.text(result,"opening")));
        NativeUi.addButton(card,"异议陪练",false,()->new CoachingDialog(host,plan).show());
        NativeUi.addButton(card,"记录这次实际跟进",true,()->record());
    }
    private void section(LinearLayout parent,String label,String value){
        if(value.isBlank())return;NativeUi.gap(parent,16);parent.addView(NativeUi.text(host,label,12,NativeUi.MUTED));
        parent.addView(NativeUi.text(host,value,15,NativeUi.INK));
    }
    private void record(){
        if(lead==null){NativeUi.error(error,"保存实际跟进前，需要关联一个客户");chooseLead();return;}
        new FollowLogDialog(host,lead,plan,null).show();
    }
    private void clearPlan(){plan=null;if(output!=null)output.removeAllViews();}
    public JsonObject snapshot(){
        JsonObject n=new JsonObject();n.addProperty("type","follow");n.addProperty("studioId",ApiModels.text(host.session,"studioId"));
        if(lead!=null)n.add("lead",lead);n.addProperty("brief",brief.getText().toString());n.addProperty("style",ApiModels.STYLES[style.getSelectedItemPosition()]);
        n.addProperty("customStyle",custom.getText().toString());if(plan!=null)n.add("plan",plan);return n;
    }
    public void restore(JsonObject n){
        restoring=true;
        if(n.has("lead") && n.get("lead").isJsonObject()){lead=n.getAsJsonObject("lead");selected.setText(ApiModels.text(lead,"displayName")+" · 请核对最新信息");}
        brief.setText(ApiModels.text(n,"brief"));selectedStyle=ApiModels.index(ApiModels.STYLES,ApiModels.text(n,"style"));
        style.setSelection(selectedStyle);custom.setText(ApiModels.text(n,"customStyle"));
        if(n.has("plan")){plan=n.getAsJsonObject("plan");renderPlan();}
        // Spinner dispatches selection asynchronously.
        root.post(()->restoring=false);
    }
}
