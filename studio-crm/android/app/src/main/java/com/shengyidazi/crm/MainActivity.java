package com.shengyidazi.crm;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.google.gson.*;
import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.settings.*;
import com.shengyidazi.crm.ui.*;
import com.shengyidazi.crm.media.*;
import java.util.function.*;

public class MainActivity extends Activity {
    public ConnectionSettings settings;
    public CrmApi api;
    public JsonObject session;
    public SpeechInput speech;
    public ChineseOcr ocr;
    public CloudImageInput image;
    public ChineseSpeechOutput tts;
    private LinearLayout page; private TextView studio;
    public String screen="leads";public int generation=0;
    public Supplier<JsonObject> draftSnapshot;
    private JsonObject restoredDraft,ocrLead;
    private AlertDialog activeForm;
    private FollowScreen followScreen;
    private String returnContext;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);settings=new ConnectionSettings(this);
        speech=new SpeechInput(this);ocr=new ChineseOcr(this);image=new CloudImageInput(this);tts=new ChineseSpeechOutput(this);
        returnContext=getIntent().getStringExtra("returnContext");
        if(state!=null) {
            screen=state.getString("screen","leads");
            String draft=state.getString("draft");
            if(draft!=null) restoredDraft=JsonParser.parseString(draft).getAsJsonObject();
            String selectedOcrLead=state.getString("ocrLead");
            if(selectedOcrLead!=null)ocrLead=JsonParser.parseString(selectedOcrLead).getAsJsonObject();
        } else if("follow".equals(getIntent().getStringExtra("screen"))) screen="follow";
        LinearLayout root=NativeUi.column(this);root.setBackgroundColor(NativeUi.PAPER);
        root.setPadding(NativeUi.dp(this,20),0,NativeUi.dp(this,20),0);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(NativeUi.dp(this,20),insets.getSystemWindowInsetTop(),NativeUi.dp(this,20),insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        LinearLayout header=NativeUi.row(this);header.setPadding(0,NativeUi.dp(this,12),0,NativeUi.dp(this,10));
        LinearLayout name=NativeUi.column(this);name.addView(NativeUi.text(this,"生意搭子",18,NativeUi.INK));
        name.addView(NativeUi.text(this,"花影工作台",11,NativeUi.MUTED));header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        studio=NativeUi.text(this,"连接工作室",13,NativeUi.OLIVE);studio.setMinHeight(NativeUi.dp(this,48));studio.setGravity(Gravity.CENTER_VERTICAL);
        studio.setContentDescription("连接设置");studio.setOnClickListener(v->openConnection());header.addView(studio);root.addView(header);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        page=NativeUi.column(this);scroll.addView(page);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=NativeUi.row(this);nav.setPadding(0,NativeUi.dp(this,10),0,NativeUi.dp(this,10));
        Button leads=NativeUi.button(this,"线索",false,()->navigate("leads",null));
        Button follow=NativeUi.button(this,"跟进",false,()->navigate("follow",null));
        nav.addView(leads,new LinearLayout.LayoutParams(0,-2,1));
        Space gap=new Space(this);nav.addView(gap,new LinearLayout.LayoutParams(NativeUi.dp(this,10),1));
        nav.addView(follow,new LinearLayout.LayoutParams(0,-2,1));root.addView(nav);setContentView(root);
        if(settings.token().isBlank()) { disconnected();openConnection(); }
        else connect();
    }
    public void connect() {
        speech.cancel();
        if(api!=null) api.close();
        api=new CrmApi(settings.base(),settings.token());
        api.request("GET","/session",null,null,new CrmApi.Result() {
            public void success(JsonObject value) {
                String previousStudio=ApiModels.text(session,"studioId");
                boolean keepForm=activeForm!=null && activeForm.isShowing() && previousStudio.equals(ApiModels.text(value,"studioId"));
                session=value;studio.setText(ApiModels.text(value,"studioName"));
                if(keepForm)return;
                if(activeForm!=null && activeForm.isShowing())activeForm.dismiss();
                navigate(screen,getIntent().getStringExtra("leadId"));
                getIntent().removeExtra("leadId");
                restoreDraft();
            }
            public void failure(ApiError error) { session=null;disconnected();NativeUi.message(MainActivity.this,error.getMessage());openConnection(); }
        });
    }
    private void disconnected() {
        page.removeAllViews();page.addView(NativeUi.title(this,"连接你的工作室"));
        NativeUi.gap(page,16);page.addView(NativeUi.text(this,"连接后读取客户与跟进记录。\n首次使用从空列表开始。",16,NativeUi.MUTED));
        NativeUi.addButton(page,"连接设置",true,this::openConnection);
    }
    public void openConnection() { new ConnectionDialog(this).show(); }
    public void navigate(String destination,String leadId) {
        screen=destination;generation++;draftSnapshot=null;tts.stop();speech.cancel();page.removeAllViews();
        if(session==null) {disconnected();return;}
        if(destination.equals("follow")) {
            followScreen=new FollowScreen(this,page,leadId);followScreen.show();
        } else {followScreen=null;new LeadsScreen(this,page).show();}
    }
    public void refresh() { navigate(screen,null); }
    public void registerForm(AlertDialog dialog,Supplier<JsonObject> snapshot) {
        activeForm=dialog;draftSnapshot=snapshot;
        dialog.setOnDismissListener(v->{if(activeForm==dialog){activeForm=null;draftSnapshot=null;speech.cancel();}});
    }
    public void error(ApiError error,TextView label) {
        NativeUi.error(label,error.getMessage()+(error.requestId.isBlank()?"":"\n请求标识："+error.requestId));
        if(error.status==401) openConnection();
    }
    public void inputOptions(JsonObject lead) {
        new AlertDialog.Builder(this).setTitle(lead==null?"录入线索":"补充客户信息")
                .setItems(new String[]{"手动录入","语音转写","图片文字识别（本机）","上传图片给 DeepSeek 分析"},(d,which)->{
                    if(which==0)new LeadEditDialog(this,lead,null,null).show();
                    if(which==1)speech.start(text->new InputReviewDialog(this,lead,text,"VOICE").show());
                    if(which==2){ocrLead=lead;Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);picker.setType("image/*");picker.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(picker,901);}
                    if(which==3){
                        if(!ApiModels.bool(session,"imageConfigured")) {NativeUi.message(this,"后端尚未配置支持图片的 DeepSeek 模型");return;}
                        ocrLead=lead;Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);picker.setType("image/*");picker.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(picker,902);
                    }
                }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if((request==901 || request==902) && result==RESULT_OK && data!=null && data.getData()!=null) {
            JsonObject target=ocrLead;ocrLead=null;
            int startedAt=generation;
            if(request==901)ocr.read(data.getData(),text->{if(generation==startedAt)new InputReviewDialog(this,target,text,"OCR").show();});
            else image.read(data.getData(),target,startedAt);
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);speech.permissionResult(request,results);
    }
    private void restoreDraft() {
        if(restoredDraft==null) return;
        JsonObject draft=restoredDraft;restoredDraft=null;
        String studioId=ApiModels.text(draft,"studioId");
        if(!studioId.isEmpty() && !studioId.equals(ApiModels.text(session,"studioId"))) return;
        String type=ApiModels.text(draft,"type");
        JsonObject lead=draft.has("lead") && draft.get("lead").isJsonObject()?draft.getAsJsonObject("lead"):null;
        if(type.equals("lead")) new LeadEditDialog(this,lead,null,draft.getAsJsonObject("values")).show();
        JsonObject plan=draft.has("plan") && draft.get("plan").isJsonObject()?draft.getAsJsonObject("plan"):null;
        if(type.equals("log")) new FollowLogDialog(this,lead,plan,draft.getAsJsonObject("values")).show();
        if(type.equals("coaching") && plan!=null)new CoachingDialog(this,plan,draft).show();
        if(type.equals("input"))new InputReviewDialog(this,lead,ApiModels.text(draft,"text"),ApiModels.text(draft,"inputType"),
                draft.has("imageAnalysis")?draft.getAsJsonObject("imageAnalysis"):null).show();
        if(type.equals("follow") && followScreen!=null) followScreen.restore(draft);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("screen",screen);
        if(ocrLead!=null)state.putString("ocrLead",ocrLead.toString());
        if(draftSnapshot!=null) {
            JsonObject draft=draftSnapshot.get();if(session!=null)draft.addProperty("studioId",ApiModels.text(session,"studioId"));
            state.putString("draft",draft.toString());
        } else if(followScreen!=null)state.putString("draft",followScreen.snapshot().toString());
        super.onSaveInstanceState(state);
    }
    @Override public void onBackPressed() {
        if(screen.equals("follow") && returnContext==null) {navigate("leads",null);return;}
        Intent result=new Intent();result.putExtra("returnContext",returnContext);setResult(RESULT_OK,result);super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if(api!=null)api.close();speech.close();ocr.close();image.close();tts.close();super.onDestroy();
    }
    @Override protected void onStop() {
        speech.cancel();tts.stop();super.onStop();
    }
}
