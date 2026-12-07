package com.shengyidazi.crm;

import com.fasterxml.jackson.databind.*;
import com.shengyidazi.crm.ai.*;
import com.shengyidazi.crm.api.ApiException;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class DraftValidatorTest {
    final ObjectMapper json=new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    final RelativeDateResolver dates=new RelativeDateResolver();
    final DraftValidator validator=new DraftValidator(json,dates);
    final OffsetDateTime occurred=OffsetDateTime.parse("2026-12-07T23:30:00+08:00");
    @Test void resolvesOnlyExplicitDates(){
        assertEquals(LocalDate.of(2026,12,8),dates.resolve("明天",occurred));
        assertEquals(LocalDate.of(2026,12,8),dates.resolve("明天跟进",occurred));
        assertEquals(LocalDate.of(2026,12,16),dates.resolve("下周三再联系",occurred));
        assertNull(dates.resolve("明天或后天联系",occurred));
        assertNull(dates.resolve("不是明天联系",occurred));
        assertEquals(LocalDate.of(2026,12,16),dates.resolve("下周三",occurred));
        assertNull(dates.resolve("过几天",occurred));assertNull(dates.resolve("12月8日",occurred));
        assertNull(dates.resolve("2026年2月31日",occurred));
        assertEquals(LocalDate.of(2026,12,8),dates.resolve("今天",OffsetDateTime.parse("2026-12-07T20:00:00Z")));
    }
    @Test void rejectsMissingEvidenceAndInjectedFields() throws Exception {
        JsonNode missing=json.readTree("{\"changes\":{\"displayName\":\"未出现\"},\"evidence\":[],\"questions\":[],\"dateText\":null}");
        assertThrows(ApiException.class,()->validator.extraction(missing,"用户的原文",occurred));
        JsonNode injected=json.readTree("{\"changes\":{\"studioId\":\"other\"},\"evidence\":[],\"questions\":[],\"dateText\":null}");
        assertEquals(502,assertThrows(ApiException.class,()->validator.extraction(injected,"用户的原文",occurred)).status);
        JsonNode fake=json.readTree("{\"changes\":{\"displayName\":\"虚构\"},\"evidence\":[{\"field\":\"displayName\",\"quote\":\"真实原文\"}],\"questions\":[],\"dateText\":null}");
        assertThrows(ApiException.class,()->validator.extraction(fake,"真实原文",occurred));
    }
    @Test void preservesUnknownAmountAndResolvesEvidenceDate() throws Exception {
        JsonNode candidate=json.readTree("{\"changes\":{\"displayName\":\"林女士\"},\"evidence\":[{\"field\":\"displayName\",\"quote\":\"林女士\"},{\"field\":\"dateText\",\"quote\":\"明天\"}],\"questions\":[\"预算待确认\"],\"dateText\":\"明天\"}");
        JsonNode result=validator.extraction(candidate,"林女士说预算2万左右，明天联系",occurred);
        assertFalse(result.path("changes").has("budgetAmount"));assertEquals("2026-12-08",result.path("changes").path("nextFollowUpDate").asText());
        assertTrue(result.path("changes").path("needsFollowUp").asBoolean());
        JsonNode amount=json.readTree("{\"changes\":{\"budgetAmount\":\"20000\"},\"evidence\":[{\"field\":\"budgetAmount\",\"quote\":\"20000左右\"}],\"questions\":[],\"dateText\":null}");
        assertThrows(ApiException.class,()->validator.extraction(amount,"预算20000左右",occurred));
    }
    @Test void rejectsWrongPlanShapeAndInventedEvidence() throws Exception {
        assertThrows(ApiException.class,()->validator.plan(json.readTree("{\"opening\":\"虚构\"}"),"真实资料"));
        JsonNode n=json.readTree("{\"opening\":\"开场\",\"questions\":[],\"baseApproach\":\"方向\",\"extendedApproach\":\"方向\",\"nextSteps\":[],\"evidence\":[\"不存在的客户案例\"],\"warnings\":[]}");
        assertThrows(ApiException.class,()->validator.plan(n,"真实资料"));
        assertThrows(ApiException.class,()->validator.coaching(json.readTree("{\"response\":\"回答\",\"questions\":false,\"warnings\":[]}")));
    }
    @Test void rejectsEmptyMalformedAndTruncatedModelEnvelopes() {
        DeepSeekClient client=new DeepSeekClient(null,json,null,null);
        assertThrows(ApiException.class,()->client.parseEnvelope("{\"choices\":[]}"));
        assertThrows(ApiException.class,()->client.parseEnvelope("{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{}\"}}]}"));
        assertThrows(ApiException.class,()->client.parseEnvelope("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"\"}}]}"));
        assertThrows(ApiException.class,()->client.parseEnvelope("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"not json\"}}]}"));
        assertThrows(ApiException.class,()->client.parseEnvelope("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{} {}\"}}]}"));
    }
}
