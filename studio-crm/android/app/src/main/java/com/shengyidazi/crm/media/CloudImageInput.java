package com.shengyidazi.crm.media;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.widget.*;
import androidx.exifinterface.media.ExifInterface;
import com.google.gson.JsonObject;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.api.*;
import com.shengyidazi.crm.ui.*;
import java.io.*;
import java.util.concurrent.*;

/** Image leaves the phone only after the merchant selects the named upload action. */
public final class CloudImageInput {
    private final MainActivity host;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean closed;
    public CloudImageInput(MainActivity host){this.host=host;}
    public void read(Uri uri,JsonObject lead,int generation) {
        LinearLayout form=NativeUi.column(host);
        TextView status=NativeUi.text(host,"正在压缩图片，随后上传给 DeepSeek 分析…",14,NativeUi.MUTED);form.addView(status);
        final byte[][] prepared={null};final Button[] retry={null};
        AlertDialog dialog=NativeUi.dialog(host,"分析所选图片",form);
        Runnable upload=()->{
            retry[0].setEnabled(false);status.setText("正在分析，客户数据尚未修改…");
            host.api.analyzeImage(prepared[0],new CrmApi.Result(){
                public void success(JsonObject value) {
                    if(closed || !dialog.isShowing() || host.generation!=generation)return;
                    dialog.dismiss();new InputReviewDialog(host,lead,ApiModels.text(value,"text"),"IMAGE",value).show();
                }
                public void failure(ApiError error) {
                    if(closed || !dialog.isShowing())return;
                    retry[0].setEnabled(true);host.error(error,status);
                }
            });
        };
        retry[0]=NativeUi.button(host,"重试分析",false,upload);retry[0].setEnabled(false);form.addView(retry[0]);
        worker.execute(()->{
            try {
                byte[] bytes=prepare(host,uri);
                host.runOnUiThread(()->{
                    if(closed || !dialog.isShowing() || host.generation!=generation)return;
                    prepared[0]=bytes;upload.run();
                });
            } catch(Exception e) {
                host.runOnUiThread(()->{if(!closed && dialog.isShowing())status.setText("无法处理图片，请选择20 MiB以内的有效图片。");});
            }
        });
    }
    public static byte[] prepare(Context context,Uri uri) throws IOException {
        byte[] original;
        try(InputStream in=context.getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            if(in==null)throw new IOException("Unreadable image");
            byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1) {
                if(out.size()+n>20*1024*1024)throw new IOException("Image too large");
                out.write(buffer,0,n);
            }
            original=out.toByteArray();
        }
        BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(original,0,original.length,options);
        if(options.outWidth<1 || options.outHeight<1)throw new IOException("Invalid image");
        options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>2048)options.inSampleSize*=2;
        options.inJustDecodeBounds=false;
        Bitmap bitmap=BitmapFactory.decodeByteArray(original,0,original.length,options);
        if(bitmap==null)throw new IOException("Invalid image");
        try {
            ExifInterface exif=new ExifInterface(new ByteArrayInputStream(original));
            Matrix matrix=new Matrix();matrix.postRotate(exif.getRotationDegrees());
            if(exif.isFlipped())matrix.postScale(-1,1);
            Bitmap rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),matrix,true);
            if(rotated!=bitmap){bitmap.recycle();bitmap=rotated;}
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!bitmap.compress(Bitmap.CompressFormat.JPEG,88,out) || out.size()>4*1024*1024)throw new IOException("Compression failed");
            return out.toByteArray();
        } finally {bitmap.recycle();}
    }
    public void close(){closed=true;worker.shutdownNow();}
}
