package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class AutomaticUpdatePolicyTest {
    @Test public void firstCheckIsDelayedAndSubsequentChecksRespectTheDeadline() {
        assertEquals(3000L, AutomaticUpdatePolicy.delayUntilCheck(12345, 0));
        assertEquals(500L, AutomaticUpdatePolicy.delayUntilCheck(1000, 1500));
        assertEquals(0L, AutomaticUpdatePolicy.delayUntilCheck(1501, 1500));
    }
    @Test public void onlyNewAndNotDismissedVersionsShow() {
        assertTrue(AutomaticUpdatePolicy.shouldNotify(15, 14, 13));
        assertFalse(AutomaticUpdatePolicy.shouldNotify(14, 14, -1));
        assertFalse(AutomaticUpdatePolicy.shouldNotify(13, 14, -1));
        assertFalse(AutomaticUpdatePolicy.shouldNotify(15, 14, 15));
        assertTrue(AutomaticUpdatePolicy.shouldNotify(16, 14, 15));
    }
}
