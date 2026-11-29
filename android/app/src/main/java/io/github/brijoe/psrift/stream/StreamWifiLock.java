// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;

/** Foreground streaming only. This is a platform hint, not a network-quality guarantee. */
public final class StreamWifiLock {
    private final Context context;
    private WifiManager.WifiLock lock;
    public StreamWifiLock(Context context){this.context=context.getApplicationContext();}
    @SuppressWarnings("deprecation")
    public synchronized boolean acquire(){
        if(lock!=null&&lock.isHeld())return true;
        try{
            WifiManager manager=(WifiManager)context.getSystemService(Context.WIFI_SERVICE);
            if(manager==null)return false;
            int mode=Build.VERSION.SDK_INT>=29?WifiManager.WIFI_MODE_FULL_LOW_LATENCY:WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            WifiManager.WifiLock candidate=manager.createWifiLock(mode,"PsRift:foreground-stream");
            candidate.setReferenceCounted(false);candidate.acquire();lock=candidate;
            return candidate.isHeld();
        }catch(SecurityException|UnsupportedOperationException|IllegalArgumentException e){lock=null;return false;}
    }
    public synchronized boolean isHeld(){return lock!=null&&lock.isHeld();}
    public synchronized void release(){
        WifiManager.WifiLock current=lock;lock=null;
        if(current!=null&&current.isHeld())try{current.release();}catch(RuntimeException ignored){}
    }
}
