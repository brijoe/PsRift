// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import java.util.Locale;

/** UI-only telemetry from one native stats reader. Not an end-to-end latency measurement. */
public final class StreamTelemetry {
    private final int targetFps;
    public StreamTelemetry(){this(60);}
    public StreamTelemetry(int targetFps){this.targetFps=targetFps==30?30:60;}
    public static final class Snapshot {
        public final double fps, bitrateMbps, lossPercent, connectionRttMs, decodeAvgMs, decodeMaxMs, frameGapMs, audioBufferMs;
        public final boolean stale;
        public final long samples, durationMs;
        public final String grade;
        private Snapshot(StreamTelemetry t, long now) {
            stale = t.samples == 0 || now < t.lastAt || now-t.lastAt > 2500;
            samples = t.samples;
            durationMs = t.samples < 2 ? 0 : Math.max(0,t.lastAt-t.firstAt);
            fps = stale ? Double.NaN : t.fps;
            bitrateMbps = stale ? Double.NaN : t.bitrateMbps;
            lossPercent = stale ? Double.NaN : t.lossPercent;
            connectionRttMs = stale ? Double.NaN : t.connectionRttMs;
            decodeAvgMs = stale ? Double.NaN : t.decodeAvgMs;
            decodeMaxMs = stale ? Double.NaN : t.decodeMaxMs;
            frameGapMs = stale ? Double.NaN : t.frameGapMs;
            audioBufferMs = stale ? Double.NaN : t.audioBufferMs;
            if(stale) grade="stale";
            else if(samples<6 || !Double.isFinite(fps) || !Double.isFinite(lossPercent) || !Double.isFinite(decodeAvgMs)) grade="collecting";
            else if(fps<t.targetFps*.75 || lossPercent>3 || decodeAvgMs>1500.0/t.targetFps || (Double.isFinite(frameGapMs)&&frameGapMs>150)) grade="poor";
            else if(fps<t.targetFps*(55.0/60) || lossPercent>1 || decodeAvgMs>1000.2/t.targetFps || (Double.isFinite(frameGapMs)&&frameGapMs>80)) grade="watch";
            else grade="stable";
        }
    }
    private long samples,firstAt,lastAt,lastFrames=-1;
    private double fps=Double.NaN,bitrateMbps=Double.NaN,lossPercent=Double.NaN,connectionRttMs=Double.NaN,decodeAvgMs=Double.NaN,decodeMaxMs=Double.NaN,frameGapMs=Double.NaN,audioBufferMs=Double.NaN;
    private double fpsTotal,bitrateTotal,lossTotal,decodeTotal;
    private long fpsSamples,bitrateSamples,lossSamples,decodeSamples;
    private double minFps=Double.POSITIVE_INFINITY,maxFps=Double.NEGATIVE_INFINITY,maxLoss=0,maxDecode=0,maxGap=0;

    public synchronized void sample(long nowMs,float bitrate,float lossRatio,float rtt,long renderedFrames,float avgDecode,float peakDecode,float gap,float audio) {
        if(samples>0 && nowMs<=lastAt)return;
        long elapsed=samples==0?0:nowMs-lastAt;
        fps=elapsed>0 && elapsed<=2500 && lastFrames>=0 && renderedFrames>=lastFrames ? (renderedFrames-lastFrames)*1000.0/elapsed : Double.NaN;
        // Decoder reports frames released for display, not display refresh or game-engine fps.
        if(fps>240)fps=Double.NaN;
        bitrateMbps=positive(bitrate);
        lossPercent=Float.isFinite(lossRatio)&&lossRatio>=0&&lossRatio<=1?lossRatio*100.0:Double.NaN;
        connectionRttMs=rtt>0?positive(rtt):Double.NaN;
        decodeAvgMs=positive(avgDecode);decodeMaxMs=positive(peakDecode);frameGapMs=positive(gap);audioBufferMs=positive(audio);
        if(renderedFrames<=0){
            fps=Double.NaN;bitrateMbps=Double.NaN;lossPercent=Double.NaN;
            decodeAvgMs=Double.NaN;decodeMaxMs=Double.NaN;frameGapMs=Double.NaN;audioBufferMs=Double.NaN;
        }
        if(samples==0)firstAt=nowMs;
        samples++;lastAt=nowMs;lastFrames=renderedFrames>=0?renderedFrames:-1;
        if(Double.isFinite(fps)){fpsSamples++;fpsTotal+=fps;minFps=Math.min(minFps,fps);maxFps=Math.max(maxFps,fps);}
        if(Double.isFinite(bitrateMbps)){bitrateSamples++;bitrateTotal+=bitrateMbps;}
        if(Double.isFinite(lossPercent)){lossSamples++;lossTotal+=lossPercent;maxLoss=Math.max(maxLoss,lossPercent);}
        if(Double.isFinite(decodeAvgMs)){decodeSamples++;decodeTotal+=decodeAvgMs;}
        if(Double.isFinite(decodeMaxMs))maxDecode=Math.max(maxDecode,decodeMaxMs);
        if(Double.isFinite(frameGapMs))maxGap=Math.max(maxGap,frameGapMs);
    }
    private static double positive(float value){return Float.isFinite(value)&&value>=0?value:Double.NaN;}
    public synchronized Snapshot snapshot(long nowMs){return new Snapshot(this,nowMs);}
    public synchronized String format(boolean zh,long nowMs){
        Snapshot s=snapshot(nowMs);
        String state=s.grade.equals("stable")?(zh?"当前平稳":"Currently stable"):s.grade.equals("watch")?(zh?"注意波动":"Watch fluctuations"):s.grade.equals("poor")?(zh?"性能波动":"Performance fluctuating"):s.grade.equals("stale")?(zh?"数据未更新":"Stats unavailable"):zh?"采样中":"Collecting";
        return state+"  ·  "+number(s.bitrateMbps,1)+" Mbps  ·  "+number(s.fps,1)+" fps\n"
            +(zh?"连接 RTT ":"Connection RTT ")+number(s.connectionRttMs,1)+" ms  ·  "+(zh?"丢包 ":"Loss ")+number(s.lossPercent,2)+"%\n"
            +(zh?"解码 平均 / 峰值 ":"Decode avg / peak ")+number(s.decodeAvgMs,1)+" / "+number(s.decodeMaxMs,1)+" ms\n"
            +(zh?"帧间隔峰值 ":"Peak frame gap ")+number(s.frameGapMs,1)+" ms  ·  "+(zh?"音频缓冲低位 ":"Audio low water ")+number(s.audioBufferMs,1)+" ms";
    }
    public synchronized String summary(boolean zh,long nowMs){
        return (zh?"采样时长 ":"Sample duration ")+number(samples<2?0:(lastAt-firstAt)/1000.0,1)+" s · "+samples+" samples\n"
            +(zh?"渲染 fps 平均 / 最低 / 最高 ":"Rendered fps mean / min / max ")+number(mean(fpsTotal,fpsSamples),1)+" / "+number(minFps,1)+" / "+number(maxFps,1)+"\n"
            +(zh?"码率平均 ":"Mean bitrate ")+number(mean(bitrateTotal,bitrateSamples),2)+" Mbps\n"
            +(zh?"采样区间丢包平均 / 峰值 ":"Interval loss mean / peak ")+number(mean(lossTotal,lossSamples),3)+" / "+number(lossSamples>0?maxLoss:Double.NaN,3)+"%\n"
            +(zh?"解码平均 / 峰值 ":"Decode mean / peak ")+number(mean(decodeTotal,decodeSamples),2)+" / "+number(decodeSamples>0?maxDecode:Double.NaN,2)+" ms\n"
            +(zh?"帧间隔峰值 ":"Peak frame gap ")+number(samples>0?maxGap:Double.NaN,1)+" ms\n"
            +(zh?"RTT为连接时测量，不是端到端延迟。":"RTT is measured at connect time, not end-to-end latency.");
    }
    private static double mean(double total,long count){return count>0?total/count:Double.NaN;}
    private static String number(double value,int decimals){return Double.isFinite(value)?String.format(Locale.ROOT,"%."+decimals+"f",value):"—";}
}
