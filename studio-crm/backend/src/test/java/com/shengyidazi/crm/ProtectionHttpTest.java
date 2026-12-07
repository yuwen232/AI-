package com.shengyidazi.crm;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.config.AppSettings;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.sql.DataSource;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.io.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "crm.protection.studio-burst=3","crm.protection.studio-per-second=0.001"})
class ProtectionHttpTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;@Autowired DataSource datasource;@Autowired ObjectMapper json;
    final HttpClient http=HttpClient.newHttpClient();
    String studio() {
        UUID id=UUID.randomUUID();String token=UUID.randomUUID().toString()+UUID.randomUUID();
        db.update("INSERT INTO crm.studio(id,name) VALUES (?,?)",id,"保护机制隔离验收");
        db.update("INSERT INTO crm.studio_access(token_hash,studio_id) VALUES (?,?)",AppSettings.hash(token),id);
        return token;
    }
    HttpResponse<String> request(String method,String path,String body,String auth,boolean chunked,String type) throws Exception {
        HttpRequest.Builder b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/v1"+path)).timeout(Duration.ofSeconds(15))
                .header("Authorization","Bearer "+auth).header("Idempotency-Key",UUID.randomUUID().toString()).header("Content-Type",type);
        byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        b.method(method,chunked?HttpRequest.BodyPublishers.ofInputStream(()->new ByteArrayInputStream(bytes)):HttpRequest.BodyPublishers.ofByteArray(bytes));
        return http.send(b.build(),HttpResponse.BodyHandlers.ofString());
    }
    HttpResponse<String> call(String method,String path,String body,String token) throws Exception {return request(method,path,body,token,false,"application/json");}
    long count(String table){return db.queryForObject("SELECT count(*) FROM crm."+table,Long.class);}
    @Test void limitsAreRealHttpAndWritesRollbackAfterRealLockTimeout() throws Exception {
        String token=studio();
        for(int i=0;i<3;i++)assertEquals(200,call("GET","/session","",token).statusCode());
        var denied=call("GET","/session","",token);assertEquals(429,denied.statusCode());
        assertTrue(Integer.parseInt(denied.headers().firstValue("Retry-After").orElseThrow())>0);
        assertEquals("RATE_LIMITED",json.readTree(denied.body()).path("code").asText());
        assertTrue(denied.headers().firstValue("X-Request-Id").isPresent());
        assertEquals(200,call("GET","/session","",studio()).statusCode());
        for(boolean chunked:List.of(false,true)){
            var oversize=request("POST","/leads"," ".repeat(65537),studio(),chunked,"application/json");
            assertEquals(413,oversize.statusCode(),oversize.body());
            assertEquals("PAYLOAD_TOO_LARGE",json.readTree(oversize.body()).path("code").asText());
        }
        String boundary="isolation-boundary";
        String multipart="--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"large.png\"\r\nContent-Type: image/png\r\n\r\n"
                +"x".repeat(4*1024*1024+1)+"\r\n--"+boundary+"--\r\n";
        var large=request("POST","/media/images/analyze",multipart,studio(),true,"multipart/form-data; boundary="+boundary);
        assertEquals(413,large.statusCode(),large.body());assertEquals("PAYLOAD_TOO_LARGE",json.readTree(large.body()).path("code").asText());
        String invalid="--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fake.png\"\r\nContent-Type: image/png\r\n\r\nnot png\r\n--"+boundary+"--\r\n";
        assertEquals(400,request("POST","/media/images/analyze",invalid,studio(),false,"multipart/form-data; boundary="+boundary).statusCode());
        String lockToken=studio();
        String input="{\"displayName\":\"真实锁等待验收\",\"service\":\"UNKNOWN\",\"source\":\"UNKNOWN\",\"status\":\"PENDING_DISCUSSION\",\"notes\":\"\",\"needsFollowUp\":false}";
        var create=call("POST","/leads",input,lockToken);assertEquals(201,create.statusCode(),create.body());
        String id=json.readTree(create.body()).path("id").asText();
        long events=count("business_event"),receipts=count("command_receipt");
        assertEquals("3s",db.queryForObject("SHOW lock_timeout",String.class));
        assertEquals("8s",db.queryForObject("SHOW statement_timeout",String.class));
        try(var connection=datasource.getConnection()) {
            connection.setAutoCommit(false);
            try(var statement=connection.prepareStatement("SELECT id FROM crm.contact WHERE id=? FOR UPDATE")) {
                statement.setObject(1,UUID.fromString(id));statement.executeQuery().close();
            }
            long start=System.nanoTime();
            var update=call("PATCH","/leads/"+id,"{\"expectedVersion\":1,\"changes\":{\"notes\":\"不应部分保存\"}}",lockToken);
            assertEquals(503,update.statusCode(),update.body());
            double seconds=(System.nanoTime()-start)/1e9;assertTrue(seconds>=2.5 && seconds<7,"Actual lock wait: "+seconds);
            connection.rollback();
        }
        assertEquals(1,db.queryForObject("SELECT version FROM crm.contact WHERE id=?",Long.class,UUID.fromString(id)));
        assertEquals("",db.queryForObject("SELECT notes FROM crm.contact WHERE id=?",String.class,UUID.fromString(id)));
        assertEquals(events,count("business_event"));assertEquals(receipts,count("command_receipt"));
    }
}
