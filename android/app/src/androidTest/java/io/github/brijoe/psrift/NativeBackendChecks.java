package io.github.brijoe.psrift;

import android.app.Instrumentation;
import android.os.Bundle;
import com.metallic.chiaki.lib.Codec;
import com.metallic.chiaki.lib.ConnectVideoProfile;
import com.metallic.chiaki.lib.VideoFPSPreset;
import com.metallic.chiaki.lib.VideoResolutionPreset;
import io.github.brijoe.psrift.stream.PsnAuth;

/** Safe JNI/authorization parser checks: no PSN request and no fabricated PS5 pairing. */
public final class NativeBackendChecks extends Instrumentation {
    private int checks;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }
    private void check(boolean value, String label) { checks++; if(!value)throw new AssertionError(label); }
    @Override public void onStart() {
        Bundle result=new Bundle();int exit=0;
        try {
            ConnectVideoProfile profile=ConnectVideoProfile.Companion.preset(VideoResolutionPreset.RES_720P, VideoFPSPreset.FPS_60, Codec.CODEC_H264);
            check(profile.getWidth()==1280,"JNI preset width");check(profile.getHeight()==720,"JNI preset height");
            check(profile.getMaxFPS()==60,"JNI fps");check(profile.getBitrate()==10000,"JNI bitrate kbps");
            java.lang.reflect.Method diagnostic=Class.forName("com.metallic.chiaki.lib.ChiakiNative").getDeclaredMethod("sessionGetDiagnostics",long.class,long[].class);diagnostic.setAccessible(true);
            boolean diagnosticsUnavailable=false;
            try { diagnostic.invoke(null,0L,new long[16]); }
            catch(java.lang.reflect.InvocationTargetException error){if(error.getCause() instanceof UnsatisfiedLinkError)diagnosticsUnavailable=true;else throw error;}
            check(diagnosticsUnavailable,"unmodified reference JNI has no experimental diagnostics export");
            ConnectVideoProfile hevc=ConnectVideoProfile.Companion.preset(VideoResolutionPreset.RES_1080P, VideoFPSPreset.FPS_60, Codec.CODEC_H265);
            check(hevc.getCodec()==Codec.CODEC_H265&&hevc.getMaxFPS()==60,"JNI HEVC profile preserves explicit codec");
            String state=PsnAuth.INSTANCE.newState();check(state.length()>=32,"random state");
            String redirect=PsnAuth.REDIRECT_URI+"?state="+state+"&code=synthetic";
            check("synthetic".equals(PsnAuth.INSTANCE.codeFromRedirect(redirect,state)),"valid callback");
            check(PsnAuth.INSTANCE.codeFromRedirect(redirect,"other")==null,"mismatched state");
            check(PsnAuth.INSTANCE.codeFromRedirect(redirect+"&code=duplicate",state)==null,"duplicate code");
            check(PsnAuth.INSTANCE.codeFromRedirect(redirect.replace("https:","http:"),state)==null,"insecure scheme");
            check(PsnAuth.INSTANCE.codeFromRedirect(redirect.replace("remoteplay.dl.playstation.net","example.org"),state)==null,"wrong host");
            check(PsnAuth.INSTANCE.codeFromRedirect(redirect+"#fragment",state)==null,"fragment rejected");
            check(PsnAuth.INSTANCE.loginUrl(state).contains("state="),"authorization state included");
            result.putString("stream","PASS: "+checks+" backend checks. Verified ARM64 JNI load/preset and OAuth callback validation; no real PS5 stream or PSN sign-in tested.\n");
        } catch(Throwable e){exit=1;result.putString("stream","FAIL: "+e.getClass().getSimpleName()+" after "+checks+" checks\n");}
        finish(exit,result);
    }
}
