// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Locale;

/** Native real-session presentation. Overlay state never claims to pause the remote game. */
public final class RealStreamActivity extends Activity implements SurfaceHolder.Callback {
    private static final int INK=0xffedf5ff, MUTED=0xffacbfd8, ACCENT=0xffb6e6ff;
    private NativeStreamEngine engine;
    private StreamWifiLock streamWifiLock;
    private LanConsoleConnector connector;
    private final StreamInputGate inputGate=new StreamInputGate();
    private StreamChordArbiter chord;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private FrameLayout root, videoFrame, modalLayer, loadingLayer;
    private LinearLayout loadingCard;
    private TextView loadingTitle, loadingHint, frameStallNotice;
    private Button loadingCancel;
    private final VideoReadiness readiness = new VideoReadiness();
    private final Runnable firstFrameDeadline = this::checkFirstFrameDeadline;
    private final Runnable watchFrameProgress = new Runnable(){public void run(){
        if(closing||terminal||presentationTestMode)return;
        updateFrameStallNotice();
        handler.postDelayed(this,1000);
    }};
    private SurfaceView video;
    private LinearLayout statusBar;
    private TextView status, telemetryHud;
    private Button menuHandle;
    private EditText pinInput;
    private boolean consoleReady, started, closing, resting, firstFrame, touchMode, statsVisible;
    private boolean terminal, connected;
    private int touchPointer = -1;
    private String modal="";
    private View firstModalAction;
    private long lastAxisNavigation, lastFrames;
    private int lastQuitCode = Integer.MIN_VALUE;
    private boolean presentationTestMode;
    // Network/decode parameters are immutable for this Activity's session attempt.
    private StreamSettings streamSettings;
    private String displayMode,statsMode;
    private StreamTelemetry telemetry;
    private final NativeDiagnostics diagnostics=new NativeDiagnostics();
    private final Runnable refreshTelemetry=new Runnable(){public void run(){if(!closing&&!terminal){renderTelemetryIfVisible();handler.postDelayed(this,500);}}};
    private final Runnable hideStatus=()->{if(firstFrame&&modal.isEmpty()&&!terminal)statusBar.setVisibility(View.GONE);};
    private final Runnable releasePs=()->{if(engine!=null)engine.psButton(false);};
    private final Runnable releaseTouchClick=()->{if(engine!=null)engine.touchClick(false);};

    private boolean zh(){return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("zh");}
    private String t(String chinese,String english){return zh()?chinese:english;}
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override protected void attachBaseContext(Context base){
        String language=base.getSharedPreferences("psRiftPreferences",MODE_PRIVATE).getString("language","system");
        if(!"system".equals(language)){
            Configuration configuration=new Configuration(base.getResources().getConfiguration());
            configuration.setLocale(Locale.forLanguageTag(language==null?"en":language));
            base=base.createConfigurationContext(configuration);
        }
        super.attachBaseContext(base);
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        streamSettings=StreamSettingsStore.load(this);
        telemetry=new StreamTelemetry(streamSettings.fps);
        displayMode=streamSettings.displayMode;statsMode=streamSettings.statsMode;
        presentationTestMode = io.github.brijoe.psrift.BuildConfig.DEBUG && getIntent().getBooleanExtra("presentationTestMode", false);
        streamWifiLock=new StreamWifiLock(this);
        if(!presentationTestMode)streamWifiLock.acquire();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();
        statsVisible=getSharedPreferences("psRiftPreferences",MODE_PRIVATE).getBoolean("streamStatsVisible",false);
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        videoFrame=new FrameLayout(this);videoFrame.setClipChildren(true);videoFrame.setClipToPadding(true);root.addView(videoFrame,new FrameLayout.LayoutParams(-1,-1));
        video=new SurfaceView(this);
        videoFrame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        videoFrame.addOnLayoutChangeListener((v,l,tp,r,b,ol,ot,or,ob)->fitVideo());
        statusBar=new LinearLayout(this);statusBar.setGravity(Gravity.CENTER_VERTICAL);
        statusBar.setPadding(dp(16),dp(8),dp(16),dp(8));statusBar.setBackground(glass(false));
        status=label(t("正在连接 PS5…","Connecting to PS5…"),13,INK);
        statusBar.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout.LayoutParams bar=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);bar.setMargins(dp(16),dp(14),dp(82),0);
        root.addView(statusBar,bar);
        menuHandle=button("•••",false,this::openMenu);menuHandle.setContentDescription(t("串流菜单","Stream menu"));
        FrameLayout.LayoutParams handle=new FrameLayout.LayoutParams(dp(54),dp(44),Gravity.TOP|Gravity.END);handle.setMargins(0,dp(14),dp(16),0);
        root.addView(menuHandle,handle);
        telemetryHud=label(t("等待统计…","Waiting for statistics…"),11,MUTED);
        telemetryHud.setPadding(dp(12),dp(9),dp(12),dp(9));telemetryHud.setBackground(glass(false));
        telemetryHud.setVisibility(statsVisible?View.VISIBLE:View.GONE);
        FrameLayout.LayoutParams hud=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);hud.setMargins(dp(16),dp(72),dp(88),0);
        root.addView(telemetryHud,hud);
        buildLoadingLayer();
        frameStallNotice=label(t("画面未更新","Video has not updated"),12,INK);
        frameStallNotice.setPadding(dp(12),dp(8),dp(12),dp(8));frameStallNotice.setBackground(glass(false));frameStallNotice.setVisibility(View.GONE);
        FrameLayout.LayoutParams stall=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);stall.bottomMargin=dp(18);root.addView(frameStallNotice,stall);
        modalLayer=new FrameLayout(this);modalLayer.setVisibility(View.GONE);modalLayer.setBackgroundColor(0x75030a16);
        modalLayer.setClickable(true);root.addView(modalLayer,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        focus(loadingCancel);
        engine=new NativeStreamEngine(new NativeStreamEngine.Listener(){
            public void onConnected(){if(!closing&&!terminal){
                connected=true;inputGate.setConnected(true);readiness.connected(SystemClock.elapsedRealtime());
                showStatus(t("已连接 · 等待画面","Connected · Waiting for video"),false);
                if(!firstFrame){showLoading(t("等待真实画面","Waiting for video"),t("已连接主机，正在准备解码画面","Console connected. Preparing decoded video"));
                    handler.removeCallbacks(firstFrameDeadline);handler.postDelayed(firstFrameDeadline,VideoReadiness.FIRST_FRAME_TIMEOUT_MS);}
            }}
            public void onQuit(int code,boolean error){
                lastQuitCode=code;
                if(closing||terminal)return;
                connected=false;started=false;inputGate.setConnected(false);resetInput();
                if(resting){resting=false;showResult(error?t("待机请求未完成","Rest request failed"):t("待机请求已发送","Rest requested"),
                    error?t("未确认主机待机。","Console rest was not confirmed."):t("发送请求不代表主机已进入待机。","Request sent; console rest is not confirmed."),false);return;}
                showResult(t("连接已结束","Session ended"),error?t("检查网络与主机后重试。","Check the network and console, then retry."):t("已断开连接。","Disconnected."),error);
            }
            public void onLoginPinRequested(boolean incorrect){askPin(incorrect);}
            public void onFrameStats(long frames){
                if(closing||terminal)return;lastFrames=frames;
                if(readiness.rendered(frames,SystemClock.elapsedRealtime())){
                    firstFrame=true;handler.removeCallbacks(firstFrameDeadline);hideLoading();
                    showStatus(t("已开始串流","Stream started"),true);
                    handler.removeCallbacks(watchFrameProgress);handler.postDelayed(watchFrameProgress,1000);
                }
                updateFrameStallNotice();
            }
            public void onUnavailable(){if(!closing){connected=false;inputGate.setConnected(false);showResult(t("串流内核不可用","Streaming backend unavailable"),t("返回后重新连接，或检查安装版本。","Reconnect or check the installed build."),true);}}
        });
        engine.setDiagnosticsListener(values->diagnostics.sample(values,SystemClock.elapsedRealtime()));
        engine.setStatsListener(sample->{
            long now=SystemClock.elapsedRealtime();
            telemetry.sample(now,sample.getBitrateMbps(),sample.getPacketLoss(),sample.getPingMs(),sample.getFramesRendered(),sample.getDecodeMsAverage(),sample.getDecodeMsMax(),sample.getFrameGapMsMax(),sample.getAudioBufferMs());
        });
        handler.post(refreshTelemetry);
        chord=new StreamChordArbiter(KeyEvent.KEYCODE_BUTTON_SELECT,KeyEvent.KEYCODE_BUTTON_START,
            new StreamChordArbiter.Scheduler(){
                public Object schedule(Runnable task,long delay){handler.postDelayed(task,delay);return task;}
                public void cancel(Object token){if(token instanceof Runnable)handler.removeCallbacks((Runnable)token);}
            },new StreamChordArbiter.Output(){
                public void key(int device,int code,boolean down){if(engine!=null)engine.keyFromDevice(code,down,device);}
                public void openMenu(){RealStreamActivity.this.openMenu();}
            });
        video.getHolder().addCallback(this);
        video.setOnTouchListener((v,event)->{
            if(!touchMode){if(event.getActionMasked()==MotionEvent.ACTION_UP)showStatus(currentStatus(),true);return true;}
            if(!inputGate.allowsGameplay()||closing)return true;
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN)touchPointer=event.getPointerId(0);
            if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_MOVE){int index=event.findPointerIndex(touchPointer);if(index>=0)engine.touch(event.getX(index)/Math.max(1,v.getWidth()),event.getY(index)/Math.max(1,v.getHeight()),true);}
            else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL||(action==MotionEvent.ACTION_POINTER_UP&&event.getPointerId(event.getActionIndex())==touchPointer)){touchPointer=-1;engine.touch(0,0,false);}
            return true;
        });
    }
    private void buildLoadingLayer(){
        loadingLayer=new FrameLayout(this);loadingLayer.setClickable(true);
        GradientDrawable base=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff132e43,0xff111e35,0xff2a2240});
        GradientDrawable glow=new GradientDrawable();glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{0x2847b9ed,0x0047b9ed});glow.setGradientCenter(.50f,.43f);glow.setGradientRadius(dp(260));
        loadingLayer.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base,glow}));
        // This is a status stage, not a modal dialog: no enclosing card or border.
        loadingCard=new LinearLayout(this);loadingCard.setOrientation(LinearLayout.VERTICAL);loadingCard.setGravity(Gravity.CENTER_HORIZONTAL);
        loadingCard.setPadding(dp(18),dp(8),dp(18),dp(8));
        android.widget.ImageView mark=new android.widget.ImageView(this);mark.setImageResource(io.github.brijoe.psrift.R.drawable.psrift_mark);
        LinearLayout.LayoutParams icon=new LinearLayout.LayoutParams(dp(64),dp(64));icon.bottomMargin=dp(12);loadingCard.addView(mark,icon);
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleSmall);progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams spinner=new LinearLayout.LayoutParams(dp(25),dp(25));spinner.gravity=Gravity.CENTER_HORIZONTAL;spinner.bottomMargin=dp(18);loadingCard.addView(progress,spinner);
        loadingTitle=label("",25,INK);loadingTitle.setGravity(Gravity.CENTER);loadingTitle.setTypeface(null,Typeface.NORMAL);loadingCard.addView(loadingTitle,new LinearLayout.LayoutParams(-1,-2));
        loadingHint=label("",13,MUTED);loadingHint.setGravity(Gravity.CENTER);loadingHint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams hint=new LinearLayout.LayoutParams(-1,-2);hint.topMargin=dp(9);hint.bottomMargin=dp(24);loadingCard.addView(loadingHint,hint);
        loadingCancel=button(t("取消","Cancel"),false,this::cancelLoading);loadingCancel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cancel=new LinearLayout.LayoutParams(dp(164),dp(48));loadingCard.addView(loadingCancel,cancel);
        FrameLayout.LayoutParams card=new FrameLayout.LayoutParams(dp(400),-2,Gravity.CENTER);card.setMargins(dp(18),dp(18),dp(18),dp(18));loadingLayer.addView(loadingCard,card);
        root.addView(loadingLayer,new FrameLayout.LayoutParams(-1,-1));
        showLoading(t("准备连接 PS5","Preparing your PS5"),t("检查主机与网络状态","Checking console and network"));
    }
    private boolean isLoading(){return !firstFrame&&!terminal&&!closing&&loadingLayer!=null&&loadingLayer.getVisibility()==View.VISIBLE;}
    private void showLoading(String title,String hint){
        if(firstFrame||terminal||closing||loadingLayer==null)return;
        boolean wasHidden=loadingLayer.getVisibility()!=View.VISIBLE;
        loadingTitle.setText(title);loadingHint.setText(hint);loadingLayer.setVisibility(View.VISIBLE);
        if(wasHidden||getCurrentFocus()==null)focus(loadingCancel);
    }
    private void hideLoading(){if(loadingLayer!=null)loadingLayer.setVisibility(View.GONE);}
    private void cancelLoading(){
        if(firstFrame||closing||terminal)return;
        closing=true;if(streamWifiLock!=null)streamWifiLock.release();readiness.stop();clearReadinessTimers();inputGate.stop();resetInput();
        if(connector!=null)connector.close();if(engine!=null)engine.stop(false);finish();
    }
    private void checkFirstFrameDeadline(){
        if(closing||terminal||presentationTestMode||"pin".equals(modal))return;
        if(readiness.firstFrameTimedOut(SystemClock.elapsedRealtime())){
            if(connector!=null)connector.close();if(engine!=null)engine.stop(false);
            showResult(t("没有收到画面","No video received"),t("连接已停止，请重试或返回首页","Connection stopped. Retry or return home"),true);
        }
    }
    private void clearReadinessTimers(){handler.removeCallbacks(firstFrameDeadline);handler.removeCallbacks(watchFrameProgress);}
    private void updateFrameStallNotice(){
        if(frameStallNotice==null)return;
        boolean stalled=!closing&&!terminal&&modal.isEmpty()&&readiness.frameCounterStalled(SystemClock.elapsedRealtime());
        frameStallNotice.setVisibility(stalled?View.VISIBLE:View.GONE);
    }
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);}
    private void fitVideo(){
        int[] size=VideoFit.forMode(videoFrame.getWidth(),videoFrame.getHeight(),displayMode);
        if(size[0]>0&&size[1]>0){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)video.getLayoutParams();if(p.width!=size[0]||p.height!=size[1]){p.width=size[0];p.height=size[1];p.gravity=Gravity.CENTER;video.setLayoutParams(p);}}
    }
    private String currentStatus(){return touchMode?t("触摸板 · 触屏滑动","Touchpad · Swipe the screen"):firstFrame?t("正在串流","Streaming"):connected?t("已连接 · 等待画面","Connected · Waiting for video"):t("正在连接 PS5…","Connecting to PS5…");}
    private void showStatus(String text,boolean hideLater){
        if(status==null)return;status.setText(text);statusBar.setVisibility(View.VISIBLE);handler.removeCallbacks(hideStatus);
        if(hideLater&&firstFrame)handler.postDelayed(hideStatus,2500);
    }
    /** Called by the native-statistics adapter; unknown/unavailable values must already be formatted as —. */
    private void renderTelemetryIfVisible(){
        if(!closing&&!terminal&&statsVisible&&telemetryHud.getVisibility()==View.VISIBLE){
            long now=SystemClock.elapsedRealtime();
            if("SIMPLE".equals(statsMode)){
                StreamTelemetry.Snapshot sample=telemetry.snapshot(now);
                String text=statNumber(sample.bitrateMbps,1)+" Mbps · "+statNumber(sample.fps,1)+" fps\n"
                    +t("丢包 ","Loss ")+statNumber(sample.lossPercent,2)+"% · "+t("连接 RTT ","Connection RTT ")+statNumber(sample.connectionRttMs,1)+" ms";
                updateTelemetry(text);
            }else updateTelemetry(telemetry.format(zh(),now));
        }
    }
    private static String statNumber(double value,int decimals){return Double.isFinite(value)?String.format(Locale.ROOT,"%."+decimals+"f",value):"—";}
    public void updateTelemetry(String text){if(closing||terminal||!statsVisible)return;telemetryHud.setText(text==null?t("统计不可用","Statistics unavailable"):text);}
    private GradientDrawable glass(boolean bright){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,bright?new int[]{0xe5d6f3ff,0xdf9cb8eb}:new int[]{0xef263c59,0xf0152038});
        d.setCornerRadius(dp(22));d.setStroke(dp(1),bright?0xffdff7ff:0x7589b4df);return d;
    }
    private TextView label(String text,float size,int color){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setLineSpacing(dp(2),1.05f);return v;}
    private Button button(String text,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(text);b.setTextSize(14);b.setAllCaps(false);b.setTextColor(primary?0xff122039:INK);
        b.setMinHeight(dp(46));b.setMinimumHeight(dp(46));b.setPadding(dp(16),dp(9),dp(16),dp(9));b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        StateListDrawable background=new StateListDrawable();
        GradientDrawable focused=glass(primary);focused.setStroke(dp(2),ACCENT);
        background.addState(new int[]{android.R.attr.state_focused},focused);background.addState(new int[]{android.R.attr.state_pressed},glass(true));background.addState(new int[]{},glass(primary));
        b.setBackground(background);b.setFocusable(true);b.setFocusableInTouchMode(true);
        b.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)v.requestFocus();return false;});
        b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout panel(String title,String note,boolean side){
        resetInput();inputGate.setModal(true);handler.removeCallbacks(hideStatus);statusBar.setVisibility(View.GONE);
        modalLayer.removeAllViews();modalLayer.setVisibility(View.VISIBLE);firstModalAction=null;
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(22),dp(18),dp(22),dp(18));card.setBackground(glass(false));
        TextView heading=label(title,23,INK);heading.setTypeface(null,Typeface.BOLD);card.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        if(note!=null&&!note.isEmpty()){TextView caption=label(note,12,MUTED);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(8);p.bottomMargin=dp(9);card.addView(caption,p);}
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(card,new ScrollView.LayoutParams(-1,-2));
        FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(Math.min(dp(side?350:440),Math.max(dp(230),(root.getWidth()>0?root.getWidth():getResources().getDisplayMetrics().widthPixels)-dp(36))),Math.max(dp(160),(root.getHeight()>0?root.getHeight():getResources().getDisplayMetrics().heightPixels)-dp(36)),side?Gravity.END|Gravity.CENTER_VERTICAL:Gravity.CENTER);
        bounds.setMargins(dp(18),dp(18),dp(18),dp(18));modalLayer.addView(scroll,bounds);
        return card;
    }
    private Button addAction(LinearLayout card,String title,boolean primary,Runnable action){Button b=button(title,primary,action);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(8);card.addView(b,p);if(firstModalAction==null)firstModalAction=b;return b;}
    private void focus(View view){view.post(()->{if(!closing&&view.isShown())view.requestFocus();});}
    private void dismissPanel(){
        if(pinInput!=null){pinInput.setText("");pinInput=null;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);}
        modal="";modalLayer.removeAllViews();modalLayer.setVisibility(View.GONE);inputGate.setModal(false);resetInput();
        showStatus(currentStatus(),true);if(isLoading())loadingCancel.requestFocus();else menuHandle.requestFocus();
        updateFrameStallNotice();
    }
    private void openMenu(){
        if(closing||terminal||resting)return;
        if("pin".equals(modal)||"rest".equals(modal))return;
        modal="menu";
        LinearLayout card=panel(t("串流菜单","Stream menu"),t("不会暂停主机上的游戏","Does not pause your PS5 game"),true);
        addAction(card,t("继续游戏","Resume"),true,this::dismissPanel);
        addAction(card,t("PS 键","PS button"),false,()->{dismissPanel();handler.post(()->pulsePs());});
        addAction(card,touchMode?t("关闭触摸板模式","Turn touchpad off"):t("触摸板模式","Touchpad mode"),false,()->{touchMode=!touchMode;dismissPanel();});
        addAction(card,t("触摸板按压","Touchpad click"),false,()->{dismissPanel();handler.post(()->pulseTouch());});
        addAction(card,statsVisible?t("隐藏实时状态","Hide live statistics"):t("显示实时状态","Show live statistics"),false,()->{statsVisible=!statsVisible;getSharedPreferences("psRiftPreferences",MODE_PRIVATE).edit().putBoolean("streamStatsVisible",statsVisible).apply();telemetryHud.setVisibility(statsVisible?View.VISIBLE:View.GONE);renderTelemetryIfVisible();openMenu();});
        addAction(card,t("画面比例：","Display: ")+displayModeLabel(displayMode),false,this::showDisplayPanel);
        addAction(card,t("统计模式：","Stats mode: ")+("SIMPLE".equals(statsMode)?t("简洁","Simple"):t("详细","Detailed")),false,this::showStatsPanel);
        addAction(card,t("断开连接","Disconnect"),false,this::showEndPanel);
        focus(firstModalAction);
    }
    private String displayModeLabel(String mode){
        if("FILL".equals(mode))return t("填满裁切","Fill / crop");
        if("STRETCH".equals(mode))return t("拉伸","Stretch");
        return t("适应","Fit");
    }
    private void showDisplayPanel(){
        if(closing||terminal||resting)return;
        modal="display";
        LinearLayout card=panel(t("画面比例","Display mode"),t("仅改变显示范围，不改变串流分辨率。填满会裁切，拉伸会变形。","Display bounds only, not stream resolution. Fill crops; stretch distorts."),true);
        View selected=null;
        for(String mode:new String[]{"FIT","FILL","STRETCH"}){
            final String value=mode;
            Button choice=addAction(card,displayModeLabel(value),value.equals(displayMode),()->{
                displayMode=value;getSharedPreferences("psRiftPreferences",MODE_PRIVATE).edit().putString("displayMode",value).apply();fitVideo();showDisplayPanel();
            });
            if(value.equals(displayMode))selected=choice;
        }
        addAction(card,t("返回菜单","Back to menu"),false,this::openMenu);focus(selected==null?firstModalAction:selected);
    }
    private void showStatsPanel(){
        if(closing||terminal||resting)return;
        modal="stats";
        LinearLayout card=panel(t("统计模式","Statistics mode"),t("仅调整面板显示；连接 RTT 不是端到端输入延迟。","Display only. Connection RTT is not end-to-end input latency."),true);
        View selected=null;
        for(String mode:new String[]{"SIMPLE","DETAIL"}){
            final String value=mode;
            Button choice=addAction(card,"SIMPLE".equals(value)?t("简洁","Simple"):t("详细","Detailed"),value.equals(statsMode),()->{
                statsMode=value;getSharedPreferences("psRiftPreferences",MODE_PRIVATE).edit().putString("statsMode",value).apply();renderTelemetryIfVisible();showStatsPanel();
            });
            if(value.equals(statsMode))selected=choice;
        }
        addAction(card,t("返回菜单","Back to menu"),false,this::openMenu);focus(selected==null?firstModalAction:selected);
    }
    private void showEndPanel(){
        modal="end";LinearLayout card=panel(t("结束串流？","End this stream?"),null,false);
        addAction(card,t("只断开 · PS5 继续运行","Disconnect · Keep PS5 running"),true,this::finish);
        addAction(card,t("断开并让 PS5 待机","Disconnect & rest PS5"),false,this::showRestPanel);
        addAction(card,t("继续游戏","Keep playing"),false,this::dismissPanel);focus(firstModalAction);
    }
    private void showRestPanel(){
        modal="rest";LinearLayout card=panel(t("让 PS5 待机？","Rest your PS5?"),t("会中断其他人对主机的使用","This interrupts other use of your console"),false);
        Button cancel=addAction(card,t("取消","Cancel"),true,this::showEndPanel);
        addAction(card,t("确认待机","Confirm rest"),false,()->{resting=true;inputGate.stop();resetInput();modal="waiting";panel(t("正在请求待机…","Requesting rest…"),t("请求发送不代表主机已待机","A sent request does not confirm rest mode"),false);engine.stop(true);});focus(cancel);
    }
    private void pulsePs(){if(closing||terminal||!inputGate.allowsGameplay())return;handler.removeCallbacks(releasePs);engine.psButton(true);handler.postDelayed(releasePs,120);}
    private void pulseTouch(){if(closing||terminal||!inputGate.allowsGameplay())return;handler.removeCallbacks(releaseTouchClick);engine.touchClick(true);handler.postDelayed(releaseTouchClick,120);}
    private void askPin(boolean incorrect){
        if(closing||terminal)return;handler.removeCallbacks(firstFrameDeadline);modal="pin";getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout card=panel(t("主机登录 PIN","Console login PIN"),incorrect?t("PIN 不正确，请重试","Incorrect PIN. Try again"):t("四位用户 PIN，不是八位配对码","Four-digit user PIN, not the pairing code"),false);
        pinInput=new EditText(this);pinInput.setTextColor(INK);pinInput.setSingleLine(true);pinInput.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);pinInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});pinInput.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789"));pinInput.setSaveEnabled(false);pinInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);card.addView(pinInput,new LinearLayout.LayoutParams(-1,dp(48)));
        addAction(card,t("确认","Confirm"),true,()->{String value=pinInput.getText().toString();if(!value.matches("[0-9]{4}")){pinInput.setError(t("请输入四位数字","Enter four digits"));return;}dismissPanel();engine.setLoginPin(value);if(!firstFrame&&!presentationTestMode)handler.postDelayed(firstFrameDeadline,VideoReadiness.FIRST_FRAME_TIMEOUT_MS);});
        addAction(card,t("断开","Disconnect"),false,this::finish);focus(pinInput);
    }
    private void showResult(String title,String message,boolean retry){
        if(closing)return;if(streamWifiLock!=null)streamWifiLock.release();terminal=true;readiness.stop();clearReadinessTimers();hideLoading();if(frameStallNotice!=null)frameStallNotice.setVisibility(View.GONE);connected=false;inputGate.setConnected(false);resetInput();modal="result";
        LinearLayout card=panel(title,message,false);
        if(retry)addAction(card,t("重新连接","Reconnect"),true,()->{Intent next=new Intent(this,RealStreamActivity.class);closing=true;startActivity(next);finish();});
        Button back=addAction(card,t("返回首页","Back to home"),!retry,this::finish);focus(retry?firstModalAction:back);
    }
    private void resetInput(){
        if(chord!=null)chord.reset();handler.removeCallbacks(releasePs);handler.removeCallbacks(releaseTouchClick);
        touchPointer=-1;lastAxisNavigation=0;
        if(engine!=null){engine.touch(0,0,false);engine.psButton(false);engine.touchClick(false);engine.neutralize();}
    }
    private void matchStreamFrameRate(android.view.Surface surface){
        // Same seamless-only source-rate hint as the pinned upstream; never forces a black-screen mode switch.
        if(android.os.Build.VERSION.SDK_INT<30||surface==null||!surface.isValid())return;
        try {
            if(android.os.Build.VERSION.SDK_INT>=31)surface.setFrameRate(streamSettings.fps,android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS);
            else surface.setFrameRate(streamSettings.fps,android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
        } catch(IllegalArgumentException|IllegalStateException ignored) { /* Unsupported hints must not abort streaming. */ }
    }
    @Override public void surfaceCreated(SurfaceHolder holder){
        matchStreamFrameRate(holder.getSurface());
        if(presentationTestMode){showStatus(t("界面回归 · 未建立串流","UI regression · No stream"),false);showLoading(t("加载画面 · 界面回归","Loading video · UI regression"),t("仅验证界面，不建立串流","Presentation check only. No stream is started"));return;}
        if(closing||terminal)return;ConsoleStore store=new ConsoleStore(this);
        if(!store.isPaired()){showResult(t("请先配对 PS5","Pair your PS5 first"),t("返回首页添加主机","Add your console from the home screen"),false);return;}
        if(started){engine.setSurface(holder.getSurface());return;}
        if(!consoleReady){
            if(connector!=null)return;
            connector=new LanConsoleConnector(new LanConsoleConnector.Listener(){
                public void onChecking(){if(!closing&&!terminal){showStatus(t("正在检查主机…","Checking console…"),false);showLoading(t("正在检查主机","Checking your console"),t("确认 PS5 已连接到网络","Checking that your PS5 is reachable"));}}
                public void onWakeRequested(){if(!closing&&!terminal){showStatus(t("唤醒请求已发送 · 等待 PS5","Wake requested · Waiting for PS5"),false);showLoading(t("正在唤醒 PS5","Waking your PS5"),t("请求已发送，等待主机就绪","Request sent. Waiting for the console to be ready"));}}
                public void onReady(boolean confirmed){if(!closing&&!terminal){consoleReady=true;if(video.getHolder().getSurface().isValid())surfaceCreated(video.getHolder());}}
                public void onFailure(){if(!closing)showResult(t("主机尚未就绪","Console not ready"),t("检查待机联网与网络开机设置；完全关机无法唤醒","Check rest-mode internet and network wake settings. Fully powered-off consoles cannot wake"),true);}
            });
            byte[] wakeKey=store.getRegistKey();try{connector.prepare(store.getHost(),wakeKey);}finally{Arrays.fill(wakeKey,(byte)0);}return;
        }
        started=true;showStatus(t("正在连接 PS5…","Connecting to PS5…"),false);
        showLoading(t("正在建立串流","Starting your stream"),t("连接主机并准备音视频","Connecting and preparing audio and video"));
        boolean hevc="H265".equals(streamSettings.codec);
        if(hevc&&!VideoCodecSupport.supportsHevc(streamSettings.width,streamSettings.height,streamSettings.fps)){
            showResult(t("当前设备未报告所需 H.265 解码能力","Required H.265 decoding capability unavailable"),t("请在设置切回 H.264 后重试","Select H.264 in Settings, then retry"),false);return;
        }
        byte[] registration=store.getRegistKey(),secret=store.getRpKey();
        try{engine.start(store.getHost(),registration,secret,streamSettings.width,streamSettings.height,streamSettings.bitrateKbps,holder.getSurface(),hevc?com.metallic.chiaki.lib.Codec.CODEC_H265:com.metallic.chiaki.lib.Codec.CODEC_H264,streamSettings.fps);}
        finally{Arrays.fill(registration,(byte)0);Arrays.fill(secret,(byte)0);}
    }
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){matchStreamFrameRate(holder.getSurface());if(engine!=null&&!closing&&!terminal)engine.setSurface(holder.getSurface());}
    @Override public void surfaceDestroyed(SurfaceHolder holder){if(engine!=null)engine.setSurface(null);}
    private void back(){
        if(closing||resting)return;
        if(isLoading()&&modal.isEmpty()){cancelLoading();return;}
        switch(modal){case "pin":finish();return;case "rest":showEndPanel();return;case "end":case "display":case "stats":openMenu();return;case "menu":dismissPanel();return;case "result":finish();return;default:openMenu();}
    }
    private boolean systemKey(int key){return key==KeyEvent.KEYCODE_HOME||key==KeyEvent.KEYCODE_POWER||key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN||key==KeyEvent.KEYCODE_VOLUME_MUTE;}
    private boolean gameKey(int key){return key>=KeyEvent.KEYCODE_BUTTON_A&&key<=KeyEvent.KEYCODE_BUTTON_MODE||key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_MENU;}
    private boolean navigate(int direction){View current=getCurrentFocus();if(current==null){if(firstModalAction!=null)firstModalAction.requestFocus();return true;}View next=current.focusSearch(direction);if(next!=null&&isInside(next,modalLayer))next.requestFocus();return true;}
    private boolean isInside(View child,View ancestor){for(View v=child;v!=null;){if(v==ancestor)return true;android.view.ViewParent p=v.getParent();v=p instanceof View?(View)p:null;}return false;}
    private int direction(int code){switch(code){case KeyEvent.KEYCODE_DPAD_LEFT:return View.FOCUS_LEFT;case KeyEvent.KEYCODE_DPAD_RIGHT:return View.FOCUS_RIGHT;case KeyEvent.KEYCODE_DPAD_UP:return View.FOCUS_UP;case KeyEvent.KEYCODE_DPAD_DOWN:return View.FOCUS_DOWN;default:return 0;}}
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int key=event.getKeyCode();if(systemKey(key))return super.dispatchKeyEvent(event);
        if(event.getAction()!=KeyEvent.ACTION_DOWN&&event.getAction()!=KeyEvent.ACTION_UP)return super.dispatchKeyEvent(event);
        boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
        if(key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_BUTTON_MODE){if(!down)back();return true;}
        if(!modal.isEmpty()){
            if(key==KeyEvent.KEYCODE_BUTTON_B){if(!down)back();return true;}
            if(key==KeyEvent.KEYCODE_BUTTON_A){if(!down){View v=getCurrentFocus();if(v instanceof Button)v.performClick();else if("pin".equals(modal)&&firstModalAction!=null)firstModalAction.performClick();}return true;}
            int dir=direction(key);if(dir!=0){if(down)navigate(dir);return true;}
            return gameKey(key)||super.dispatchKeyEvent(event);
        }
        if(isLoading()){
            if(key==KeyEvent.KEYCODE_BUTTON_B){if(!down)cancelLoading();return true;}
            if(key==KeyEvent.KEYCODE_BUTTON_A){if(!down)loadingCancel.performClick();return true;}
            if(direction(key)!=0){if(down)loadingCancel.requestFocus();return true;}
            if(gameKey(key))return true;
        }
        if(!gameKey(key))return super.dispatchKeyEvent(event);
        if(down&&event.getRepeatCount()>0)return true;
        if(closing||terminal||!inputGate.allowsGameplay())return true;
        if((key==KeyEvent.KEYCODE_BUTTON_L2&&hasAnalogTrigger(event.getDevice(),true))||(key==KeyEvent.KEYCODE_BUTTON_R2&&hasAnalogTrigger(event.getDevice(),false)))return true;
        if(event.getAction()==KeyEvent.ACTION_DOWN||event.getAction()==KeyEvent.ACTION_UP)chord.key(event.getDeviceId(),key,down);
        return true;
    }
    private boolean hasAnalogTrigger(InputDevice device,boolean left){return device!=null&&(device.getMotionRange(left?MotionEvent.AXIS_LTRIGGER:MotionEvent.AXIS_RTRIGGER)!=null||device.getMotionRange(left?MotionEvent.AXIS_BRAKE:MotionEvent.AXIS_GAS)!=null);}
    private float trigger(MotionEvent event,int axis){InputDevice device=event.getDevice();InputDevice.MotionRange range=device==null?null:device.getMotionRange(axis,event.getSource());if(range==null&&device!=null)range=device.getMotionRange(axis);if(range==null)return 0;return Math.max(0,Math.min(1,(event.getAxisValue(axis)-range.getMin())/Math.max(.001f,range.getRange())));}
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){
        if((event.getSource()&InputDevice.SOURCE_JOYSTICK)!=InputDevice.SOURCE_JOYSTICK)return super.dispatchGenericMotionEvent(event);
        if(!modal.isEmpty()){
            float x=event.getAxisValue(MotionEvent.AXIS_X),y=event.getAxisValue(MotionEvent.AXIS_Y);
            float hx=event.getAxisValue(MotionEvent.AXIS_HAT_X),hy=event.getAxisValue(MotionEvent.AXIS_HAT_Y);if(Math.abs(hx)>.5f||Math.abs(hy)>.5f){x=hx;y=hy;}
            if(Math.abs(x)<.55f&&Math.abs(y)<.55f){lastAxisNavigation=0;return true;}
            long now=event.getEventTime();if(lastAxisNavigation==0||now-lastAxisNavigation>=220){lastAxisNavigation=now;navigate(Math.abs(x)>Math.abs(y)?x<0?View.FOCUS_LEFT:View.FOCUS_RIGHT:y<0?View.FOCUS_UP:View.FOCUS_DOWN);}return true;
        }
        if(isLoading()){loadingCancel.requestFocus();return true;}
        if(engine==null||closing||!inputGate.allowsGameplay())return true;
        if(event.getActionMasked()==MotionEvent.ACTION_MOVE){
            engine.hatAxes(event.getDeviceId(),event.getAxisValue(MotionEvent.AXIS_HAT_X),event.getAxisValue(MotionEvent.AXIS_HAT_Y));
            engine.axes(event.getAxisValue(MotionEvent.AXIS_X),event.getAxisValue(MotionEvent.AXIS_Y),event.getAxisValue(MotionEvent.AXIS_Z),event.getAxisValue(MotionEvent.AXIS_RZ),Math.max(trigger(event,MotionEvent.AXIS_LTRIGGER),trigger(event,MotionEvent.AXIS_BRAKE)),Math.max(trigger(event,MotionEvent.AXIS_RTRIGGER),trigger(event,MotionEvent.AXIS_GAS)));
        }else if(event.getActionMasked()==MotionEvent.ACTION_CANCEL)resetInput();return true;
    }
    @Override public void onBackPressed(){back();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);inputGate.setFocused(focus);if(!focus)resetInput();else immersive();}
    @Override protected void onPause(){super.onPause();if(streamWifiLock!=null)streamWifiLock.release();readiness.stop();clearReadinessTimers();inputGate.stop();closing=true;resetInput();if(connector!=null)connector.close();if(engine!=null)engine.stop(false);if(!isFinishing())finish();}
    @Override protected void onDestroy(){if(streamWifiLock!=null)streamWifiLock.release();readiness.stop();clearReadinessTimers();if(chord!=null)chord.reset();handler.removeCallbacksAndMessages(null);if(connector!=null)connector.close();if(engine!=null)engine.dispose();super.onDestroy();}
}
