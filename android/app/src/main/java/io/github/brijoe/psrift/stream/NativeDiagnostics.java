// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import java.util.Locale;

/** Schema1 cumulative native counters. Missing evidence is not interpreted as healthy zero. */
public final class NativeDiagnostics {
    private long[] latest, previous;
    private long observedAtMs=-1;
    public synchronized void sample(long[] values){sample(values,values!=null&&values.length>0?values[0]/1000:-1);}
    public synchronized void sample(long[] values,long localNowMs){
        if(values==null||(values.length!=16&&values.length!=20)||values[0]<=0)return;
        if(values.length==20&&values[19]!=2)return;
        for(long value:values)if(value<0)return;
        if(localNowMs<0)return;
        if(latest!=null&&values.length==latest.length&&values[0]==latest[0])return;
        previous=latest;
        if(previous!=null&&(values.length!=previous.length||values[0]<=previous[0]))previous=null;
        if(previous!=null)for(int i=1;i<16;i++)if(values[i]<previous[i]){previous=null;break;}
        latest=values.clone();observedAtMs=localNowMs;
    }
    public synchronized long[] snapshot(){return latest==null?null:latest.clone();}
    public synchronized boolean stale(long localNowMs){return latest==null||observedAtMs<0||localNowMs<observedAtMs||localNowMs-observedAtMs>2500;}
    public synchronized String format(boolean zh){return format(zh,observedAtMs);}
    public synchronized String format(boolean zh,long localNowMs){
        if(latest==null)return zh?"音频诊断不可用":"Audio diagnostics unavailable";
        if(stale(localNowMs))return zh?"音频诊断已过期 · 等待新数据":"Audio diagnostics stale · Waiting for fresh data";
        String interval=previous==null?(zh?"音频区间采样中":"Collecting audio interval"):
            (zh?"最近区间 欠载 ":"Latest interval underruns ")+(latest[1]-previous[1])+(zh?" 次 · 缺失 ":" · Missing ")+(latest[2]-previous[2])+(zh?" 帧":" frames");
        return interval+"\n"+(zh?"累计音频欠载 ":"Total audio underruns ")+latest[1]+(zh?" 次 · 缺失 ":" · Missing ")+latest[2]+(zh?" 帧":" frames")+"\n"
            +(zh?"缓冲溢出 ":"Overflows ")+latest[3]+(zh?" 次 · 追赶跳过 ":" · Catch-up skipped ")+latest[5]+" ms\n"
            +(zh?"输入缓冲失败 音 / 视 ":"Input failures A / V ")+latest[7]+" / "+latest[11]+"\n"
            +(zh?"输入等待峰值 音 / 视 ":"Input wait max A / V ")+String.format(Locale.ROOT,"%.2f / %.2f ms",latest[9]/1000.0,latest[13]/1000.0)
            +(latest.length>=20?"\n"+(zh?"缓冲实验 静音帧 / 重缓冲 ":"Buffer experiment silence frames / rebuffers ")+latest[16]+" / "+latest[17]+" · "+latest[18]+" ms":"");
    }
}
