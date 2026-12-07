package com.shengyidazi.crm.media;

import android.speech.tts.TextToSpeech;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.ui.NativeUi;
import java.util.Locale;

public class ChineseSpeechOutput {
    private final MainActivity host;private TextToSpeech tts;
    private boolean ready,closed;
    public ChineseSpeechOutput(MainActivity host) {
        this.host=host;
        tts=new TextToSpeech(host,status->{
            host.runOnUiThread(()->{
                if(closed)return;
                ready=status==TextToSpeech.SUCCESS && ttsLanguage();
            });
        });
    }
    private boolean ttsLanguage(){return tts!=null && tts.setLanguage(Locale.SIMPLIFIED_CHINESE)>=TextToSpeech.LANG_AVAILABLE;}
    public void speak(String text) {
        if(!ready){NativeUi.message(host,"设备未准备好中文语音包，请阅读文字或安装中文语音后重试");return;}
        if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"opening")==TextToSpeech.ERROR)NativeUi.message(host,"朗读服务不可用，开场文字已保留");
    }
    public void stop(){if(tts!=null)tts.stop();}
    public void close(){closed=true;if(tts!=null){tts.stop();tts.shutdown();}}
}
