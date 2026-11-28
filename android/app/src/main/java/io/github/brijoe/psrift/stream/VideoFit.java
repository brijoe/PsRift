// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Integer fit-inside bounds; never crop or stretch a 16:9 stream. */
public final class VideoFit {
    private VideoFit() {}
    public static int[] inside(int width,int height) {
        if(width<=0||height<=0)return new int[]{0,0};
        if((long)width*9>(long)height*16)return new int[]{Math.max(1,(int)((long)height*16/9)),height};
        return new int[]{width,Math.max(1,(int)((long)width*9/16))};
    }
}
