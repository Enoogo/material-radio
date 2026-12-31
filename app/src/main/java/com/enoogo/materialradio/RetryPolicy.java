package com.enoogo.materialradio;

final class RetryPolicy {
    // A single drop uses the chosen interval. Do not spin on a dead link.
    static long delay(boolean delayed, int failures) {
        long base = delayed ? 5_000 : 0;
        if (failures <= 1) return base;
        return Math.max(base, Math.min(60_000, 1000L << Math.min(failures - 2, 6)));
    }
}
