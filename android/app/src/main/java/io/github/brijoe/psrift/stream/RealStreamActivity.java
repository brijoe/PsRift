package io.github.brijoe.psrift.stream;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.text.InputType;
import io.github.brijoe.psrift.R;

/** Real LAN session screen. Never starts a simulated backend. */
public final class RealStreamActivity extends Activity implements SurfaceHolder.Callback {
    private NativeStreamEngine engine;
    private LanConsoleConnector connector;
    private boolean consoleReady;
    private final StreamInputGate inputGate = new StreamInputGate();
    private boolean restConfirmOpen;
    private TextView status;
    private SurfaceView video;
    private boolean started, closing, menuOpen, touchMode, firstFrame, pinOpen, resting;
    private boolean selectHeld, optionsHeld;
    private AlertDialog menu;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastFrames;
    private boolean zh() { return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("zh"); }
    private String t(String zh, String en) { return zh() ? zh : en; }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        video = new SurfaceView(this); root.addView(video, new FrameLayout.LayoutParams(-1,-1));
        LinearLayout top = new LinearLayout(this);top.setPadding(20,12,20,12);top.setBackgroundColor(0x990b1425);
        status = new TextView(this);status.setTextColor(Color.WHITE);status.setText(t("正在连接 PS5…","Connecting to PS5…"));
        top.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        Button panel = new Button(this);panel.setText(t("菜单","Menu"));panel.setOnClickListener(v->openMenu());top.addView(panel);
        root.addView(top,new FrameLayout.LayoutParams(-1,-2)); setContentView(root);
        engine = new NativeStreamEngine(new NativeStreamEngine.Listener() {
            @Override public void onConnected() { if(!closing) { inputGate.setConnected(true); status.setText(t("已连接 · 等待画面","Connected · Waiting for video")); } }
            @Override public void onQuit(int code, boolean error) {
                inputGate.setConnected(false);
                if(resting){
                    resting=false;closing=true;
                    new AlertDialog.Builder(RealStreamActivity.this).setTitle(error?t("待机请求未完成","Rest request failed"):t("已发送待机请求","Rest request sent"))
                        .setMessage(error?t("连接已停止，未确认主机待机。","Connection stopped; console rest was not confirmed."):t("请求已发送，不代表主机已进入待机。","The request was sent; this does not confirm the console is asleep."))
                        .setPositiveButton(t("返回","Back"),(d,w)->finish()).setCancelable(false).show();return;
                }
                if(closing)return;started=false;
                status.setText(t("串流已结束","Stream ended")+" ("+code+")");
                new AlertDialog.Builder(RealStreamActivity.this).setTitle(t("连接已结束","Session ended"))
                    .setMessage(error?t("检查主机、网络或登录 PIN 后重试。","Check console, network or login PIN before retrying."):t("已断开连接。","Disconnected."))
                    .setPositiveButton(t("返回","Back"),(d,w)->finish()).setCancelable(false).show();
            }
            @Override public void onLoginPinRequested(boolean incorrect) { askPin(incorrect); }
            @Override public void onFrameStats(long frames) {
                if(closing)return;lastFrames=frames;
                if(frames>0&&!firstFrame){firstFrame=true;status.setText(t("正在串流 · H.264 / 60 fps","Streaming · H.264 / 60 fps"));}
            }
            @Override public void onUnavailable() {
                if(!closing)status.setText(t("原生内核不可用","Native backend unavailable"));
            }
        });
        video.getHolder().addCallback(this);
        video.setOnTouchListener((v,e)->{
            if(!touchMode||closing||!inputGate.allowsGameplay())return false;
            boolean down=e.getActionMasked()!=MotionEvent.ACTION_UP&&e.getActionMasked()!=MotionEvent.ACTION_CANCEL;
            engine.touch(e.getX()/Math.max(1,v.getWidth()),e.getY()/Math.max(1,v.getHeight()),down);return true;
        });
    }
    @Override public void surfaceCreated(SurfaceHolder holder) {
        if(closing)return;
        ConsoleStore store=new ConsoleStore(this);
        if(!store.isPaired()){status.setText(t("请先配对 PS5","Pair your PS5 first"));return;}
        if(started){engine.setSurface(holder.getSurface());return;}
        if(!consoleReady){
            if(connector!=null)return;
            connector=new LanConsoleConnector(new LanConsoleConnector.Listener(){
                public void onChecking(){if(!closing)status.setText(t("正在检查主机状态…","Checking console…"));}
                public void onWakeRequested(){if(!closing)status.setText(t("已发送唤醒请求 · 等待 PS5","Wake request sent · Waiting for PS5"));}
                public void onReady(boolean confirmed){if(!closing){consoleReady=true;if(video.getHolder().getSurface().isValid())surfaceCreated(video.getHolder());}}
                public void onFailure(){if(!closing){status.setText(t("主机尚未就绪","Console not ready"));
                    new AlertDialog.Builder(RealStreamActivity.this).setTitle(t("未能唤醒 PS5","Could not wake PS5"))
                        .setMessage(t("检查主机待机联网、允许网络开机设置；完全关机不能唤醒。","Enable internet access and network power-on in rest mode. A fully powered-off console cannot wake."))
                        .setPositiveButton(t("返回","Back"),(d,w)->finish()).setCancelable(false).show();}}
            });
            byte[] wakeKey=store.getRegistKey();
            try{connector.prepare(store.getHost(),wakeKey);}finally{java.util.Arrays.fill(wakeKey,(byte)0);}
            return;
        }
        started=true;
        String picture=getSharedPreferences("psRiftPreferences",0).getString("picture","BALANCED");
        int width="SMOOTH".equals(picture)?1280:1920;
        byte[] registration=store.getRegistKey(), secret=store.getRpKey();
        try { engine.start(store.getHost(),registration,secret,width,width==1280?720:1080,width==1280?10000:15000,holder.getSurface()); }
        finally { java.util.Arrays.fill(registration,(byte)0); java.util.Arrays.fill(secret,(byte)0); }
    }
    @Override public void surfaceChanged(SurfaceHolder h,int f,int w,int height){if(engine!=null&&!closing)engine.setSurface(h.getSurface());}
    @Override public void surfaceDestroyed(SurfaceHolder h){if(engine!=null)engine.setSurface(null);}
    private void askPin(boolean incorrect) {
        if(closing||pinOpen)return;pinOpen=true;updateInputModal();engine.neutralize();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        EditText pin=new EditText(this);pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);pin.setSaveEnabled(false);
        new AlertDialog.Builder(this).setTitle(t("PS5 用户登录 PIN","PS5 user login PIN"))
            .setMessage(incorrect?t("PIN 不正确，请重新输入。","Incorrect PIN. Try again."):t("这是主机用户登录 PIN，不是配对码。","Your console user login PIN, not the pairing code."))
            .setView(pin).setPositiveButton(t("确认","Confirm"),(d,w)->{String value=pin.getText().toString();pin.setText("");pinOpen=false;updateInputModal();getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);if(value.matches("[0-9]{4}"))engine.setLoginPin(value);else askPin(true);})
            .setNegativeButton(t("断开","Disconnect"),(d,w)->finish()).setCancelable(false).show();
    }
    private void openMenu() {
        if(closing||menuOpen||pinOpen||restConfirmOpen)return;menuOpen=true;updateInputModal();engine.neutralize();
        String[] items={t("PS 键","PS button"),t("触摸板模式","Touchpad mode"),t("只断开","Disconnect only"),t("断开并待机","Disconnect & rest"),t("触摸板按压","Touchpad click"),t("继续","Resume")};
        menu=new AlertDialog.Builder(this).setTitle(t("串流菜单","Stream menu")).setItems(items,(d,i)->{
            if(i==0){handler.post(()->{if(!closing){engine.psButton(true);handler.postDelayed(()->{if(!closing)engine.psButton(false);},100);}});}
            if(i==1){touchMode=!touchMode;status.setText(touchMode?t("触摸板 · 触屏滑动 · Start 菜单","Touchpad · Swipe screen · Start menu"):t("正在串流","Streaming"));}
            if(i==2)finish();
            if(i==3){
                restConfirmOpen=true;updateInputModal();engine.neutralize();
                AlertDialog confirmation=new AlertDialog.Builder(this).setTitle(t("让 PS5 待机？","Rest your PS5?"))
                    .setMessage(t("会影响正在使用主机的其他人。","This may interrupt someone using the console."))
                    .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("确认待机","Confirm"),(x,w)->{resting=true;inputGate.stop();engine.neutralize();status.setText(t("正在请求待机…","Requesting rest…"));engine.stop(true);}).create();
                confirmation.setOnDismissListener(x->{restConfirmOpen=false;updateInputModal();engine.neutralize();});
                confirmation.show();confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
            }
            if(i==4){handler.post(()->{if(!closing){engine.touchClick(true);handler.postDelayed(()->{if(!closing)engine.touchClick(false);},100);}});}
        }).setOnDismissListener(d->{menuOpen=false;updateInputModal();engine.neutralize();}).create();
        menu.show();
    }
    private void updateInputModal() { inputGate.setModal(menuOpen||pinOpen||restConfirmOpen); selectHeld=false;optionsHeld=false; }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key=e.getKeyCode();
        if(key==KeyEvent.KEYCODE_HOME||key==KeyEvent.KEYCODE_POWER)return super.dispatchKeyEvent(e);
        if(menuOpen||pinOpen||restConfirmOpen)return super.dispatchKeyEvent(e);
        if(key==KeyEvent.KEYCODE_BACK){if(e.getAction()==KeyEvent.ACTION_UP)openMenu();return true;}
        if(key==KeyEvent.KEYCODE_BUTTON_SELECT||key==KeyEvent.KEYCODE_BUTTON_START){
            boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
            if(key==KeyEvent.KEYCODE_BUTTON_SELECT)selectHeld=down;else optionsHeld=down;
            if(selectHeld&&optionsHeld){selectHeld=false;optionsHeld=false;engine.neutralize();openMenu();return true;}
        }
        if((key==KeyEvent.KEYCODE_BUTTON_L2&&hasAnalogTrigger(e.getDevice(),true))||(key==KeyEvent.KEYCODE_BUTTON_R2&&hasAnalogTrigger(e.getDevice(),false)))return true;
        boolean gameKey=key>=KeyEvent.KEYCODE_BUTTON_A&&key<=KeyEvent.KEYCODE_BUTTON_MODE
            ||key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_MENU;
        if(!gameKey)return super.dispatchKeyEvent(e);
        if(key==KeyEvent.KEYCODE_BUTTON_MODE){if(e.getAction()==KeyEvent.ACTION_UP)openMenu();return true;}
        if(engine!=null&&!closing){if(inputGate.allowsGameplay())engine.keyFromDevice(key,e.getAction()==KeyEvent.ACTION_DOWN,e.getDeviceId());return true;}
        return super.dispatchKeyEvent(e);
    }
    private boolean hasAnalogTrigger(InputDevice d, boolean left) {
        return d!=null&&(d.getMotionRange(left?MotionEvent.AXIS_LTRIGGER:MotionEvent.AXIS_RTRIGGER)!=null||d.getMotionRange(left?MotionEvent.AXIS_BRAKE:MotionEvent.AXIS_GAS)!=null);
    }
    private float trigger(MotionEvent e, int axis) {
        InputDevice d=e.getDevice();InputDevice.MotionRange range=d==null?null:d.getMotionRange(axis,e.getSource());
        if(range==null&&d!=null)range=d.getMotionRange(axis);
        if(range==null)return 0;
        return Math.max(0,Math.min(1,(e.getAxisValue(axis)-range.getMin())/Math.max(.001f,range.getRange())));
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        boolean joystick=(e.getSource()&InputDevice.SOURCE_JOYSTICK)==InputDevice.SOURCE_JOYSTICK;
        if(!joystick||menuOpen||pinOpen||restConfirmOpen)return super.dispatchGenericMotionEvent(e);
        if(engine==null||closing||!inputGate.allowsGameplay())return true;
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
            engine.hatAxes(e.getDeviceId(),e.getAxisValue(MotionEvent.AXIS_HAT_X),e.getAxisValue(MotionEvent.AXIS_HAT_Y));
            engine.axes(e.getAxisValue(MotionEvent.AXIS_X),e.getAxisValue(MotionEvent.AXIS_Y),e.getAxisValue(MotionEvent.AXIS_Z),e.getAxisValue(MotionEvent.AXIS_RZ),Math.max(trigger(e,MotionEvent.AXIS_LTRIGGER),trigger(e,MotionEvent.AXIS_BRAKE)),Math.max(trigger(e,MotionEvent.AXIS_RTRIGGER),trigger(e,MotionEvent.AXIS_GAS)));
        }else if(e.getActionMasked()==MotionEvent.ACTION_CANCEL)engine.neutralize();
        return true;
    }
    @Override public void onBackPressed(){openMenu();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);inputGate.setFocused(focus);if(!focus&&engine!=null){selectHeld=false;optionsHeld=false;engine.neutralize();}}
    @Override protected void onPause(){super.onPause();inputGate.stop();if(connector!=null)connector.close();if(engine!=null){closing=true;engine.neutralize();engine.stop(false);}if(!isFinishing())finish();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(connector!=null)connector.close();if(engine!=null)engine.dispose();super.onDestroy();}
}
