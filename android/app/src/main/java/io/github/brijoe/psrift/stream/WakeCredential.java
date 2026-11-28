// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Protocol credential parser; never logs the registration material. */
public final class WakeCredential {
    private WakeCredential() {}
    public static long parse(byte[] registration) {
        if (registration == null || registration.length != 16) throw new IllegalArgumentException("Invalid wake credential");
        int end = 0;
        while (end < registration.length && registration[end] != 0) end++;
        if (end == 0 || end > 16) throw new IllegalArgumentException("Invalid wake credential");
        long value = 0;
        for (int i = 0; i < end; i++) {
            int c = registration[i] & 255;
            int digit = c >= '0' && c <= '9' ? c-'0' : c >= 'a' && c <= 'f' ? c-'a'+10 : c >= 'A' && c <= 'F' ? c-'A'+10 : -1;
            if (digit < 0) throw new IllegalArgumentException("Invalid wake credential");
            value = (value << 4) | digit;
        }
        return value;
    }
}
