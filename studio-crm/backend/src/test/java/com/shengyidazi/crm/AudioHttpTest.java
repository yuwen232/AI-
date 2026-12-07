package com.shengyidazi.crm;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.api.ApiException;
import com.shengyidazi.crm.config.AppSettings;
import com.shengyidazi.crm.media.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.*;
import java.net.http.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "SILICONFLOW_API_KEY=","crm.protection.enabled=false"})
class AudioHttpTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;@Autowired ObjectMapper json;@Autowired SiliconFlowClient speech;
    final HttpClient http=HttpClient.newHttpClient();
    static byte[] wav(int samples) {
        ByteBuffer b=ByteBuffer.allocate(44+samples*2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36+samples*2).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
        b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(samples*2);
        // PCM silence exercises format validation; never sent to a model as spoken input.
        return b.array();
    }
    String studio() {
        UUID id=UUID.randomUUID();String token=UUID.randomUUID().toString()+UUID.randomUUID();
        db.update("INSERT INTO crm.studio(id,name) VALUES (?,?)",id,"语音隔离验收");
        db.update("INSERT INTO crm.studio_access(token_hash,studio_id) VALUES (?,?)",AppSettings.hash(token),id);
        return token;
    }
    HttpResponse<String> upload(byte[] bytes,String token,boolean chunked,boolean missing) throws Exception {
        String boundary="test-wav-boundary";
        byte[] before=("--"+boundary+"\r\nContent-Disposition: form-data; name=\""+(missing?"other":"file")+
                "\"; filename=\"recording.wav\"\r\nContent-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] after=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
        ByteBuffer b=ByteBuffer.allocate(before.length+bytes.length+after.length).put(before).put(bytes).put(after);
        var publisher=chunked?HttpRequest.BodyPublishers.ofInputStream(()->new java.io.ByteArrayInputStream(b.array())):
                HttpRequest.BodyPublishers.ofByteArray(b.array());
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/v1/media/audio/transcriptions"))
                .header("Authorization","Bearer "+token).header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(publisher).build(),HttpResponse.BodyHandlers.ofString());
    }
    long count(String table){return db.queryForObject("SELECT count(*) FROM crm."+table,Long.class);}
    @Test void realHttpRejectsInvalidUploadsAndUnconfiguredAsrWithoutBusinessWrites() throws Exception {
        String token=studio();
        Map<String,Long> before=new HashMap<>();
        for(String table:List.of("contact","follow_up_log","follow_up_plan","business_event","command_receipt"))before.put(table,count(table));
        var valid=upload(wav(16000),token,false,false);
        assertEquals(503,valid.statusCode(),valid.body());
        assertEquals("ASR_NOT_CONFIGURED",json.readTree(valid.body()).path("code").asText());
        assertTrue(valid.headers().firstValue("X-Request-Id").isPresent());
        assertEquals(401,upload(wav(1000),"unauthorized",false,false).statusCode());
        assertEquals(400,upload(wav(1000),token,false,true).statusCode());
        assertEquals(400,upload("fake.wav".getBytes(StandardCharsets.UTF_8),token,false,false).statusCode());
        assertEquals(400,upload(Arrays.copyOf(wav(1000),100),token,false,false).statusCode());
        byte[] tooLong=wav(60*16000+1);
        var duration=upload(tooLong,token,false,false);assertEquals(400,duration.statusCode(),duration.body());
        assertEquals("AUDIO_TOO_LONG",json.readTree(duration.body()).path("code").asText());
        for(boolean chunked:List.of(false,true)) {
            var large=upload(new byte[WavAudio.MAX_BYTES+1],token,chunked,false);
            assertEquals(413,large.statusCode(),large.body());assertEquals("AUDIO_TOO_LARGE",json.readTree(large.body()).path("code").asText());
        }
        var requestLarge=upload(new byte[5*1024*1024+1],token,false,false);
        assertEquals(413,requestLarge.statusCode(),requestLarge.body());
        for(var entry:before.entrySet())assertEquals(entry.getValue(),count(entry.getKey()),entry.getKey());
    }
    @Test void actualWavStructureRejectsIncorrectEncodingAndChunkLengths() {
        assertDoesNotThrow(()->WavAudio.validate(wav(60*16000)));
        assertThrows(ApiException.class,()->WavAudio.validate(wav(0)));
        for(int offset:List.of(20,22,24,28,32,34,40)) {
            byte[] bytes=wav(1000);bytes[offset]^=1;
            assertThrows(ApiException.class,()->WavAudio.validate(bytes),"header offset "+offset);
        }
        byte[] unsigned=wav(1000);Arrays.fill(unsigned,16,20,(byte)0xff);
        assertThrows(ApiException.class,()->WavAudio.validate(unsigned));
        byte[] duplicate=wav(1000);System.arraycopy("fmt ".getBytes(StandardCharsets.US_ASCII),0,duplicate,36,4);
        assertThrows(ApiException.class,()->WavAudio.validate(duplicate));
    }
    @Test void rejectsMalformedOrEmptyTranscriptionEnvelopes() {
        for(String response:List.of("null","[]","{}","{\"text\":null}","{\"text\":42}","{\"text\":\"  \"}","not json",
                "{\"text\":\""+"x".repeat(10001)+"\"}")) {
            ApiException error=assertThrows(ApiException.class,()->speech.parseText(response));
            assertEquals(502,error.status);assertEquals("ASR_INVALID_RESPONSE",error.code);
        }
    }
}
