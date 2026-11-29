// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Immutable resolved request. Never labels requested parameters as measured performance. */
public final class StreamSettings {
    public final String preset,codec,displayMode,statsMode;
    public final int width,height,fps,bitrateKbps;
    public final boolean bitrateAuto;
    public StreamSettings(String preset,int customHeight,int customFps,boolean auto,int customBitrate,String codec,String displayMode,String statsMode){
        this.preset="CUSTOM".equals(preset)?"CUSTOM":StreamProfile.fromPreference(preset).name();
        if("CUSTOM".equals(this.preset)){
            height=validHeight(customHeight);width=height==360?640:height==540?960:height==720?1280:1920;
            fps=customFps==30?30:60;bitrateAuto=auto;
            bitrateKbps=auto?recommendedBitrate(height):Math.max(2000,Math.min(100000,customBitrate));
        }else{
            StreamProfile p=StreamProfile.fromPreference(this.preset);height=p.height;width=p.width;fps=p.fps;bitrateKbps=p.bitrateKbps;bitrateAuto=false;
        }
        this.codec="H265".equals(codec)?"H265":"H264";
        this.displayMode="FILL".equals(displayMode)?"FILL":"STRETCH".equals(displayMode)?"STRETCH":"FIT";
        this.statsMode="DETAIL".equals(statsMode)?"DETAIL":"SIMPLE";
    }
    public static int validHeight(int value){return value==360||value==540||value==720||value==1080?value:1080;}
    /** Matches Chiaki native preset bitrate; not adaptive throughput control. */
    public static int recommendedBitrate(int height){return height==360?2000:height==540?6000:height==720?10000:15000;}
    public String detail(boolean zh){return width+" × "+height+" · "+fps+" fps · "+String.format(java.util.Locale.ROOT,"%.1f",bitrateKbps/1000.0)+" Mbps · "+codec+(zh?" 目标":" target");}
}
