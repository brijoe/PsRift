// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import java.util.Locale;

/** Schema1 cumulative native counters. Missing evidence is not interpreted as healthy zero. */
public final class NativeDiagnostics {
    private long[] latest;
    public synchronized void sample(long[] values){
        if(values==null||(values.length!=16&&values.length!=20)||values[0]<=0)return;
        if(values.length==20&&values[19]!=2)return;
        for(long value:values)if(value<0)return;
        latest=values.clone();
    }
    public synchronized long[] snapshot(){return latest==null?null:latest.clone();}
    public synchronized String format(boolean zh){
        if(latest==null)return zh?"音频诊断不可用":"Audio diagnostics unavailable";
        return (zh?"音频欠载 ":"Audio underruns ")+latest[1]+(zh?" 次 · 缺失 ":" · Missing ")+latest[2]+(zh?" 帧":" frames")+"\n"
            +(zh?"缓冲溢出 ":"Overflows ")+latest[3]+(zh?" 次 · 追赶跳过 ":" · Catch-up skipped ")+latest[5]+" ms\n"
            +(zh?"输入缓冲失败 音 / 视 ":"Input failures A / V ")+latest[7]+" / "+latest[11]+"\n"
            +(zh?"输入等待峰值 音 / 视 ":"Input wait max A / V ")+String.format(Locale.ROOT,"%.2f / %.2f ms",latest[9]/1000.0,latest[13]/1000.0)
            +(latest.length>=20?"\n"+(zh?"缓冲实验 静音帧 / 重缓冲 ":"Buffer experiment silence frames / rebuffers ")+latest[16]+" / "+latest[17]+" · "+latest[18]+" ms":"");
    }
}
