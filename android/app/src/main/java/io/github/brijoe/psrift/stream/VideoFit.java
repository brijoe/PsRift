// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Display-only 16:9 Surface bounds; never changes encoded stream dimensions. */
public final class VideoFit {
    private VideoFit() {}
    public static int[] inside(int width,int height) { return forMode(width,height,"FIT"); }
    public static int[] forMode(int width,int height,String mode) {
        if(width<=0||height<=0)return new int[]{0,0};
        if("STRETCH".equals(mode))return new int[]{width,height};
        boolean wide=(long)width*9>(long)height*16;
        if("FILL".equals(mode)) {
            // Round up the covering edge: a fractional pixel must never expose a gap.
            if(wide)return new int[]{width,ceilBound((long)width*9,16)};
            return new int[]{ceilBound((long)height*16,9),height};
        }
        // Unknown preference values deliberately fall back to the non-cropping mode.
        if(wide)return new int[]{Math.max(1,(int)((long)height*16/9)),height};
        return new int[]{width,Math.max(1,(int)((long)width*9/16))};
    }
    private static int ceilBound(long numerator,int denominator) {
        return (int)Math.min(Integer.MAX_VALUE,Math.max(1,(numerator+denominator-1)/denominator));
    }
}
