package com.shengyidazi.crm.media;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.ui.NativeUi;
import com.shengyidazi.crm.api.ApiModels;
import android.app.AlertDialog;
import java.util.*;
import java.util.function.Consumer;

public class SpeechInput {
    private final MainActivity host;private SpeechRecognizer recognizer;private Consumer<String> callback;
    private boolean closed;
    private final CloudSpeechInput cloud;
    private boolean local;
    private AlertDialog choice;
    public SpeechInput(MainActivity host){this.host=host;cloud=new CloudSpeechInput(host);WavRecorder.clearAbandoned(host);}
    public void start(Consumer<String> callback) {
        cancel();this.callback=callback;
        choice=new AlertDialog.Builder(host).setTitle("选择语音转写")
                .setItems(new String[]{"硅基流动转写","本机语音识别"},(d,which)->{
                    choice=null;local=which==1;
                    if(!local && !ApiModels.bool(host.session,"speechConfigured")) {
                        new AlertDialog.Builder(host).setTitle("语音转写尚未配置")
                                .setMessage("请填写后端 .env 中的 SILICONFLOW_API_KEY 并重启后端，重新连接工作室后即可使用。\n原输入已保留。")
                                .setPositiveButton("知道了",null).show();this.callback=null;return;
                    }
                    if(local && !SpeechRecognizer.isRecognitionAvailable(host)){
                        NativeUi.message(host,"设备没有可用的语音识别服务，请使用文字输入");this.callback=null;return;
                    }
                    permissionOrStart();
                }).setNegativeButton("取消",(d,w)->cancel()).show();
    }
    private void permissionOrStart() {
        if(host.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            host.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},701);return;
        }
        begin();
    }
    public void permissionResult(int request,int[] results) {
        if(request!=701)return;
        if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)begin();
        else {callback=null;NativeUi.message(host,"未获得麦克风权限，仍可使用文字输入");}
    }
    private void begin(){if(closed || callback==null)return;if(local)recognize();else cloud.start(callback);}
    private void recognize(){
        if(closed || callback==null)return;
        if(recognizer!=null)recognizer.destroy();
        recognizer=SpeechRecognizer.createSpeechRecognizer(host);
        recognizer.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle b){NativeUi.message(host,"请说出客户信息，停顿后结束识别");}
            public void onBeginningOfSpeech(){} public void onRmsChanged(float v){} public void onBufferReceived(byte[] b){}
            public void onEndOfSpeech(){} public void onPartialResults(Bundle b){} public void onEvent(int t,Bundle b){}
            public void onError(int error){if(!closed && callback!=null)NativeUi.message(host,"语音识别未完成（"+error+"），请重试或使用文字输入");}
            public void onResults(Bundle b){
                ArrayList<String> values=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if(closed || callback==null)return;
                if(values==null || values.isEmpty() || values.get(0).isBlank())NativeUi.message(host,"没有识别到文字，请重试");
                else callback.accept(values.get(0));
            }
        });
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN");i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
        try{recognizer.startListening(i);}catch(Exception e){NativeUi.message(host,"语音服务无法启动，请使用文字输入");}
    }
    public void cancel(){
        callback=null;
        cloud.cancel();
        if(choice!=null){choice.dismiss();choice=null;}
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
    }
    public void close(){closed=true;cancel();}
}
