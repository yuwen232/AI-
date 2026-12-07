package com.shengyidazi.crm.media;

import android.content.Context;
import android.media.*;
import android.os.Build;
import java.io.*;
import java.nio.*;

/** Short PCM recordings in private cache. Completion runs on the recorder thread. */
public final class WavRecorder {
    public interface Result { void complete(File file,String error); }
    private final File directory;
    private volatile boolean stopped;
    private volatile int samples;
    private AudioRecord audio;
    private Thread worker;
    public WavRecorder(Context context){directory=new File(context.getCacheDir(),"speech");}
    public synchronized void start(Result result) {
        if(worker!=null)throw new IllegalStateException("录音已开始");
        worker=new Thread(()->record(result),"crm-wav-recorder");
        worker.start();
    }
    public double seconds(){return samples/16000d;}
    public synchronized void stop() {
        stopped=true;
        if(audio!=null)try{audio.stop();}catch(IllegalStateException ignored){}
    }
    private void record(Result result) {
        File file=null;String error=null;
        try {
            if(!directory.isDirectory() && !directory.mkdirs())throw new IOException("缓存不可用");
            file=File.createTempFile("voice-",".wav",directory);
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("设备不支持录音");
            AudioFormat format=new AudioFormat.Builder().setSampleRate(16000)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
            AudioRecord.Builder builder=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(format).setBufferSizeInBytes(Math.max(min,8192));
            if(Build.VERSION.SDK_INT>=30)builder.setPrivacySensitive(true);
            synchronized(this) {
                if(stopped)throw new IOException("已取消");
                audio=builder.build();
                if(audio.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("麦克风不可用");
                audio.startRecording();
            }
            try(RandomAccessFile out=new RandomAccessFile(file,"rw")) {
                out.write(new byte[44]);
                short[] buffer=new short[1024];byte[] pcm=new byte[buffer.length*2];
                while(!stopped && samples<60*16000) {
                    int count=audio.read(buffer,0,Math.min(buffer.length,60*16000-samples),AudioRecord.READ_BLOCKING);
                    if(stopped)break;
                    if(count<=0)throw new IOException("录音读取失败");
                    for(int i=0;i<count;i++){pcm[i*2]=(byte)buffer[i];pcm[i*2+1]=(byte)(buffer[i]>>8);}
                    out.write(pcm,0,count*2);samples+=count;
                }
                if(samples==0)throw new IOException("没有录到音频");
                out.seek(0);out.write(header(samples*2));
            }
        } catch(Exception e){error="录音未完成，请检查麦克风权限后重新录音";}
        finally {
            synchronized(this) {
                if(audio!=null) {
                    try{audio.stop();}catch(IllegalStateException ignored){}
                    audio.release();audio=null;
                }
            }
        }
        if(error!=null && file!=null){file.delete();file=null;}
        result.complete(file,error);
    }
    private static byte[] header(int bytes) {
        ByteBuffer b=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(36+bytes).put(new byte[]{'W','A','V','E'});
        b.put(new byte[]{'f','m','t',' '}).putInt(16).putShort((short)1).putShort((short)1);
        b.putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
        b.put(new byte[]{'d','a','t','a'}).putInt(bytes);
        return b.array();
    }
    /** Remove recordings left by a killed process. Never called while a recorder is active. */
    public static void clearAbandoned(Context context) {
        File[] files=new File(context.getCacheDir(),"speech").listFiles();
        if(files!=null)for(File file:files)if(file.getName().startsWith("voice-") && file.getName().endsWith(".wav"))file.delete();
    }
}
