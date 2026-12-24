package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class UpdatePolicyTest {
    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    @Test public void onlyFixedHttpsArtifactAndValidHashAreAccepted() {
        assertTrue(UpdatePolicy.validMetadata(UpdatePolicy.APK_URL, HASH, 8));
        assertFalse(UpdatePolicy.validMetadata("http://sadnama.com/cleanyourtv.apk", HASH, 8));
        assertFalse(UpdatePolicy.validMetadata("https://sadnama.com/cleanyourtv.apk?x=1", HASH, 8));
        assertFalse(UpdatePolicy.validMetadata(UpdatePolicy.APK_URL, "bad", 8));
        assertFalse(UpdatePolicy.validMetadata(UpdatePolicy.APK_URL, HASH, 0));
    }
    @Test public void onlyMatchingSignerPackageAndStrictUpgradeAreAccepted() {
        assertTrue(UpdatePolicy.acceptCandidate("a", "a", 7, 8, 8, true));
        assertFalse(UpdatePolicy.acceptCandidate("a", "b", 7, 8, 8, true));
        assertFalse(UpdatePolicy.acceptCandidate("a", "a", 7, 8, 8, false));
        assertFalse(UpdatePolicy.acceptCandidate("a", "a", 8, 8, 8, true));
        assertFalse(UpdatePolicy.acceptCandidate("a", "a", 7, 9, 8, true));
    }
}
