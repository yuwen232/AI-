package com.shengyidazi.crm;

import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import com.shengyidazi.crm.media.*;
import com.shengyidazi.crm.settings.ConnectionSettings;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SpeechFlowTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiDevice device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private UiObject2 text(String value) {
        UiObject2 node=device.wait(Until.findObject(By.text(value)),15000);
        assertNotNull("找不到："+value,node);return node;
    }
    @Before public void configure() throws Exception {
        var args=InstrumentationRegistry.getArguments();
        String token=args.getString("studioToken","");
        assertTrue(token.length()>=32);
        new ConnectionSettings(context).save(args.getString("baseUrl","http://10.0.2.2:4320"),token);
        device.executeShellCommand("pm grant com.shengyidazi.crm android.permission.RECORD_AUDIO");
    }
    @Test public void missingCloudConfigurationKeepsExistingTextAndOffersLocalChoice() throws Exception {
        try(ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)) {
            text("线索");text("跟进").click();
            UiObject2 brief=device.wait(Until.findObject(By.desc("已核对的客户简况")),10000);assertNotNull(brief);
            brief.setText("已核对文字必须保留");
            activity.onActivity(host->{
                android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE);
                keyboard.hideSoftInputFromWindow(host.getWindow().getDecorView().getWindowToken(),0);
            });
            device.waitForIdle();
            new UiScrollable(new UiSelector().className("android.widget.ScrollView"))
                    .scrollIntoView(new UiSelector().description("语音补充简况"));
            device.waitForIdle();
            UiObject2 voice=device.wait(Until.findObject(By.desc("语音补充简况")),5000);assertNotNull(voice);voice.click();
            text("选择语音转写");text("本机语音识别");text("硅基流动转写").click();
            text("语音转写尚未配置");
            assertNotNull(device.findObject(By.textContains("SILICONFLOW_API_KEY")));
            text("知道了").click();
            new UiScrollable(new UiSelector().className("android.widget.ScrollView"))
                    .scrollIntoView(new UiSelector().description("已核对的客户简况"));
            assertEquals("已核对文字必须保留",device.wait(Until.findObject(By.desc("已核对的客户简况")),5000).getText());
        }
    }
    @Test public void realAudioRecordProducesWavAndReleasesMicrophoneOnStop() throws Exception {
        WavRecorder.clearAbandoned(context);
        // Record twice with the actual microphone API; no provider call or canned transcript.
        for(int round=0;round<2;round++) {
            WavRecorder recorder=new WavRecorder(context);
            AtomicReference<File> saved=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();
            CountDownLatch done=new CountDownLatch(1);
            recorder.start((file,message)->{saved.set(file);error.set(message);done.countDown();});
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(recorder.seconds()<0.5 && done.getCount()>0 && System.nanoTime()<deadline)Thread.sleep(30);
            recorder.stop();assertTrue("录音线程应结束",done.await(5,TimeUnit.SECONDS));
            assertNull(error.get());File file=saved.get();assertNotNull(file);
            try(RandomAccessFile in=new RandomAccessFile(file,"r")) {
                byte[] header=new byte[44];in.readFully(header);ByteBuffer b=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
                assertEquals("RIFF",new String(header,0,4,"US-ASCII"));assertEquals("WAVE",new String(header,8,4,"US-ASCII"));
                assertEquals(16000,b.getInt(24));assertEquals(1,b.getShort(22));assertEquals(16,b.getShort(34));
                assertEquals(in.length()-44,b.getInt(40));assertTrue(in.length()>44);
            } finally {assertTrue(file.delete());}
        }
        assertEquals(0,new File(context.getCacheDir(),"speech").listFiles().length);
    }
    @Test public void actualRecordingUploadFailureKeepsAudioUntilCancel() throws Exception {
        try(ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)) {
            assertNotNull(device.wait(Until.findObject(By.textContains("当前筛选")),15000));
            AtomicReference<CloudSpeechInput> cloud=new AtomicReference<>();
            // Direct recorder entry tests real HTTP 503 beyond the configuration precheck.
            activity.onActivity(host->{cloud.set(new CloudSpeechInput(host));cloud.get().start(value->fail("未配置时不能生成转写"));});
            try {
                text("开始录音").click();Thread.sleep(800);text("结束并转写").click();
                assertNotNull(device.wait(Until.findObject(By.textContains("SILICONFLOW_API_KEY")),15000));
                text("重试转写");text("重新录音");
                File[] files=new File(context.getCacheDir(),"speech").listFiles();assertNotNull(files);assertEquals(1,files.length);
                assertTrue(files[0].length()>44);
                text("取消").click();device.waitForIdle();activity.onActivity(host->{});
                assertFalse("取消后应删除私有录音",files[0].exists());
            } finally {activity.onActivity(host->cloud.get().cancel());}
        }
    }
}
