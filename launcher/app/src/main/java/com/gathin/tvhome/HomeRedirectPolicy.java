package com.gathin.tvhome;

final class HomeRedirectPolicy {
    private HomeRedirectPolicy() { }

    static boolean matches(String expectedPackage, String expectedClass, String actualPackage,
                           String actualClass, long elapsedSinceRedirect) {
        return expectedPackage != null && expectedClass != null && actualPackage != null && actualClass != null
                && expectedPackage.equals(actualPackage) && expectedClass.equals(actualClass)
                && elapsedSinceRedirect > 1500;
    }
}
