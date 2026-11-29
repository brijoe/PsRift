package io.github.brijoe.psrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import io.github.brijoe.psrift.stream.ConsoleStore;
import io.github.brijoe.psrift.stream.RealStreamActivity;
import io.github.brijoe.psrift.stream.StreamTelemetry;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

/** User-authorized passive stream benchmark: never sends gameplay input or console rest. */
public final class StreamPerformanceChecks extends Instrumentation {
    private int seconds=180;
    @Override public void onCreate(Bundle args){super.onCreate(args);if(args!=null)try{seconds=Math.max(30,Math.min(300,Integer.parseInt(args.getString("seconds","180"))));}catch(Exception ignored){}start();}
    private Object field(Activity a,String name)throws Exception{Field f=RealStreamActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(a);}
    private static Object metric(double value){return Double.isFinite(value)?value:JSONObject.NULL;}
    private String nativeFingerprint()throws Exception {
        java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
        try(java.util.zip.ZipFile apk=new java.util.zip.ZipFile(getTargetContext().getApplicationInfo().sourceDir)){
            java.util.zip.ZipEntry entry=apk.getEntry("lib/arm64-v8a/libchiaki-jni.so");
            if(entry==null)return "unavailable";
            try(java.io.InputStream in=apk.getInputStream(entry)){byte[] buffer=new byte[65536];int count;while((count=in.read(buffer))!=-1)digest.update(buffer,0,count);}
        }
        StringBuilder value=new StringBuilder();for(byte b:digest.digest())value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return value.toString();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();Activity activity=null;int exit=0;
        try{
            if(!new ConsoleStore(getTargetContext()).isPaired())throw new IllegalStateException("not-paired");
            String nativeSha256=nativeFingerprint();
            android.content.SharedPreferences preferences=getTargetContext().getSharedPreferences("psRiftPreferences",0);
            io.github.brijoe.psrift.stream.StreamProfile requested=io.github.brijoe.psrift.stream.StreamProfile.fromPreference(preferences.getString("picture","BALANCED"));
            String requestedCodec=preferences.getString("videoCodec","H264");
            activity=startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),RealStreamActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();final Activity target=activity;
            long start=SystemClock.elapsedRealtime(),firstFrameAt=0;JSONArray samples=new JSONArray(),nativeSamples=new JSONArray();
            io.github.brijoe.psrift.stream.NativeDiagnostics diagnostics=(io.github.brijoe.psrift.stream.NativeDiagnostics)field(target,"diagnostics");
            StreamTelemetry telemetry=(StreamTelemetry)field(target,"telemetry");
            while(SystemClock.elapsedRealtime()-start<seconds*1000L&&!target.isFinishing()){
                SystemClock.sleep(1000);
                long now=SystemClock.elapsedRealtime();StreamTelemetry.Snapshot s=telemetry.snapshot(now);
                if(Boolean.TRUE.equals(field(target,"firstFrame"))&&firstFrameAt==0)firstFrameAt=now;
                samples.put(new JSONObject().put("elapsedMs",now-start).put("fps",metric(s.fps)).put("bitrateMbps",metric(s.bitrateMbps)).put("intervalLossPercent",metric(s.lossPercent)).put("connectionRttMs",metric(s.connectionRttMs)).put("decodeAvgMs",metric(s.decodeAvgMs)).put("decodePeakMs",metric(s.decodeMaxMs)).put("frameGapPeakMs",metric(s.frameGapMs)).put("audioLowWaterMs",metric(s.audioBufferMs)).put("stale",s.stale));
                long[] nativeValues=diagnostics.snapshot();
                if(nativeValues!=null){JSONArray values=new JSONArray();for(long value:nativeValues)values.put(value);nativeSamples.put(new JSONObject().put("elapsedMs",now-start).put("values",values));}
                if(Boolean.TRUE.equals(field(target,"terminal")))break;
            }
            JSONObject report=new JSONObject().put("device","Retroid Pocket 6").put("android","13").put("build",BuildConfig.VERSION_NAME)
                .put("passive",true).put("gameplayInputSent",false).put("consoleRestRequested",false)
                .put("playabilityCertified",false)
                .put("wifiLowLatencyLockHeld",((io.github.brijoe.psrift.stream.StreamWifiLock)field(target,"streamWifiLock")).isHeld())
                .put("scene","Current console scene; game and motion not controlled")
                .put("targetProfile",getTargetContext().getSharedPreferences("psRiftPreferences",0).getString("picture","BALANCED"))
                .put("requestedCodec",requestedCodec)
                .put("requestedWidth",requested.width).put("requestedHeight",requested.height).put("requestedFps",requested.fps).put("requestedBitrateKbps",requested.bitrateKbps)
                .put("nativeSha256",nativeSha256).put("sceneControlled",false).put("networkConditionsControlled",false)
                .put("lastQuitCode",field(target,"lastQuitCode")).put("terminal",field(target,"terminal")).put("finalStatus",((android.widget.TextView)field(target,"status")).getText().toString())
                .put("durationMs",SystemClock.elapsedRealtime()-start).put("firstMeasuredFpsAfterMs",firstFrameAt==0?JSONObject.NULL:firstFrameAt-start)
                .put("nativeDiagnosticsSchema",diagnostics.snapshot()==null?0:diagnostics.snapshot().length>=20?2:1).put("nativeSamples",nativeSamples)
                .put("samples",samples).put("summary",telemetry.summary(false,SystemClock.elapsedRealtime()))
                .put("limitations","Connection RTT is not continuous ping or input latency. Rendered fps counts decoder frames released to the Surface. Audio buffer metrics do not prove audible quality. No gameplay/thermal long-run certification.");
            File file=new File(getTargetContext().getFilesDir(),"StreamPerformance.json");
            try(FileOutputStream out=new FileOutputStream(file)){out.write(report.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            result.putString("stream",firstFrameAt>0?"CAPTURED_NOT_CERTIFIED: passive metric samples saved in app-private StreamPerformance.json; first frame alone does not prove smooth playback. No gameplay input or rest request sent.\n":"NO_VIDEO_MEASURED: report saved, no rendered-fps sample.\n");
            if(firstFrameAt==0)exit=1;
        }catch(Throwable e){exit=1;result.putString("stream","BENCHMARK_INCOMPLETE: "+e.getClass().getSimpleName()+". No automatic reconnect.\n");}
        finally{if(activity!=null){Activity target=activity;runOnMainSync(target::finish);}}
        finish(exit,result);
    }
}
