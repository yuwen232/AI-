package com.shengyidazi.crm;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.config.AppSettings;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties="crm.protection.enabled=false")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CrmHttpIntegrationTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    static String persistedId;
    final HttpClient http=HttpClient.newHttpClient();
    final String token=System.getenv("STUDIO_ACCESS_TOKEN");
    record Reply(int status,JsonNode body) {}
    Reply call(String method,String path,Object body,String key,String auth) throws Exception {
        HttpRequest.Builder r=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/v1"+path)).timeout(Duration.ofSeconds(15));
        if(auth!=null)r.header("Authorization","Bearer "+auth);
        if(key!=null)r.header("Idempotency-Key",key);
        r.header("Content-Type","application/json");
        r.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        var response=http.send(r.build(),HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(),json.readTree(response.body()));
    }
    Reply call(String method,String path,Object body) throws Exception {return call(method,path,body,body==null?null:UUID.randomUUID().toString(),token);}
    Map<String,Object> input(String name) {
        Map<String,Object> n=new LinkedHashMap<>();n.put("displayName",name);n.put("service","UNKNOWN");n.put("status","PENDING_DISCUSSION");
        n.put("source","UNKNOWN");n.put("budgetAmount",null);n.put("notes","隔离库中的真实HTTP验收输入");n.put("needsFollowUp",false);n.put("nextFollowUpDate",null);return n;
    }
    void expect(int status,Reply reply){assertEquals(status,reply.status(),reply.body().toPrettyString());}
    long count(String table){return db.queryForObject("SELECT count(*) FROM crm."+table,Long.class);}
    @Test @Order(1) @DirtiesContext(methodMode=DirtiesContext.MethodMode.AFTER_METHOD)
    void realDatabaseHttpAndTransactions() throws Exception {
        expect(200,call("GET","/health",null,null,null));
        expect(401,call("GET","/leads",null,null,null));
        Reply empty=call("GET","/leads",null);expect(200,empty);
        assertEquals(0,empty.body.path("total").asInt());assertTrue(empty.body.path("items").isEmpty());assertEquals(0,count("contact"));
        var session=call("GET","/session",null);expect(200,session);assertFalse(session.body.path("aiConfigured").asBoolean());

        var n=input("HTTP验收客户");
        n.put("needsFollowUp",true);expect(400,call("POST","/leads",n));assertEquals(0,count("contact"));
        n.put("nextFollowUpDate",LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(1).toString());
        n.put("budgetAmount","-1");expect(400,call("POST","/leads",n));assertEquals(0,count("contact"));
        n.put("budgetAmount",null);n.put("unexpected","bad");expect(400,call("POST","/leads",n));n.remove("unexpected");
        String key=UUID.randomUUID().toString();
        Reply created=call("POST","/leads",n,key,token);expect(201,created);
        persistedId=created.body.path("id").asText();assertEquals(persistedId,created.body.path("contactId").asText());
        assertTrue(created.body.path("budgetAmount").isNull());assertEquals(1,created.body.path("version").asLong());
        expect(201,call("POST","/leads",n,key,token));assertEquals(1,count("contact"));assertEquals(1,count("business_event"));assertEquals(1,count("command_receipt"));
        var changed=new LinkedHashMap<>(n);changed.put("displayName","另一个输入");expect(409,call("POST","/leads",changed,key,token));
        expect(200,call("GET","/leads/"+persistedId,null));
        expect(400,call("PATCH","/leads/"+persistedId,Map.of("expectedVersion","1","changes",Map.of("notes","不能按字符串版本修改"))));
        expect(400,call("POST","/follow-up/plans",Map.of("brief",123,"style","CONSULTATIVE")));
        expect(400,call("POST","/leads/"+persistedId+"/follow-ups",Map.of("expectedVersion",1,"occurredAt",OffsetDateTime.now().toString(),
                "result","错误布尔类型","status","PENDING_REPLY","needsFollowUp","false")));
        assertEquals(1,count("contact"));assertEquals(0,count("follow_up_log"));
        assertEquals(1,call("GET","/leads?filter=DUE",null).body.path("total").asInt());
        assertEquals(1,call("GET","/leads?filter=NEEDS_FOLLOW_UP",null).body.path("total").asInt());
        expect(400,call("GET","/leads?limit=101",null));expect(400,call("GET","/leads?cursor=invalid",null));

        UUID other=UUID.randomUUID();String otherToken="other-isolated-studio-token-at-least-32";
        db.update("INSERT INTO crm.studio(id,name) VALUES (?,?)",other,"隔离测试另一空间");
        db.update("INSERT INTO crm.studio_access(token_hash,studio_id) VALUES (?,?)",AppSettings.hash(otherToken),other);
        expect(404,call("GET","/leads/"+persistedId,null,null,otherToken));
        expect(404,call("GET","/leads/"+persistedId+"/follow-ups",null,null,otherToken));
        assertEquals(0,call("GET","/integration/events",null,null,otherToken).body.path("items").size());
        expect(404,call("PATCH","/leads/"+persistedId,Map.of("expectedVersion",1,"changes",Map.of("notes","不能覆盖")),UUID.randomUUID().toString(),otherToken));
        expect(404,call("POST","/leads/drafts",Map.of("text","用户确认文字","inputType","TEXT","occurredAt",OffsetDateTime.now().toString(),"leadId",persistedId,"expectedVersion",1),null,otherToken));
        Reply ai=call("POST","/leads/drafts",Map.of("text","用户确认文字","inputType","TEXT","occurredAt",OffsetDateTime.now().toString()));
        expect(503,ai);assertEquals("AI_NOT_CONFIGURED",ai.body.path("code").asText());assertEquals(1,count("contact"));
        expect(503,call("POST","/follow-up/plans",Map.of("brief","实际已核对客户简况","style","CONSULTATIVE")));
        assertEquals(0,count("follow_up_plan"));

        Reply patch=call("PATCH","/leads/"+persistedId,Map.of("expectedVersion",1,"changes",Map.of("budgetAmount","12000.50","notes","原备注继续保留")));expect(200,patch);
        assertEquals("12000.50",patch.body.path("budgetAmount").asText());assertEquals(2,patch.body.path("version").asLong());
        Reply stale=call("PATCH","/leads/"+persistedId,Map.of("expectedVersion",1,"changes",Map.of("displayName","不应覆盖")));
        expect(409,stale);assertEquals(2,stale.body.path("details").path("currentVersion").asLong());
        assertEquals("HTTP验收客户",call("GET","/leads/"+persistedId,null).body.path("displayName").asText());
        long eventCount=count("business_event"),receiptCount=count("command_receipt");
        Map<String,Object> log=new LinkedHashMap<>();
        log.put("expectedVersion",2);log.put("occurredAt",OffsetDateTime.now().minusMinutes(5).toString());log.put("result","实际HTTP保存的第一次沟通");
        log.put("status","PENDING_REPLY");log.put("needsFollowUp",true);log.put("nextFollowUpDate",LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(2).toString());
        log.put("planId",UUID.randomUUID().toString());
        expect(404,call("POST","/leads/"+persistedId+"/follow-ups",log));assertEquals(0,count("follow_up_log"));
        assertEquals(eventCount,count("business_event"));assertEquals(receiptCount,count("command_receipt"));
        assertEquals(2,call("GET","/leads/"+persistedId,null).body.path("version").asLong());
        log.remove("planId");String logKey=UUID.randomUUID().toString();
        // Inject a real PostgreSQL failure after the contact UPDATE, without replacing any repository.
        db.execute("CREATE FUNCTION crm.reject_test_log() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'isolated fault injection'; END; $$");
        db.execute("CREATE TRIGGER reject_test_log BEFORE INSERT ON crm.follow_up_log FOR EACH ROW EXECUTE FUNCTION crm.reject_test_log()");
        try{
            expect(503,call("POST","/leads/"+persistedId+"/follow-ups",log,logKey,token));
            assertEquals(2,call("GET","/leads/"+persistedId,null).body.path("version").asLong());
            assertEquals(0,count("follow_up_log"));assertEquals(eventCount,count("business_event"));assertEquals(receiptCount,count("command_receipt"));
        }finally{
            db.execute("DROP TRIGGER reject_test_log ON crm.follow_up_log");
            db.execute("DROP FUNCTION crm.reject_test_log()");
        }
        Reply recorded=call("POST","/leads/"+persistedId+"/follow-ups",log,logKey,token);expect(201,recorded);
        expect(201,call("POST","/leads/"+persistedId+"/follow-ups",log,logKey,token));assertEquals(1,count("follow_up_log"));
        assertEquals(3,recorded.body.path("lead").path("version").asLong());assertEquals("原备注继续保留",recorded.body.path("lead").path("notes").asText());
        assertEquals(0,call("GET","/leads?filter=DUE",null).body.path("total").asInt());
        log.put("expectedVersion",3);log.put("result","第二次沟通仍保留第一次记录");log.put("status","WON");
        expect(201,call("POST","/leads/"+persistedId+"/follow-ups",log));
        assertEquals(2,call("GET","/leads/"+persistedId+"/follow-ups",null).body.path("total").asInt());
        assertEquals(0,call("GET","/leads?filter=NEEDS_FOLLOW_UP",null).body.path("total").asInt());
        assertEquals(0,call("GET","/leads?filter=DUE",null).body.path("total").asInt());
        assertEquals(2,count("follow_up_log"));
        var history=call("GET","/leads/"+persistedId+"/follow-ups?limit=1",null).body;
        assertEquals(1,history.path("items").size());assertFalse(history.path("nextCursor").isNull());
        assertEquals(1,call("GET","/leads/"+persistedId+"/follow-ups?limit=1&cursor="+URLEncoder.encode(history.path("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8),null).body.path("items").size());

        // Concurrent real HTTP requests with the same key produce one committed customer.
        String concurrentKey=UUID.randomUUID().toString();var concurrentInput=input("并发HTTP验收");
        ExecutorService executor=Executors.newFixedThreadPool(4);
        try{
            List<Future<Reply>> futures=new ArrayList<>();
            for(int i=0;i<4;i++)futures.add(executor.submit(()->call("POST","/leads",concurrentInput,concurrentKey,token)));
            Set<String> ids=new HashSet<>();
            for(var future:futures){Reply reply=future.get(20,TimeUnit.SECONDS);expect(201,reply);ids.add(reply.body.path("id").asText());}
            assertEquals(1,ids.size());assertEquals(2,count("contact"));
        }finally{executor.shutdownNow();}
        Reply page1=call("GET","/leads?limit=1",null);assertEquals(1,page1.body.path("items").size());
        String cursor=URLEncoder.encode(page1.body.path("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8);
        Reply page2=call("GET","/leads?limit=1&cursor="+cursor,null);assertEquals(1,page2.body.path("items").size());
        assertNotEquals(page1.body.path("items").get(0).path("id").asText(),page2.body.path("items").get(0).path("id").asText());
        expect(400,call("GET","/leads?filter=WON&cursor="+cursor,null));
        List<LocalDate> expectedDates=List.of(LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(3),
                LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(1),LocalDate.now(ZoneId.of("Asia/Shanghai")));
        for(LocalDate date:expectedDates){
            var dueInput=input("到期分页验收"+date);dueInput.put("needsFollowUp",true);dueInput.put("nextFollowUpDate",date.toString());
            expect(201,call("POST","/leads",dueInput));
        }
        List<LocalDate> seenDates=new ArrayList<>();String dueCursor=null;
        do{
            var page=call("GET","/leads?filter=DUE&limit=1"+(dueCursor==null?"":"&cursor="+URLEncoder.encode(dueCursor,java.nio.charset.StandardCharsets.UTF_8)),null).body;
            assertEquals(3,page.path("total").asInt());assertEquals(1,page.path("items").size());
            seenDates.add(LocalDate.parse(page.path("items").get(0).path("nextFollowUpDate").asText()));
            dueCursor=page.path("nextCursor").isNull()?null:page.path("nextCursor").asText();
        }while(dueCursor!=null);
        assertEquals(expectedDates,seenDates);
        Reply events=call("GET","/integration/events?limit=100",null);expect(200,events);
        assertEquals(count("business_event"),events.body.path("items").size());
        long sequence=events.body.path("nextSequence").asLong();
        assertEquals(0,call("GET","/integration/events?afterSequence="+sequence,null).body.path("items").size());
        assertEquals(0,call("GET","/leads?q=%25",null).body.path("total").asLong());
    }
    @Test @Order(2)
    void persistedAfterApplicationRestart() throws Exception {
        assertNotNull(persistedId);
        Reply saved=call("GET","/leads/"+persistedId,null);expect(200,saved);
        assertEquals("WON",saved.body.path("status").asText());assertEquals(4,saved.body.path("version").asLong());
        assertEquals("原备注继续保留",saved.body.path("notes").asText());
        assertEquals(2,call("GET","/leads/"+persistedId+"/follow-ups",null).body.path("total").asLong());
    }
}
