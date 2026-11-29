package io.github.brijoe.psrift;

import android.app.Instrumentation;
import android.os.Bundle;
import io.github.brijoe.psrift.stream.StreamWifiLock;

/** No Activity, console discovery, wake, stream, account or reference-app access. */
public final class WifiLockChecks extends Instrumentation {
    private int checks;
    private void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        StreamWifiLock lock=new StreamWifiLock(getTargetContext());Bundle result=new Bundle();int exit=0;
        try {
            check(!lock.isHeld(),"initially released");
            check(lock.acquire(),"platform acquisition permitted");
            check(lock.isHeld(),"held after acquire");
            check(lock.acquire()&&lock.isHeld(),"repeated acquire idempotent");
            lock.release();check(!lock.isHeld(),"released");
            lock.release();check(!lock.isHeld(),"repeated release safe");
            check(lock.acquire()&&lock.isHeld(),"reacquire after release");
            lock.release();check(!lock.isHeld(),"final release");
            result.putString("stream","PASS: "+checks+" Android WiFi lease checks. Framework acquire/release only; no Activity or console session, no driver-performance or stutter-improvement claim.\n");
        } catch(Throwable error){exit=1;result.putString("stream","FAIL after "+checks+" WiFi lease checks: "+error.getClass().getSimpleName()+"\n");}
        finally{lock.release();}
        finish(exit,result);
    }
}
