package io.github.brijoe.psrift;

import android.app.Activity;
import android.app.Dialog;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import java.lang.reflect.Field;

/** Device-only checks, no external libraries or UIAutomator service required. */
public final class NativeUiChecks extends Instrumentation {
    private Activity activity;
    private int checks;
    private String originalLanguage;
    private String originalPicture;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }
    private void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
    private void ui(Runnable task) { runOnMainSync(task); waitForIdleSync(); }
    private Object field(String name) {
        try {
            Field f = MainActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(activity);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private SessionModel model() { return (SessionModel) field("session"); }
    private void page(String name) { check(name.equals(field("screen")), "page=" + name); }
    private View root() {
        Dialog dialog = (Dialog) field("activeDialog");
        return dialog != null && dialog.isShowing() ? dialog.getWindow().getDecorView() : activity.getWindow().getDecorView();
    }
    private Button findButton(View view, String label) {
        if (view instanceof Button && ((Button)view).getText().toString().contains(label)) return (Button)view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) {
                Button b=findButton(group.getChildAt(i),label);
                if (b!=null) return b;
            }
        }
        return null;
    }
    private void click(String label) {
        ui(() -> {
            Button b=findButton(root(),label);
            check(b!=null,"button present: " + label);
            check(b.isShown() && b.isEnabled(),"button visible/enabled: " + label);
            b.performClick();
        });
    }
    private void key(int keyCode) {
        ui(() -> {
            Dialog d=(Dialog)field("activeDialog");
            for(int phase:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP}) {
                KeyEvent e=new KeyEvent(phase,keyCode);
                if(d!=null&&d.isShowing())d.dispatchKeyEvent(e); else activity.dispatchKeyEvent(e);
            }
        });
    }
    private boolean textExists(View view,String text) {
        if(view instanceof TextView && ((TextView)view).getText().toString().contains(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(textExists(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private void expectText(String text) { ui(() -> check(textExists(root(),text),"text: "+text)); }
    private void launch(String language) {
        getTargetContext().getSharedPreferences("psRiftPreferences",0).edit().putString("language",language).commit();
        if(activity!=null){Activity old=activity;ui(old::finish);}
        Intent intent=new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),MainActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity=startActivitySync(intent);
        waitForIdleSync();
    }
    private void snapshot(String name) {
        ui(() -> {
            View view=activity.getWindow().getDecorView();
            Bitmap image=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(image));
            try(FileOutputStream out=new FileOutputStream(new File(activity.getFilesDir(), name+".png"))) {
                check(image.compress(Bitmap.CompressFormat.PNG,100,out),"snapshot="+name);
            } catch(java.io.IOException e) { throw new AssertionError(e); }
            finally { image.recycle(); }
        });
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        int exitCode=0;
        originalLanguage=getTargetContext().getSharedPreferences("psRiftPreferences",0).getString("language","system");
        originalPicture=getTargetContext().getSharedPreferences("psRiftPreferences",0).getString("picture","BALANCED");
        try {
            for(String language:new String[]{"en","zh-CN"}) {
                boolean zh=language.startsWith("zh");
                launch(language);
                page("home");
                ui(() -> {
                    check(activity.getResources().getDisplayMetrics().widthPixels>activity.getResources().getDisplayMetrics().heightPixels,"landscape");
                    check(activity.getCurrentFocus() instanceof Button,"initial focus");
                    check(((Button)activity.getCurrentFocus()).getText().toString().contains(zh?"连接":"Connect"),"primary focus");
                    check(activity.getResources().getDrawable(getTargetContext().getApplicationInfo().icon,activity.getTheme())!=null,"launcher icon loads");
                });
                snapshot(zh?"HomeChinese":"HomeEnglish");
                key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_BUTTON_A);
                page("settings");expectText("Language");
                click(zh?"画质:":"Picture:");click(zh?"清晰":"Sharp");key(KeyEvent.KEYCODE_BUTTON_B);
                check("SHARP".equals(getTargetContext().getSharedPreferences("psRiftPreferences",0).getString("picture","")),"picture persisted");
                key(KeyEvent.KEYCODE_BUTTON_B);page("home");
                key(KeyEvent.KEYCODE_BUTTON_A);page("connecting");
                key(KeyEvent.KEYCODE_BUTTON_B);page("home");
                SystemClock.sleep(4700);waitForIdleSync();page("home");
                key(KeyEvent.KEYCODE_BUTTON_A);click(zh?"模拟失败":"Simulate failure");page("error");
                click(zh?"重试":"Retry");SystemClock.sleep(4700);waitForIdleSync();page("stream");
                key(KeyEvent.KEYCODE_BUTTON_START);check(model().getPanel()==SessionModel.Panel.QUICK,"quick panel");
                click(zh?"触摸板":"Touchpad");check(model().getPanel()==SessionModel.Panel.TOUCHPAD,"touchpad panel");
                key(KeyEvent.KEYCODE_BUTTON_B);check(model().getPanel()==SessionModel.Panel.QUICK,"back to quick");
                click(zh?"结束":"End session");click(zh?"断开并待机":"Disconnect & rest");
                check(model().getPanel()==SessionModel.Panel.REST_CONFIRM,"second confirmation");
                ui(() -> check(((Button)root().findFocus()).getText().toString().equals(zh?"返回":"Back"),"rest defaults back"));
                key(KeyEvent.KEYCODE_BUTTON_B);check(model().getPanel()==SessionModel.Panel.END,"back to end");
                click(zh?"只断开":"Disconnect only");page("home");check(model().isInputLocked(),"ended input locked");
                click(zh?"按键与摇杆":"Controls");page("input");expectText("Retroid");
                key(KeyEvent.KEYCODE_BUTTON_X);expectText("KEYCODE_BUTTON_X");key(KeyEvent.KEYCODE_BUTTON_B);page("home");
                key(KeyEvent.KEYCODE_BUTTON_B);expectText(zh?"退出 PsRift":"Close PsRift");key(KeyEvent.KEYCODE_BUTTON_B);page("home");
            }
            result.putString("stream","PASS: "+checks+" native UI checks; injected events, not physical controller verification.\n");
        } catch(Throwable e) {
            result.putString("stream","FAIL after "+checks+" checks: "+e+"\n");
            exitCode=1;
        } finally {
            getTargetContext().getSharedPreferences("psRiftPreferences",0).edit().putString("language",originalLanguage).putString("picture",originalPicture).commit();
            if(activity!=null) { Activity last=activity; ui(last::finish); }
        }
        finish(exitCode,result);
    }
}
