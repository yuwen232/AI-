package com.shengyidazi.crm.settings;

import android.app.AlertDialog;
import android.text.InputType;
import android.widget.*;
import com.google.gson.JsonObject;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.ui.NativeUi;

public class ConnectionDialog {
    private final MainActivity host;
    public ConnectionDialog(MainActivity host) {this.host=host;}
    public void show() {
        LinearLayout form=NativeUi.column(host);
        form.addView(NativeUi.text(host,"输入工作室后端地址与访问令牌。",15,NativeUi.MUTED));
        EditText base=NativeUi.field(form,"后端地址",host.settings.base(),false);
        base.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        EditText token=NativeUi.field(form,"访问令牌",host.settings.token(),false);
        token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        NativeUi.gap(form,10);
        form.addView(NativeUi.text(host,"模拟器：10.0.2.2:4319\n真机：电脑的局域网地址，手机与电脑需在同一网络。",12,NativeUi.MUTED));
        TextView error=NativeUi.text(host,"",13,NativeUi.WARM);form.addView(error);
        AlertDialog dialog=NativeUi.dialog(host,"连接工作室",form);
        final CrmApi[] checking={null};
        Button connect=NativeUi.button(host,"验证并连接",true,()->{
            String url=base.getText().toString().trim().replaceAll("/+$",""),secret=token.getText().toString().trim();
            try {
                okhttp3.HttpUrl parsed=okhttp3.HttpUrl.get(url);
                if(!parsed.username().isEmpty() || !parsed.password().isEmpty() || !parsed.encodedPath().equals("/") || parsed.query()!=null || parsed.fragment()!=null) throw new IllegalArgumentException();
                if(!com.shengyidazi.crm.BuildConfig.DEBUG && !parsed.isHttps())throw new IllegalArgumentException();
            } catch(Exception e) {NativeUi.error(error,"请输入完整后端地址，如 http://10.0.2.2:4319");return;}
            if(secret.length()<32){NativeUi.error(error,"请填写有效的工作室访问令牌");return;}
            if(checking[0]!=null)checking[0].close();
            checking[0]=new CrmApi(url,secret);
            for(int i=0;i<form.getChildCount();i++)if(form.getChildAt(i) instanceof Button)form.getChildAt(i).setEnabled(false);
            error.setText("正在校验连接…");
            checking[0].request("GET","/session",null,null,new CrmApi.Result(){
                public void success(JsonObject value){
                    try {host.settings.save(url,secret);dialog.dismiss();host.connect();}
                    catch(Exception e){NativeUi.error(error,"连接成功，但无法加密保存配置，请重试");enable();}
                }
                public void failure(ApiError e){NativeUi.error(error,e.getMessage());enable();}
                private void enable(){for(int i=0;i<form.getChildCount();i++)if(form.getChildAt(i) instanceof Button)form.getChildAt(i).setEnabled(true);}
            });
        });
        NativeUi.gap(form,12);form.addView(connect,new LinearLayout.LayoutParams(-1,-2));
        dialog.setOnDismissListener(v->{if(checking[0]!=null)checking[0].close();});
    }
}
