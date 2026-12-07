package com.shengyidazi.app.aigc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class MockGenerationTimelineTest {
    @Test public void advancesWithoutFakePercentage() {
        assertEquals(MockGenerationTimeline.Stage.QUEUED, MockGenerationTimeline.stageAt(0));
        assertEquals(MockGenerationTimeline.Stage.STORYBOARDING, MockGenerationTimeline.stageAt(4000));
        assertEquals(MockGenerationTimeline.Stage.READY, MockGenerationTimeline.stageAt(8000));
        assertTrue(MockGenerationTimeline.isTerminal(MockGenerationTimeline.Stage.READY));
    }
}
