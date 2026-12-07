package com.shengyidazi.crm.media;

import android.net.Uri;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.shengyidazi.crm.MainActivity;
import com.shengyidazi.crm.ui.NativeUi;
import java.util.function.Consumer;

public class ChineseOcr {
    private final MainActivity host;
    private final TextRecognizer recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
    private boolean closed;
    public ChineseOcr(MainActivity host){this.host=host;}
    public void read(Uri uri,Consumer<String> callback){
        NativeUi.message(host,"正在设备上识别图片文字…");
        try{
            InputImage image=InputImage.fromFilePath(host,uri);
            recognizer.process(image).addOnSuccessListener(result->{
                if(closed)return;
                if(result.getText().isBlank())NativeUi.message(host,"图片中没有识别到文字，可重新选择或手动填写");
                else callback.accept(result.getText());
            }).addOnFailureListener(e->{if(!closed)NativeUi.message(host,"图片识别失败，可重新选择或手动填写");});
        }catch(Exception e){NativeUi.message(host,"无法读取所选图片，请重新选择");}
    }
    public void close(){closed=true;recognizer.close();}
}
