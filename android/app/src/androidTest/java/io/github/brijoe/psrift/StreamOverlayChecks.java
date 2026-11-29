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
    private void ui(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});waitForIdleSync();android.os.SystemClock.sleep(120);waitForIdleSync();if(error.get()!=null)throw new AssertionError(error.get());}
    private void call(String name){ui(()->{try{Method m=RealStreamActivity.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new AssertionError(e);}});}
    private void key(int code){ui(()->{activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));});}
    private void modal(String expected){ui(()->{try{check(expected.equals(field("modal")),"modal="+expected+", actual="+field("modal")+", closing="+field("closing")+", terminal="+field("terminal")+", resting="+field("resting"));check(field("connector")==null,"no console connector");}catch(Exception e){throw new AssertionError(e);}});}
    private void snapshot(String name){ui(()->{
        View view=activity.getWindow().getDecorView();
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(view.getWidth(),view.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(activity.getFilesDir(),name+".png"))){view.draw(new android.graphics.Canvas(image));image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}
        catch(java.io.IOException e){throw new AssertionError(e);}finally{image.recycle();}
    });}
    @Override public void onStart(){
        Bundle result=new Bundle();int exit=0;String original=getTargetContext().getSharedPreferences("psRiftPreferences",0).getString("language","system");
        try{
            for(String language:new String[]{"en","zh-CN"}){
                getTargetContext().getSharedPreferences("psRiftPreferences",0).edit().putString("language",language).commit();
                activity=startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),RealStreamActivity.class.getName()).putExtra("presentationTestMode",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
                modal("");
                snapshot(language.equals("en")?"FramelessLoadingEn":"FramelessLoadingZh");
                ui(()->{try {
                    check(((View)field("loadingLayer")).getVisibility()==View.VISIBLE,"initial loading is visible");
                    check(!((Boolean)field("firstFrame")),"no fake first frame");
                    check(!((io.github.brijoe.psrift.stream.StreamWifiLock)field("streamWifiLock")).isHeld(),"presentation mode does not hold WiFi performance lock");
                    android.widget.TextView hud=(android.widget.TextView)field("telemetryHud");
                    Field visible=RealStreamActivity.class.getDeclaredField("statsVisible");visible.setAccessible(true);boolean originalVisible=visible.getBoolean(activity);
                    visible.setBoolean(activity,false);hud.setText("unchanged");((RealStreamActivity)activity).updateTelemetry("hidden-refresh");
                    check("unchanged".contentEquals(hud.getText()),"hidden HUD does not update text");
                    visible.setBoolean(activity,true);((RealStreamActivity)activity).updateTelemetry("visible-refresh");
                    check(hud.getText().toString().contains("visible-refresh"),"visible HUD accepts refresh");
                    visible.setBoolean(activity,originalVisible);
                    io.github.brijoe.psrift.stream.StreamSettings frozen=(io.github.brijoe.psrift.stream.StreamSettings)field("streamSettings");
                    android.content.SharedPreferences p=getTargetContext().getSharedPreferences("psRiftPreferences",0);
                    String oldPicture=p.getString("picture","BALANCED");
                    p.edit().putString("picture",frozen.preset.equals("SMOOTH")?"SHARP":"SMOOTH").commit();
                    try{check(field("streamSettings")==frozen,"session network request stays frozen after preference change");}
                    finally{p.edit().putString("picture",oldPicture).commit();}
                    Object engine=field("engine");
                    Field listener=engine.getClass().getDeclaredField("listener");listener.setAccessible(true);
                    io.github.brijoe.psrift.stream.NativeStreamEngine.Listener callback=(io.github.brijoe.psrift.stream.NativeStreamEngine.Listener)listener.get(engine);
                    callback.onFrameStats(0);
                    check(((View)field("loadingLayer")).getVisibility()==View.VISIBLE,"zero frame does not hide loading");
                    callback.onFrameStats(1); // Test-only event, not a network or rendering claim.
                    check(((View)field("loadingLayer")).getVisibility()==View.GONE,"positive frame hides loading");
                } catch(Exception e){throw new AssertionError(e);}});
                call("openMenu");modal("menu");
                ui(()->{View focus=activity.getCurrentFocus();check(focus instanceof Button,"menu has focused button");});
                call("showDisplayPanel");modal("display");key(KeyEvent.KEYCODE_BUTTON_B);modal("menu");
                call("showStatsPanel");modal("stats");key(KeyEvent.KEYCODE_BUTTON_B);modal("menu");
                key(KeyEvent.KEYCODE_BUTTON_B);modal("");call("openMenu");call("showEndPanel");modal("end");
                call("showRestPanel");modal("rest");
                ui(()->{View f=activity.getCurrentFocus();check(f instanceof Button&&((Button)f).getText().toString().equals(language.equals("en")?"Cancel":"取消"),"rest defaults cancel");});
                key(KeyEvent.KEYCODE_BUTTON_B);modal("end");key(KeyEvent.KEYCODE_BUTTON_B);modal("menu");key(KeyEvent.KEYCODE_BUTTON_B);modal("");
                Activity last=activity;ui(last::finish);activity=null;
                activity=startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),RealStreamActivity.class.getName()).putExtra("presentationTestMode",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
                key(KeyEvent.KEYCODE_BUTTON_B);
                ui(()->{try{check(activity.isFinishing(),"B cancels pre-frame loading");check(field("connector")==null,"cancel never creates connector");}catch(Exception e){throw new AssertionError(e);}});
                activity=null;
            }
            result.putString("stream","PASS: "+checks+" bilingual native stream-overlay checks. Debug presentation only: no console connection, wake, gameplay input or rest request.\n");
        }catch(Throwable e){exit=1;result.putString("stream","FAIL after "+checks+" overlay checks: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");}
        finally{getTargetContext().getSharedPreferences("psRiftPreferences",0).edit().putString("language",original).commit();if(activity!=null){Activity a=activity;ui(a::finish);}}
        finish(exit,result);
    }
}
