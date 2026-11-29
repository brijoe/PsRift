// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;

/** Reported codec capability only; not proof of successful decode or low latency. */
public final class VideoCodecSupport {
    private VideoCodecSupport(){}
    public static boolean supportsHevc(int width,int height,int fps){
        try {
            for(MediaCodecInfo codec:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if(codec.isEncoder())continue;
                if(Build.VERSION.SDK_INT>=29&&!codec.isHardwareAccelerated())continue;
                for(String type:codec.getSupportedTypes()) {
                    if(!"video/hevc".equalsIgnoreCase(type))continue;
                    MediaCodecInfo.VideoCapabilities video=codec.getCapabilitiesForType(type).getVideoCapabilities();
                    if(video!=null&&video.areSizeAndRateSupported(width,height,fps))return true;
                }
            }
        } catch(RuntimeException ignored) { /* Unavailable must never become a positive capability. */ }
        return false;
    }
}
