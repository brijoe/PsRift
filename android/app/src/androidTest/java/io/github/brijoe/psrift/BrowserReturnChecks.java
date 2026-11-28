package io.github.brijoe.psrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import io.github.brijoe.psrift.stream.BrowserSignIn;
import io.github.brijoe.psrift.stream.PairingActivity;
import io.github.brijoe.psrift.stream.PsnAuth;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

/** Synthetic URL transport only: no Sony navigation, credential read or token exchange. */
public final class BrowserReturnChecks extends Instrumentation {
    private int checks;
    private Activity activity;
    private Object field(String name) throws Exception { Field f=PairingActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity); }
    private void set(String name,Object value) throws Exception { Field f=PairingActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(activity,value); }
    private void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private void ui(Runnable task){
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{task.run();}catch(Throwable e){error.set(e);}});waitForIdleSync();
        if(error.get()!=null)throw new AssertionError(error.get());
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();int exit=0;
        try {
            activity=startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),PairingActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            final String state=PsnAuth.INSTANCE.newState();
            ui(()->{try{
                set("pendingState",state);set("stateCreatedAt",SystemClock.elapsedRealtime());
                check(((View)field("manualReturn")).getVisibility()==View.GONE,"manual fallback initially hidden");
            }catch(Exception e){throw new AssertionError(e);}});
            Intent browser=BrowserSignIn.INSTANCE.createIntent(activity,PsnAuth.INSTANCE.loginUrl(state),"Finish sign-in");
            check(browser.hasExtra("android.support.customtabs.extra.SESSION"),"custom tabs session extra");
            check(browser.getPackage()!=null,"supported browser selected");
            Bundle toolbar=browser.getBundleExtra("android.support.customtabs.extra.ACTION_BUTTON_BUNDLE");
            check(toolbar!=null,"toolbar action configured");
            check("Finish sign-in".equals(toolbar.getString("android.support.customtabs.customaction.DESCRIPTION")),"action description");
            check(browser.getParcelableArrayListExtra("android.support.customtabs.extra.MENU_ITEMS").size()==1,"overflow fallback configured");
            PendingIntent action=toolbar.getParcelable("android.support.customtabs.customaction.PENDING_INTENT");
            check(action!=null,"explicit return capability");
            // The browser supplies this current URL. It is deliberately not a Sony callback.
            action.send(activity,0,new Intent().setData(Uri.parse("https://example.org/not-a-login-result")));
            SystemClock.sleep(300);waitForIdleSync();
            ui(()->{try{
                check(activity.getIntent().getData()==null,"returned URL not retained on Activity");
                check(state.equals(field("pendingState")),"early toolbar click preserves pending state");
                check(!(Boolean)field("busy"),"invalid callback never starts exchange");
                check(((TextView)field("status")).getText().length()>0,"safe return feedback");
                set("stateCreatedAt",-600001L);
            }catch(Exception e){throw new AssertionError(e);}});
            action.send(activity,0,new Intent().setData(Uri.parse(PsnAuth.REDIRECT_URI+"?code=synthetic&state="+state)));
            SystemClock.sleep(300);waitForIdleSync();
            ui(()->{try{
                check(field("pendingState")==null,"expired attempt rejected");
                check(!(Boolean)field("busy"),"expired callback never starts exchange");
            }catch(Exception e){throw new AssertionError(e);}});
            BrowserSignIn.INSTANCE.cancelReturn(activity);
            boolean cancelled=false;
            try{action.send();}catch(PendingIntent.CanceledException expected){cancelled=true;}
            check(cancelled,"callback revoked");
            java.util.List<BrowserSignIn.Browser> providers=BrowserSignIn.INSTANCE.supportedBrowsers(activity);
            check(!providers.isEmpty(),"capability-based browser discovery");
            check(providers.stream().map(BrowserSignIn.Browser::getPackageName).distinct().count()==providers.size(),"providers deduplicated");
            Intent fallback=BrowserSignIn.INSTANCE.createIntent(activity,PsnAuth.INSTANCE.loginUrl(state),"Finish sign-in",null);
            check(fallback.getPackage()==null,"ordinary browser not pinned to a brand");
            check(!fallback.hasExtra("android.support.customtabs.extra.ACTION_BUTTON_BUNDLE"),"ordinary fallback does not promise unsupported callback");
            boolean invalidBrowserRejected=false;
            try{BrowserSignIn.INSTANCE.createIntent(activity,PsnAuth.INSTANCE.loginUrl(state),"Finish sign-in","io.github.psrift.missing.browser");}
            catch(IllegalArgumentException expected){invalidBrowserRejected=true;}
            check(invalidBrowserRejected,"uninstalled or unsupported browser rejected safely");
            result.putString("stream","PASS: "+checks+" Custom Tabs/explicit PendingIntent return checks on device. Synthetic invalid and expired callbacks only; no PSN sign-in or token exchange performed.\n");
        }catch(Throwable e){exit=1;result.putString("stream","FAIL after "+checks+" checks: "+e.getClass().getSimpleName()+"\n");}
        finally{if(activity!=null){BrowserSignIn.INSTANCE.cancelReturn(activity);Activity a=activity;ui(a::finish);}}
        finish(exit,result);
    }
}
