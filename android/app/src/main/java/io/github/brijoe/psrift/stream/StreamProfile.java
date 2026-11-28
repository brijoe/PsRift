// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Single source for requested video settings, never measured throughput or rendered fps. */
public enum StreamProfile {
    SMOOTH(1280,720,60,10000),
    BALANCED(1920,1080,60,15000),
    SHARP(1920,1080,60,25000);
    public final int width,height,fps,bitrateKbps;
    StreamProfile(int width,int height,int fps,int bitrateKbps){this.width=width;this.height=height;this.fps=fps;this.bitrateKbps=bitrateKbps;}
    public static StreamProfile fromPreference(String value){
        for(StreamProfile profile:values())if(profile.name().equals(value))return profile;
        return BALANCED;
    }
    public String label(boolean zh){
        return height+"p · "+(this==SHARP?(zh?"高码率":"High bitrate"):(zh?"标准码率":"Standard bitrate"));
    }
    public String detail(boolean zh){
        return width+" × "+height+" · "+fps+" fps · "+(bitrateKbps/1000)+" Mbps"+(zh?" 目标":" target");
    }
}
