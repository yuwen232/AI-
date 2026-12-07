package com.shengyidazi.crm.ui;

import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;

public class LeadsScreen {
    private final MainActivity host;private final LinearLayout root;private final int generation;
    private LinearLayout list;private TextView stats,error;private EditText search;private Spinner filter;
    private String cursor;private boolean loading;private int requestGeneration;
    private final String[] filters={"ALL","NEEDS_FOLLOW_UP","DUE","PENDING_DISCUSSION","PENDING_REPLY","PENDING_DEAL","WON","CLOSED"};
    public LeadsScreen(MainActivity host,LinearLayout root){this.host=host;this.root=root;generation=host.generation;}
    public void show(){
        NativeUi.gap(root,14);root.addView(NativeUi.title(host,"把每次咨询，接住。"));
        NativeUi.gap(root,8);root.addView(NativeUi.text(host,"线索管理",13,NativeUi.MUTED));
        NativeUi.addButton(root,"＋ 录入线索",true,()->host.inputOptions(null));
        stats=NativeUi.text(host,"正在读取工作室记录…",13,NativeUi.MUTED);NativeUi.gap(root,18);root.addView(stats);
        search=NativeUi.field(root,"搜索客户称呼或备注","",false);
        filter=NativeUi.select(root,"筛选",new String[]{"全部线索","需要跟进","已到期","待详谈","待回复","待成交","已成交","已关闭"},0);
        NativeUi.addButton(root,"查询 / 刷新",false,()->load(true));
        error=NativeUi.text(host,"",13,NativeUi.WARM);NativeUi.gap(root,8);root.addView(error);
        list=NativeUi.column(host);root.addView(list);load(true);
    }
    private void load(boolean reset){
        if(loading && !reset)return;
        if(reset){requestGeneration++;cursor=null;list.removeAllViews();}
        int requestId=requestGeneration;loading=true;error.setText("");
        String selected=filters[filter.getSelectedItemPosition()],q=search.getText().toString().trim();
        String path="/leads?filter="+selected+"&q="+CrmApi.query(q)+"&limit=20"+(cursor==null?"":"&cursor="+CrmApi.query(cursor));
        host.api.request("GET",path,null,null,new CrmApi.Result(){
            public void success(JsonObject page){
                if(host.generation!=generation || requestGeneration!=requestId)return;
                loading=false;stats.setText("当前筛选 "+page.get("total").getAsLong()+" 位 · 到期 "+page.get("dueCount").getAsLong()+" 位");
                cursor=ApiModels.text(page,"nextCursor");if(cursor.isEmpty())cursor=null;
                if(list.getChildCount()>0 && list.getChildAt(list.getChildCount()-1) instanceof Button)list.removeViewAt(list.getChildCount()-1);
                JsonArray items=page.getAsJsonArray("items");
                if(reset && items.isEmpty()){
                    LinearLayout empty=NativeUi.card(list);empty.addView(NativeUi.text(host,"这里还没有线索",20,NativeUi.INK));
                    NativeUi.gap(empty,8);empty.addView(NativeUi.text(host,"录入第一次咨询，或调整筛选条件。\n你保存的客户会出现在这里。",14,NativeUi.MUTED));
                }
                for(JsonElement item:items)addLead(item.getAsJsonObject());
                if(cursor!=null)NativeUi.addButton(list,"加载更多",false,()->load(false));
            }
            public void failure(ApiError e){if(host.generation==generation && requestGeneration==requestId){loading=false;stats.setText("记录读取失败");host.error(e,error);}}
        });
    }
    private void addLead(JsonObject lead){
        LinearLayout card=NativeUi.card(list);
        LinearLayout row=NativeUi.row(host);
        row.addView(NativeUi.text(host,ApiModels.text(lead,"displayName"),20,NativeUi.INK),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(NativeUi.text(host,ApiModels.label(ApiModels.STATUSES,ApiModels.STATUS_LABELS,ApiModels.text(lead,"status")),12,NativeUi.OLIVE));card.addView(row);
        NativeUi.gap(card,8);
        card.addView(NativeUi.text(host,ApiModels.label(ApiModels.SERVICES,ApiModels.SERVICE_LABELS,ApiModels.text(lead,"service"))+" · "+
                ApiModels.label(ApiModels.SOURCES,ApiModels.SOURCE_LABELS,ApiModels.text(lead,"source")),14,NativeUi.MUTED));
        String budget=ApiModels.text(lead,"budgetAmount");
        card.addView(NativeUi.text(host,"可接受报价："+(budget.isEmpty()?"待确认":"¥ "+budget),14,NativeUi.INK));
        if(ApiModels.bool(lead,"needsFollowUp"))card.addView(NativeUi.text(host,"下次跟进 "+ApiModels.text(lead,"nextFollowUpDate"),13,NativeUi.WARM));
        NativeUi.addButton(card,"查看 "+ApiModels.text(lead,"displayName"),false,()->new LeadDetailDialog(host,ApiModels.text(lead,"id")).show());
    }
}
