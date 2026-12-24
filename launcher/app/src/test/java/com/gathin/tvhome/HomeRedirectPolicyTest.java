package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class HomeRedirectPolicyTest {
    @Test public void redirectsOnlyTheSelectedHomeAfterCooldown() {
        assertTrue(HomeRedirectPolicy.matches("google.home", "HomeActivity", "google.home", "HomeActivity", 1501));
        assertFalse(HomeRedirectPolicy.matches("google.home", "HomeActivity", "other", "HomeActivity", 1501));
        assertFalse(HomeRedirectPolicy.matches("google.home", "HomeActivity", "google.home", "SettingsActivity", 1501));
        assertFalse(HomeRedirectPolicy.matches("google.home", "HomeActivity", "google.home", "HomeActivity", 100));
        assertFalse(HomeRedirectPolicy.matches(null, "HomeActivity", "google.home", "HomeActivity", 1501));
    }
}
