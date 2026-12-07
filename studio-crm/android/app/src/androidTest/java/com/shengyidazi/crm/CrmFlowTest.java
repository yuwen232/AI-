package com.shengyidazi.crm;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.widget.ScrollView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import com.google.gson.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.android.gms.tasks.Tasks;
import com.shengyidazi.crm.settings.ConnectionSettings;
import com.shengyidazi.crm.api.CrmApi;
import com.shengyidazi.crm.media.CloudImageInput;
import okhttp3.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.File;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CrmFlowTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiDevice device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private String token,base;
    private JsonObject get(String path) throws Exception {
        OkHttpClient http=new OkHttpClient();
        Request request=new Request.Builder().url(base+"/v1"+path).header("Authorization","Bearer "+token).build();
        try(Response r=http.newCall(request).execute()){assertTrue("HTTP "+r.code(),r.isSuccessful());return JsonParser.parseString(r.body().string()).getAsJsonObject();}
    }
    private UiObject2 desc(String description) {
        UiObject2 obj=device.wait(Until.findObject(By.desc(description)),15000);
        assertNotNull("找不到："+description,obj);return obj;
    }
    private void scrollTo(String description) throws Exception {
        device.waitForIdle();
        if(device.hasObject(By.clazz(ScrollView.class)))
            new UiScrollable(new UiSelector().className(ScrollView.class.getName())).scrollIntoView(new UiSelector().description(description));
        else desc(description);
        device.waitForIdle();
    }
    @Before public void setup() throws Exception {
        var args=InstrumentationRegistry.getArguments();
        token=args.getString("studioToken","");base=args.getString("baseUrl","http://10.0.2.2:4320");
        assertTrue("仅使用脚本生成的隔离测试凭据",token.length()>=32);
        new ConnectionSettings(context).save(base,token);
    }
    @After public void preserveScreenshots() throws Exception {
        device.executeShellCommand("mkdir -p /sdcard/Download/studio-crm-verification");
        for(String file:new String[]{"validation-ui.png","validation-ui.xml","leads-test.png","follow-test.png"})
            device.executeShellCommand("cp "+context.getExternalFilesDir(null).getAbsolutePath()+"/"+file+" /sdcard/Download/studio-crm-verification/"+file);
    }
    @Test public void realHttpSaveAndFollowAcrossPages() throws Exception {
        JsonObject before=get("/leads");assertEquals(0,before.get("total").getAsInt());
        String name="安卓验收"+System.currentTimeMillis();
        try(ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)){
            desc("＋ 录入线索").click();
            UiObject2 manual=device.wait(Until.findObject(By.text("手动录入")),5000);assertNotNull(manual);manual.click();
            scrollTo("确认保存");desc("确认保存").click();
            device.dumpWindowHierarchy(new File(context.getExternalFilesDir(null),"validation-ui.xml"));
            device.takeScreenshot(new File(context.getExternalFilesDir(null),"validation-ui.png"));
            assertNotNull(device.wait(Until.findObject(By.text("客户称呼为必填，最多32字")),5000));
            assertEquals(0,get("/leads").get("total").getAsInt());
            scrollTo("客户称呼（必填）");
            desc("客户称呼（必填）").setText(name);
            scrollTo("客户备注");desc("客户备注").setText("真实手机HTTP录入，原备注应保留");
            scrollTo("确认保存");desc("确认保存").click();
            assertTrue("新增后应显示数据库真实记录",device.wait(Until.hasObject(By.textContains("当前筛选 1 位")),15000));
            scrollTo("查看 "+name);
            desc("查看 "+name).click();
            UiObject2 detail=device.wait(Until.findObject(By.text("客户详情")),5000);assertNotNull(detail);
            scrollTo("带入跟进");desc("带入跟进").click();
            assertTrue("详情窗口应完成关闭",device.wait(Until.gone(By.text("客户详情")),5000));
            assertNotNull("跟进页应先读取已关联客户",device.wait(Until.findObject(By.textContains(name+" · ")),15000));
            device.takeScreenshot(new File(context.getExternalFilesDir(null),"follow-test.png"));
            scrollTo("直接记录实际跟进");
            device.dumpWindowHierarchy(new File(context.getExternalFilesDir(null),"before-follow-click.xml"));
            device.takeScreenshot(new File(context.getExternalFilesDir(null),"before-follow-click.png"));
            desc("直接记录实际跟进").click();
            assertNotNull(device.wait(Until.findObject(By.text("保存跟进结果")),5000));
            scrollTo("实际沟通记录（必填）");
            desc("实际沟通记录（必填）").setText("安卓真实保存的沟通，客户希望下次再核对方案");
            activity.onActivity(a->{a.api.close();a.api=new CrmApi("http://10.0.2.2:1",token);});
            scrollTo("确认保存跟进");desc("确认保存跟进").click();
            assertNotNull(device.wait(Until.findObject(By.textContains("连接失败，尚未确认保存")),10000));
            scrollTo("实际沟通记录（必填）");
            assertEquals("安卓真实保存的沟通，客户希望下次再核对方案",desc("实际沟通记录（必填）").getText());
            JsonObject stillUnchanged=get("/leads").getAsJsonArray("items").get(0).getAsJsonObject();
            assertEquals(1,stillUnchanged.get("version").getAsLong());
            assertEquals(0,get("/leads/"+stillUnchanged.get("id").getAsString()+"/follow-ups").get("total").getAsInt());
            activity.onActivity(a->{a.api.close();a.api=new CrmApi(base,token);});
            scrollTo("确认保存跟进");desc("确认保存跟进").click();
            assertTrue("跟进保存后应回到列表",device.wait(Until.hasObject(By.textContains("当前筛选 1 位")),15000));
            scrollTo("查看 "+name);
            desc("查看 "+name);
            device.takeScreenshot(new File(context.getExternalFilesDir(null),"leads-test.png"));
            JsonObject lead=get("/leads").getAsJsonArray("items").get(0).getAsJsonObject();
            assertEquals(name,lead.get("displayName").getAsString());assertEquals(2,lead.get("version").getAsLong());
            assertEquals("真实手机HTTP录入，原备注应保留",lead.get("notes").getAsString());
            String id=lead.get("id").getAsString();
            assertEquals(1,get("/leads/"+id+"/follow-ups").get("total").getAsLong());
            activity.recreate();
            device.wait(Until.hasObject(By.textContains("当前筛选 1 位")),15000);
            scrollTo("查看 "+name);
            desc("查看 "+name).click();
            new UiScrollable(new UiSelector().className(ScrollView.class.getName())).scrollIntoView(new UiSelector().text("安卓真实保存的沟通，客户希望下次再核对方案"));
            assertNotNull(device.wait(Until.findObject(By.text("安卓真实保存的沟通，客户希望下次再核对方案")),5000));
        }
    }
    @Test public void actualBundledChineseOcr() throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(1200,500,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTextSize(66);
        canvas.drawText("客户林女士",70,150,paint);
        canvas.drawText("明天联系，婚礼摄影",70,280,paint);
        TextRecognizer recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        File image=new File(context.getCacheDir(),"actual-ocr-verification.png");
        try{
            try(var out=new java.io.FileOutputStream(image)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
            Text text=Tasks.await(recognizer.process(InputImage.fromFilePath(context,Uri.fromFile(image))),40,TimeUnit.SECONDS);
            assertTrue(text.getText(),text.getText().contains("林女士"));assertTrue(text.getText(),text.getText().contains("婚礼摄影"));
        }finally{recognizer.close();bitmap.recycle();image.delete();}
    }
    @Test public void actualDeepSeekImageUploadAndReviewRestore() throws Exception {
        Assume.assumeTrue("通过CRM_VERIFY_ANDROID_VISION=1启用一次真实付费模型调用",get("/session").get("imageConfigured").getAsBoolean());
        long count=get("/leads").get("total").getAsLong();
        Bitmap bitmap=Bitmap.createBitmap(3000,1800,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTextSize(150);
        canvas.drawText("客户林女士",150,350,paint);canvas.drawText("婚礼摄影，预算8000元",150,700,paint);
        paint.setColor(Color.GREEN);canvas.drawCircle(2300,1250,200,paint);
        File file=new File(context.getCacheDir(),"actual-vision.png");
        try {
            try(var out=new java.io.FileOutputStream(file)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
            byte[] bytes=CloudImageInput.prepare(context,Uri.fromFile(file));
            Bitmap prepared=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
            assertTrue(Math.max(prepared.getWidth(),prepared.getHeight())<=2048);prepared.recycle();
            try(ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)){
                desc("＋ 录入线索");
                activity.onActivity(a->a.image.read(Uri.fromFile(file),null,a.generation));
                assertNotNull(device.wait(Until.findObject(By.text("核对原文")),55000));
                String text=desc("识别原文").getText();
                assertTrue(text,text.contains("林女士") && text.contains("婚礼摄影") && text.contains("8000"));
                assertNotNull(device.wait(Until.findObject(By.textContains("画面描述（不会自动填入客户资料）")),5000));
                activity.recreate();
                assertEquals(text,desc("识别原文").getText());
                assertNotNull(device.wait(Until.findObject(By.textContains("画面描述（不会自动填入客户资料）")),5000));
                assertEquals(count,get("/leads").get("total").getAsLong());
            }
        } finally {bitmap.recycle();file.delete();}
    }
    @Test public void unavailableSpeechKeepsTextInput() throws Exception {
        boolean available=android.speech.SpeechRecognizer.isRecognitionAvailable(context);
        System.out.println("SpeechRecognizer available on this device: "+available);
        Assume.assumeFalse("设备有语音服务；本项只验收真实无服务提示，实际语音需真机",available);
        try(ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)){
            desc("跟进").click();
            desc("已核对的客户简况").setText("文字输入应保留");
            scrollTo("语音补充简况");
            desc("语音补充简况").click();
            assertNotNull(device.wait(Until.findObject(By.text("选择语音转写")),5000));
            device.findObject(By.text("本机语音识别")).click();
            assertNotNull(device.wait(Until.findObject(By.text("设备没有可用的语音识别服务，请使用文字输入")),5000));
            assertEquals("文字输入应保留",desc("已核对的客户简况").getText());
        }
    }
}
