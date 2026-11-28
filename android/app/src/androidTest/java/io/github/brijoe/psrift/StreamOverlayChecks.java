package io.github.brijoe.psrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import io.github.brijoe.psrift.stream.RealStreamActivity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/** Debug-only presentation mode never creates a console connector or native session. */
public final class StreamOverlayChecks extends Instrumentation {
    private Activity activity;private int checks;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private Object field(String name)throws Exception{Field f=RealStreamActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
    private void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private void ui(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});waitForIdleSync();if(error.get()!=null)throw new AssertionError(error.get());}
    private void call(String name){ui(()->{try{Method m=RealStreamActivity.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new AssertionError(e);}});}
    private void key(int code){ui(()->{activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));});}
    private void modal(String expected){ui(()->{try{check(expected.equals(field("modal")),"modal="+expected);check(field("connector")==null,"no console connector");}catch(Exception e){throw new AssertionError(e);}});}
    @Override public void onStart(){
        Bundle result=new Bundle();int exit=0;String original=getTargetContext().getSharedPreferences("psRiftPreferences",0).getString("language","system");
        try{
            for(String language:new String[]{"en","zh-CN"}){
                getTargetContext().getSharedPreferences("psRiftPreferences",0).edit().putString("language",language).commit();
                activity=startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),RealStreamActivity.class.getName()).putExtra("presentationTestMode",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
                modal("");call("openMenu");modal("menu");
                ui(()->{View focus=activity.getCurrentFocus();check(focus instanceof Button,"menu has focused button");});
                key(KeyEvent.KEYCODE_BUTTON_B);modal("");call("openMenu");call("showEndPanel");modal("end");
                call("showRestPanel");modal("rest");
                ui(()->{View f=activity.getCurrentFocus();check(f instanceof Button&&((Button)f).getText().toString().equals(language.equals("en")?"Cancel":"取消"),"rest defaults cancel");});
                key(KeyEvent.KEYCODE_BUTTON_B);modal("end");key(KeyEvent.KEYCODE_BUTTON_B);modal("menu");key(KeyEvent.KEYCODE_BUTTON_B);modal("");
                Activity last=activity;ui(last::finish);activity=null;
            }
            result.putString("stream","PASS: "+checks+" bilingual native stream-overlay checks. Debug presentation only: no console connection, wake, gameplay input or rest request.\n");
        }catch(Throwable e){exit=1;result.putString("stream","FAIL after "+checks+" overlay checks: "+e.getClass().getSimpleName()+"\n");}
        finally{getTargetContext().getSharedPreferences("psRiftPreferences",0).edit().putString("language",original).commit();if(activity!=null){Activity a=activity;ui(a::finish);}}
        finish(exit,result);
    }
}
