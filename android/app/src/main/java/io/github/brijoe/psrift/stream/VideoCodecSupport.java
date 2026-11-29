// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;

/** Reported codec capability only; not proof of successful decode or low latency. */
public final class VideoCodecSupport {
    private VideoCodecSupport(){}
    public static boolean supportsHevc(int width,int height,int fps){
        if(width<=0||height<=0||fps<=0)return false;
        final MediaCodecInfo[] codecs;
        try { codecs=new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos(); }
        catch(RuntimeException unavailable){return false;}
        for(MediaCodecInfo codec:codecs) {
            if(codec==null)continue;
            try {
                if(codec.isEncoder())continue;
                if(Build.VERSION.SDK_INT>=29&&!codec.isHardwareAccelerated())continue;
                for(String type:codec.getSupportedTypes()) {
                    if(!"video/hevc".equalsIgnoreCase(type))continue;
                    MediaCodecInfo.VideoCapabilities video=codec.getCapabilitiesForType(type).getVideoCapabilities();
                    if(video!=null&&video.areSizeAndRateSupported(width,height,fps))return true;
                }
            } catch(RuntimeException ignored) { /* A broken candidate does not hide later valid decoders. */ }
        }
        return false;
    }
}
