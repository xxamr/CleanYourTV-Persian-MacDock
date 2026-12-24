package com.gathin.tvhome;

/** Small, clock-injected policy for foreground update checks. */
final class AutomaticUpdatePolicy {
    static long delayUntilCheck(long elapsed, long nextCheckAt) {
        return nextCheckAt == 0 ? 3_000L : Math.max(0L, nextCheckAt - elapsed);
    }
    static boolean shouldNotify(long offered, long installed, long dismissed) {
        return offered > installed && offered != dismissed;
    }
}
