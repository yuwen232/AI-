package com.shengyidazi.crm.media;

import android.app.AlertDialog;
import android.os.*;
import android.widget.*;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.ui.NativeUi;
import java.io.File;
import java.util.Locale;
import java.util.function.Consumer;
import okhttp3.Call;

public final class CloudSpeechInput {
    private final MainActivity host;
    private final Handler main=new Handler(Looper.getMainLooper());
    private AlertDialog dialog;
    private TextView status;private Button action,again;
    private WavRecorder recorder;private File file;private Call upload;
    private Consumer<String> callback;private int generation;
    private final Runnable tick=new Runnable() {
        public void run() {
            if(recorder==null)return;
            status.setText(String.format(Locale.CHINA,"正在录音 · %.0f / 60 秒\n说完后点“结束并转写”。",recorder.seconds()));
            main.postDelayed(this,250);
        }
    };
    public CloudSpeechInput(MainActivity host){this.host=host;}
    public void start(Consumer<String> callback) {
        cancel();this.callback=callback;
        LinearLayout form=NativeUi.column(host);
        form.addView(NativeUi.text(host,"录音会发送到硅基流动进行转写，文字核对后再使用。\n每段最多60秒；取消或离开会删除录音。",15,NativeUi.MUTED));
        NativeUi.gap(form,16);status=NativeUi.text(host,"准备好后开始录音。",16,NativeUi.INK);form.addView(status);
        NativeUi.gap(form,16);action=NativeUi.button(host,"开始录音",true,this::act);form.addView(action);
        NativeUi.gap(form,10);again=NativeUi.button(host,"重新录音",false,this::record);again.setEnabled(false);form.addView(again);
        dialog=NativeUi.dialog(host,"语音转写",form);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("取消");
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d->cancel());
    }
    private void label(String text){action.setText(text);action.setContentDescription(text);}
    private void act() {
        if(upload!=null)return;
        if(recorder!=null) {
            action.setEnabled(false);status.setText("正在结束录音…");main.removeCallbacks(tick);recorder.stop();
        } else if(file!=null)transcribe();else record();
    }
    private void record() {
        if(recorder!=null || upload!=null)return;
        if(file!=null){file.delete();file=null;}
        int started=++generation;
        recorder=new WavRecorder(host);label("结束并转写");action.setEnabled(true);again.setEnabled(false);
        recorder.start((saved,error)->main.post(()->{
            if(started!=generation){if(saved!=null)saved.delete();return;}
            main.removeCallbacks(tick);recorder=null;file=saved;
            if(error!=null) {
                NativeUi.error(status,error);label("开始录音");action.setEnabled(true);again.setEnabled(false);
            } else transcribe();
        }));
        main.post(tick);
    }
    private void transcribe() {
        if(file==null || host.api==null)return;
        int started=generation;
        status.setTextColor(NativeUi.INK);status.setText("正在转写，文字将在完成后供你核对…");
        label("正在转写…");action.setEnabled(false);again.setEnabled(false);
        upload=host.api.transcribeAudio(file,new CrmApi.Result() {
            public void success(com.google.gson.JsonObject value) {
                if(started!=generation)return;
                upload=null;String text=ApiModels.text(value,"text");
                if(text.isBlank()){failed("没有识别到文字，请重试或重新录音");return;}
                Consumer<String> receiver=callback;cancel();
                if(receiver!=null)receiver.accept(text);
            }
            public void failure(ApiError error) {
                if(started!=generation)return;
                upload=null;
                failed(error.status==0?"转写连接失败，录音与原输入已保留，请主动重试。":error.getMessage());
            }
        });
        if(upload==null)failed("连接已关闭，请取消后重新连接工作室。");
    }
    private void failed(String message) {
        NativeUi.error(status,message);label("重试转写");action.setEnabled(true);again.setEnabled(true);
    }
    public boolean active(){return dialog!=null;}
    public void cancel() {
        generation++;callback=null;main.removeCallbacks(tick);
        if(recorder!=null){recorder.stop();recorder=null;}
        if(upload!=null){upload.cancel();upload=null;}
        if(file!=null){file.delete();file=null;}
        if(dialog!=null){AlertDialog old=dialog;dialog=null;old.setOnDismissListener(null);old.dismiss();}
    }
}
