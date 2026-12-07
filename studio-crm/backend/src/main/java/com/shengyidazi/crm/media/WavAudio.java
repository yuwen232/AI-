package com.shengyidazi.crm.media;

import com.shengyidazi.crm.api.ApiException;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Validate the bytes, rather than trusting an uploaded extension or MIME type. */
public final class WavAudio {
    public static final int MAX_BYTES=2*1024*1024;
    private WavAudio() {}
    public static void validate(byte[] bytes) {
        if(bytes.length>MAX_BYTES)throw new ApiException(413,"AUDIO_TOO_LARGE","录音文件最多2 MiB");
        if(bytes.length<44 || !tag(bytes,0,"RIFF") || !tag(bytes,8,"WAVE"))throw invalid();
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if(unsigned(b.getInt(4))!=bytes.length-8)throw invalid();
        boolean format=false,data=false;int offset=12;
        while(offset<bytes.length) {
            if(bytes.length-offset<8)throw invalid();
            long size=unsigned(b.getInt(offset+4));
            long end=(long)offset+8+size;
            long next=end+(size&1);
            if(next>bytes.length)throw invalid();
            if(tag(bytes,offset,"fmt ")) {
                if(format || data || size<16)throw invalid();
                int p=offset+8;
                if(b.getShort(p)!=1 || b.getShort(p+2)!=1 || b.getInt(p+4)!=16000 ||
                        b.getInt(p+8)!=32000 || b.getShort(p+12)!=2 || b.getShort(p+14)!=16)throw invalid();
                format=true;
            } else if(tag(bytes,offset,"data")) {
                if(!format || data || size==0 || size%2!=0)throw invalid();
                if(size>60L*32000)throw new ApiException(400,"AUDIO_TOO_LONG","每段录音最多60秒，请分段录入");
                data=true;
            }
            offset=(int)next;
        }
        if(!format || !data)throw invalid();
    }
    private static long unsigned(int value){return Integer.toUnsignedLong(value);}
    private static boolean tag(byte[] bytes,int p,String value) {
        return p+4<=bytes.length && new String(bytes,p,4,StandardCharsets.US_ASCII).equals(value);
    }
    private static ApiException invalid(){return new ApiException(400,"INVALID_AUDIO","请上传完整的16kHz、单声道、PCM16 WAV录音");}
}
