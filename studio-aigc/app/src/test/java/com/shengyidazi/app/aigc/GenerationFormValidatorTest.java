package com.shengyidazi.app.aigc;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;
import java.util.Set;
import org.junit.Test;

public class GenerationFormValidatorTest {
    @Test public void acceptsSupportedDefaultForm() {
        assertTrue(GenerationFormValidator.validate(Set.of("婚礼策划"), Set.of("小红书"),
                "纪实风", "80 人晚宴", 0).isEmpty());
    }
    @Test public void requiresServiceAndPlatform() {
        assertEquals(2, GenerationFormValidator.validate(Set.of(), Set.of(),
                "纪实风", "", 0).size());
    }
    @Test public void rejectsTooManyAssets() {
        assertTrue(GenerationFormValidator.validate(Set.of("婚礼策划"), Set.of("小红书"),
                "纪实风", "", 11).containsKey("assets"));
    }
}
