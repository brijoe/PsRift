// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Surface;
import io.github.brijoe.psrift.stream.ConsoleStore;
import io.github.brijoe.psrift.stream.LanDiscovery;
import io.github.brijoe.psrift.stream.LanConsoleConnector;
import io.github.brijoe.psrift.stream.NativeStreamEngine;
import io.github.brijoe.psrift.stream.PsnAuth;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Offline safety checks. Isolated prefs; no real credentials, discovery, wake or session request. */
public final class BackendSafetyChecks extends Instrumentation {
    private int checks;
    private void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();int code=0;
        String prefix="PsRiftSafetyTest-"+java.util.UUID.randomUUID()+"-";
        Context isolated=new ContextWrapper(getTargetContext()) {
            @Override public Context getApplicationContext(){return this;}
            @Override public SharedPreferences getSharedPreferences(String name,int mode){return getBaseContext().getSharedPreferences(prefix+name,mode);}
        };
        ConsoleStore store=new ConsoleStore(isolated);
        try {
            byte[] account={1,2,3,4,5,6,7,8};byte[] registration=new byte[16],secret=new byte[16];
            Arrays.fill(registration,(byte)2);Arrays.fill(secret,(byte)3);
            store.save("192.0.2.1",account,registration,secret,"Test console");
            check(store.isPaired(),"isolated encrypted pairing roundtrip");
            String blob=isolated.getSharedPreferences("PsRiftEncryptedConsole",0).getString("credentials","");
            check(!blob.contains("192.0.2.1")&&!blob.contains("Test console"),"no plaintext metadata");
            store.saveAccountId(account);check(store.isPaired(),"same account retains pairing");
            account[0]=9;store.saveAccountId(account);check(!store.isPaired()&&store.getRegistKey().length==0,"account replacement revokes old keys");
            SharedPreferences prefs=isolated.getSharedPreferences("PsRiftEncryptedConsole",0);
            prefs.edit().putString("credentials","not-json").commit();
            check(!store.isPaired(),"corrupt read fails closed without UI crash");
            boolean failed=false;try{store.saveAccountId(account);}catch(IllegalStateException expected){failed=true;}
            check(failed&&"not-json".equals(prefs.getString("credentials","")),"account update does not overwrite corrupt keys");
            store.clear();
            store.save("192.0.2.1",account,registration,secret,"Test console");
            ConsoleStore second=new ConsoleStore(isolated);
            AtomicReference<Throwable> raceError=new AtomicReference<>();
            Thread first=new Thread(()->{try{for(int i=0;i<12;i++)store.saveAccountId(account);}catch(Throwable e){raceError.set(e);}});
            Thread other=new Thread(()->{try{for(int i=0;i<12;i++)second.save("192.0.2.1",account,registration,secret,"Test console");}catch(Throwable e){raceError.set(e);}});
            first.start();other.start();first.join(10000);other.join(10000);
            check(!first.isAlive()&&!other.isAlive()&&raceError.get()==null&&store.isPaired(),"cross-instance transaction serialization");
            String state=PsnAuth.INSTANCE.newState();String base=PsnAuth.REDIRECT_URI+"?state="+state+"&code=synthetic";
            check("synthetic".equals(PsnAuth.INSTANCE.codeFromRedirect(base,state)),"valid callback parser");
            check(PsnAuth.INSTANCE.codeFromRedirect(base+"&error=denied",state)==null,"code mixed with OAuth error rejected");
            check(PsnAuth.INSTANCE.codeFromRedirect(base.replace("synthetic","test%0Acode"),state)==null,"decoded controls rejected");
            check(PsnAuth.INSTANCE.codeFromRedirect(base+"&access_token=synthetic",state)==null,"mixed token/code callback rejected");
            PsnAuth.RequestCancellation cancellation=new PsnAuth.RequestCancellation();cancellation.cancel();cancellation.cancel();
            failed=false;try{PsnAuth.INSTANCE.fetchAccountId("synthetic",cancellation);}catch(java.util.concurrent.CancellationException expected){failed=true;}
            check(failed&&cancellation.isCancelled(),"cancel before exchange does not perform network");
            LanDiscovery.Host unknownHost=new LanDiscovery.Host("Synthetic","192.0.2.1",false,false);
            check(!unknownHost.getReady()&&!unknownHost.getStandby(),"unknown discovery does not imply ready");
            LanDiscovery.Host readyHost=new LanDiscovery.Host("Synthetic","192.0.2.1",false,true);
            check(readyHost.getReady()&&!readyHost.getStandby(),"ready status is explicit");
            AtomicInteger callbacks=new AtomicInteger();
            LanConsoleConnector finished=new LanConsoleConnector(new LanConsoleConnector.Listener(){
                public void onChecking(){callbacks.incrementAndGet();}public void onWakeRequested(){callbacks.incrementAndGet();}
                public void onReady(boolean confirmed){callbacks.incrementAndGet();}public void onFailure(){callbacks.incrementAndGet();}
            });
            AtomicReference<Throwable> resultRace=new AtomicReference<>();
            runOnMainSync(()->{
                try {
                    java.lang.reflect.Method finish=LanConsoleConnector.class.getDeclaredMethod("finish",boolean.class,boolean.class);
                    finish.setAccessible(true);
                    finish.invoke(finished,true,true); // Queues a result, no service or wake exists.
                    finished.close(); // Cancellation must revoke the already-queued result.
                } catch(Throwable e){resultRace.set(e);}
            });
            waitForIdleSync();
            check(resultRace.get()==null&&callbacks.get()==0,"close after terminal result revokes queued UI callback");
            for(int i=0;i<40;i++) {
                LanDiscovery discovery=new LanDiscovery(hosts->{callbacks.incrementAndGet();return kotlin.Unit.INSTANCE;},()->{callbacks.incrementAndGet();return kotlin.Unit.INSTANCE;});
                discovery.close();discovery.pause();discovery.search();discovery.close();
                LanConsoleConnector connector=new LanConsoleConnector(new LanConsoleConnector.Listener(){
                    public void onChecking(){callbacks.incrementAndGet();}public void onWakeRequested(){callbacks.incrementAndGet();}
                    public void onReady(boolean confirmed){callbacks.incrementAndGet();}public void onFailure(){callbacks.incrementAndGet();}
                });
                connector.close();connector.prepare("192.0.2.1",registration);connector.close();
                NativeStreamEngine engine=new NativeStreamEngine(new NativeStreamEngine.Listener(){
                    public void onConnected(){callbacks.incrementAndGet();}public void onQuit(int reason,boolean error){callbacks.incrementAndGet();}
                    public void onLoginPinRequested(boolean incorrect){callbacks.incrementAndGet();}public void onFrameStats(long frames){callbacks.incrementAndGet();}
                    public void onUnavailable(){callbacks.incrementAndGet();}
                });
                engine.dispose();engine.stop(false);engine.neutralize();engine.dispose();
            }
            Thread.sleep(150);waitForIdleSync();check(callbacks.get()==0,"closed objects reject later actions and callbacks");
            result.putString("stream","PASS: "+checks+" isolated storage/OAuth/lifecycle safety checks. No real account reads, network login, discovery, wake or stream request.\n");
        } catch(Throwable error){code=1;result.putString("stream","FAIL after "+checks+" safety checks: "+error.getClass().getSimpleName()+"\n");}
        finally{store.clear();}
        finish(code,result);
    }
}
