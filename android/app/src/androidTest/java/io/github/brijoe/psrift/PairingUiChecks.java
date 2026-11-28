package io.github.brijoe.psrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.EditText;
import io.github.brijoe.psrift.stream.PairingActivity;
import java.lang.reflect.Field;

/** Validates setup form without sending a registration request or reading credentials. */
public final class PairingUiChecks extends Instrumentation {
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    private Object field(Activity activity,String name)throws Exception{Field f=PairingActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
    @Override public void onStart(){
        Bundle result=new Bundle();int exit=0;Activity activity=null;
        try{
            activity=startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),PairingActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();final Activity target=activity;
            final java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
            runOnMainSync(()->{
                try{
                    result.putBoolean("secureWindowEnforced", (target.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
                    EditText pin=(EditText)field(target,"pinInput");
                    if(pin.isSaveEnabled())throw new AssertionError("PIN saved in view state");
                    if(!pin.getText().toString().isEmpty())throw new AssertionError("Unexpected stored PIN");
                    if(((TextView)field(target,"status")).getText().length()==0)throw new AssertionError("Missing instructions");
                    int step=(Integer)field(target,"pairingStep");
                    android.view.View primary=(android.view.View)field(target,step==0?"loginButton":"searchButton");
                    android.graphics.Rect visible=new android.graphics.Rect();
                    if(!primary.isShown()||!primary.getGlobalVisibleRect(visible)||visible.height()<primary.getHeight()*0.9f)
                        throw new AssertionError("Primary pairing action is clipped or hidden");
                    android.view.View redirect=(android.view.View)field(target,"redirectInput");
                    if(step==0&&(!redirect.getGlobalVisibleRect(visible)||visible.height()<redirect.getHeight()*0.9f))
                        throw new AssertionError("Redirect input is clipped or hidden");
                }catch(Throwable e){failure.set(e);}
            });
            if(failure.get()!=null)throw new AssertionError(failure.get());
            result.putString("stream","PASS: pairing Activity launched, no stored PIN, setup instructions present. Secure-window flag reported: "+result.getBoolean("secureWindowEnforced")+". No login or console request performed.\n");
        }catch(Throwable e){exit=1;result.putString("stream","FAIL: "+e.getClass().getSimpleName()+"\n");}
        finally{if(activity!=null){Activity last=activity;runOnMainSync(last::finish);}}
        finish(exit,result);
    }
}
