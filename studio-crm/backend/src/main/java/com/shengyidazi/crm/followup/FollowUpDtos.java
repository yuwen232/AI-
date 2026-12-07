package com.shengyidazi.crm.followup;

import java.time.*;
import java.util.UUID;

public final class FollowUpDtos {
    public record RecordInput(Long expectedVersion,OffsetDateTime occurredAt,String result,String status,
                              Boolean needsFollowUp,LocalDate nextFollowUpDate,UUID planId) {}
    public record Log(UUID id,UUID contactId,OffsetDateTime occurredAt,String result,String status,
                      boolean needsFollowUp,LocalDate nextFollowUpDate,UUID planId,OffsetDateTime confirmedAt) {}
    public record PlanInput(String brief,String style,String customStyle,UUID leadId,Long expectedVersion) {}
    public record ExtractInput(String text,String inputType,OffsetDateTime occurredAt,UUID leadId,Long expectedVersion) {}
    public record CoachingInput(String topic,String userText) {}
}
