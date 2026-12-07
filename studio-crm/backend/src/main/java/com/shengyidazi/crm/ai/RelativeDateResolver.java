package com.shengyidazi.crm.ai;

import org.springframework.stereotype.Component;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.regex.*;

@Component
public class RelativeDateResolver {
    public LocalDate resolve(String text,OffsetDateTime occurredAt) {
        if(text==null || text.isBlank()) return null;
        LocalDate today=occurredAt.atZoneSameInstant(ZoneId.of("Asia/Shanghai")).toLocalDate();
        // Models retain the original action verb in dateText, e.g. "明天跟进".
        // Only remove a terminal follow-up verb; ambiguous date phrases remain unknown.
        String s=text.trim().replaceFirst("\\s*(?:再)?(?:跟进|联系|回访|沟通)$","").trim();
        if(s.equals("今天")) return today;
        if(s.equals("明天")) return today.plusDays(1);
        if(s.equals("后天")) return today.plusDays(2);
        try { return LocalDate.parse(s); } catch(Exception ignored) {}
        Matcher m=Pattern.compile("^(本周|这周|下周)([一二三四五六日天])$").matcher(s);
        if(m.matches()) {
            int day="一二三四五六日".indexOf(m.group(2).replace('天','日'))+1;
            LocalDate monday=today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            return monday.plusDays(day-1+(m.group(1).equals("下周")?7:0));
        }
        m=Pattern.compile("^(\\d{4})年(\\d{1,2})月(\\d{1,2})日?$").matcher(s);
        if(m.matches()) {
            try { return LocalDate.of(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3))); }
            catch(Exception ignored) {}
        }
        // Missing year or vague expressions remain unknown for user review.
        return null;
    }
}
