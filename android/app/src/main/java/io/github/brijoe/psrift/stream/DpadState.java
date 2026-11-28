// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import java.util.HashMap;
import java.util.Map;

/** Chiaki button bits. Key and HAT sources are independent until the final snapshot. */
public final class DpadState {
    public static final int LEFT = 1 << 4;
    public static final int RIGHT = 1 << 5;
    public static final int UP = 1 << 6;
    public static final int DOWN = 1 << 7;
    public static final int MASK = LEFT | RIGHT | UP | DOWN;
    private final Map<Integer, Integer> keys = new HashMap<>();
    private final Map<Integer, Integer> hats = new HashMap<>();

    public void key(int deviceId, int mask, boolean down) {
        mask &= MASK;
        int value = keys.getOrDefault(deviceId, 0);
        value = down ? value | mask : value & ~mask;
        if (value == 0) keys.remove(deviceId); else keys.put(deviceId, value);
    }
    public void hat(int deviceId, float x, float y) {
        int value = hatBits(x, y);
        if (value == 0) hats.remove(deviceId); else hats.put(deviceId, value);
    }
    public int buttons() {
        int result = 0;
        for (int value : keys.values()) result |= value;
        for (int value : hats.values()) result |= value;
        return result;
    }
    public void removeDevice(int deviceId) { keys.remove(deviceId); hats.remove(deviceId); }
    public void clear() { keys.clear(); hats.clear(); }
    public static int hatBits(float x, float y) {
        int bits = 0;
        if (Float.isFinite(x)) {
            if (x < -0.5f) bits |= LEFT;
            else if (x > 0.5f) bits |= RIGHT;
        }
        if (Float.isFinite(y)) {
            if (y < -0.5f) bits |= UP;
            else if (y > 0.5f) bits |= DOWN;
        }
        return bits;
    }
}
