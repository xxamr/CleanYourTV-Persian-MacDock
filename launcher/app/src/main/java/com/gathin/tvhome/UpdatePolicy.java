package com.gathin.tvhome;

final class UpdatePolicy {
    static final String APK_URL = "https://sadnama.com/cleanyourtv.apk";
    static boolean validMetadata(String url, String sha256, long version) {
        return APK_URL.equals(url) && sha256 != null && sha256.matches("(?i)[0-9a-f]{64}") && version > 0;
    }
    static boolean acceptCandidate(String installedPackage, String candidatePackage, long installedVersion,
                                   long candidateVersion, long expectedVersion, boolean sameSigner) {
        return installedPackage != null && installedPackage.equals(candidatePackage) && sameSigner
                && candidateVersion == expectedVersion && candidateVersion > installedVersion;
    }
}
