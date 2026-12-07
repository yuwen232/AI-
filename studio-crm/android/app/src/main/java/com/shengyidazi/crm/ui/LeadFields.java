package com.shengyidazi.crm.ui;

import android.text.InputType;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.api.ApiModels;
import java.time.LocalDate;

public class LeadFields {
    public final EditText name,budget,notes,date;public final Spinner service,status,source;public final CheckBox needs;
    public LeadFields(LinearLayout form,JsonObject initial) {
        name=NativeUi.field(form,"客户称呼（必填）","",false);
        service=NativeUi.select(form,"服务",ApiModels.SERVICE_LABELS,0);
        status=NativeUi.select(form,"客户状态",ApiModels.STATUS_LABELS,0);
        source=NativeUi.select(form,"客户来源",ApiModels.SOURCE_LABELS,0);
        budget=NativeUi.field(form,"可接受报价（元，可留空）","",false);
        budget.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        notes=NativeUi.field(form,"客户备注","",true);
        needs=NativeUi.check(form,"需要二次跟进",false);date=NativeUi.date(form,"");
        needs.setOnCheckedChangeListener((v,checked)->{date.setEnabled(checked);if(!checked)date.setText("");});
        apply(initial==null?new JsonObject():initial);
    }
    public void apply(JsonObject n) {
        name.setText(ApiModels.text(n,"displayName"));budget.setText(ApiModels.text(n,"budgetAmount"));notes.setText(ApiModels.text(n,"notes"));
        service.setSelection(ApiModels.index(ApiModels.SERVICES,ApiModels.text(n,"service")));
        status.setSelection(ApiModels.index(ApiModels.STATUSES,ApiModels.text(n,"status")));
        source.setSelection(ApiModels.index(ApiModels.SOURCES,ApiModels.text(n,"source")));
        needs.setChecked(ApiModels.bool(n,"needsFollowUp"));date.setEnabled(needs.isChecked());date.setText(ApiModels.text(n,"nextFollowUpDate"));
    }
    public JsonObject values() {
        JsonObject n=new JsonObject();
        n.addProperty("displayName",name.getText().toString().trim());n.addProperty("service",ApiModels.SERVICES[service.getSelectedItemPosition()]);
        n.addProperty("status",ApiModels.STATUSES[status.getSelectedItemPosition()]);n.addProperty("source",ApiModels.SOURCES[source.getSelectedItemPosition()]);
        String amount=budget.getText().toString().trim();n.add("budgetAmount",amount.isEmpty()?JsonNull.INSTANCE:new JsonPrimitive(amount));
        n.addProperty("notes",notes.getText().toString());n.addProperty("needsFollowUp",needs.isChecked());
        String next=date.getText().toString();n.add("nextFollowUpDate",!needs.isChecked() || next.isEmpty()?JsonNull.INSTANCE:new JsonPrimitive(next));
        return n;
    }
    public String validate() {
        String value=name.getText().toString().trim();
        if(value.isBlank() || value.codePointCount(0,value.length())>32)return "客户称呼为必填，最多32字";
        value=budget.getText().toString().trim();
        if(!value.isEmpty() && !value.matches("\\d{1,12}(\\.\\d{1,2})?"))return "报价应为非负金额，最多两位小数";
        if(notes.getText().length()>10000)return "备注最多10000字";
        if(needs.isChecked()) {try{LocalDate.parse(date.getText().toString());}catch(Exception e){return "需要二次跟进时，请选择日期";}}
        return null;
    }
}
