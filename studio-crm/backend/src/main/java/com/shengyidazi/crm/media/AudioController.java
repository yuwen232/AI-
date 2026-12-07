package com.shengyidazi.crm.media;

import com.shengyidazi.crm.api.ApiException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.util.Map;

@RestController
@RequestMapping("/v1/media/audio")
public final class AudioController {
    private final SiliconFlowClient speech;
    public AudioController(SiliconFlowClient speech){this.speech=speech;}
    @PostMapping(value="/transcriptions",consumes="multipart/form-data")
    public Map<String,String> transcribe(@RequestParam("file") MultipartFile file) {
        if(file.getSize()>WavAudio.MAX_BYTES)throw new ApiException(413,"AUDIO_TOO_LARGE","录音文件最多2 MiB");
        try(InputStream in=file.getInputStream()) {
            byte[] bytes=in.readNBytes(WavAudio.MAX_BYTES+1);
            WavAudio.validate(bytes);
            return Map.of("text",speech.transcribe(bytes));
        } catch(IOException e){throw new ApiException(400,"INVALID_AUDIO","无法读取录音，请重新录制");}
    }
}
