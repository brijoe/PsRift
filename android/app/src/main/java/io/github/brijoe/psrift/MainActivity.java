package io.github.brijoe.psrift;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import io.github.brijoe.psrift.stream.ConsoleStore;
import io.github.brijoe.psrift.stream.PairingActivity;
import io.github.brijoe.psrift.stream.RealStreamActivity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Offline native interaction study. No network, pairing or remote input implementation. */
public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(12, 18, 35);
    private static final int CARD = Color.rgb(27, 38, 45);
    private static final int INK = Color.rgb(239, 245, 255);
    private static final int MUTED = Color.rgb(167, 185, 208);
    private static final int LIME = Color.rgb(169, 227, 250);
    private static final String PREFS = "psRiftPreferences";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<Integer> heldButtons = new HashSet<>();
    private String screen = "home";
    private LinearLayout shell;
    private FrameLayout content;
    private TextView buttonReadout;
    private TextView axesReadout;
    private TextView devicesReadout;
    private TextView connectionSteps;
    private Dialog activeDialog;
    private final SessionModel session = new SessionModel();
    private long lastAxisNavigation;
    private boolean needsResumeRender;

    @Override protected void attachBaseContext(Context base) {
        String code = base.getSharedPreferences(PREFS, MODE_PRIVATE).getString("language", "system");
        if (!"system".equals(code)) {
            Configuration config = new Configuration(base.getResources().getConfiguration());
            config.setLocale(Locale.forLanguageTag(code));
            base = base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (savedInstanceState != null) {
            String restored = savedInstanceState.getString("screen", "home");
            if ("settings".equals(restored) || "input".equals(restored)) screen = restored;
        }
        String savedPicture = getSharedPreferences(PREFS, MODE_PRIVATE).getString("picture", "BALANCED");
        try { session.setPicture(SessionModel.Picture.valueOf(savedPicture)); }
        catch (IllegalArgumentException ignored) { session.setPicture(SessionModel.Picture.BALANCED); }
        render();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 100) render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("screen", screen);
        super.onSaveInstanceState(state);
    }

    @Override protected void onPause() {
        cancelSimulation();
        heldButtons.clear();
        buttonReadout = null;
        axesReadout = null;
        lastAxisNavigation = 0;
        if (activeDialog != null) {
            activeDialog.dismiss();
            activeDialog = null;
        }
        if ("connecting".equals(screen) || "stream".equals(screen)) screen = "home";
        needsResumeRender = true;
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (needsResumeRender) {
            needsResumeRender = false;
            render();
        }
    }

    @Override protected void onDestroy() {
        cancelSimulation();
        session.dispose();
        super.onDestroy();
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    private LinearLayout row() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private TextView text(String value, float size, int color) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(dp(2), 1.08f);
        return v;
    }
    private void addText(LinearLayout parent, int resource, float size, int color, int bottom) {
        TextView v = text(getString(resource), size, color);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(bottom);
        parent.addView(v, p);
    }
    private GradientDrawable shape(int color, int stroke, int width) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(80, 149, 187, 225), Color.argb(95, 45, 60, 97), Color.argb(100, 31, 42, 70)});
        d.setCornerRadius(dp(24));
        d.setStroke(dp(1), Color.argb(95, 215, 236, 255));
        return d;
    }
    private GradientDrawable controlSurface(boolean primary, boolean focused) {
        int[] colors = primary
                ? new int[]{Color.rgb(208, 242, 255), Color.rgb(151, 190, 245)}
                : new int[]{Color.argb(focused ? 140 : 65, 160, 194, 236), Color.argb(115, 41, 53, 89)};
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(focused ? 2 : 1), Color.argb(focused ? 245 : 75, 220, 240, 255));
        return d;
    }
    private Button button(String label, boolean primary, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(14);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setTextColor(primary ? BG : INK);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setMinWidth(0);
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, controlSurface(primary, true));
        states.addState(new int[]{android.R.attr.state_pressed}, controlSurface(true, true));
        states.addState(new int[]{}, controlSurface(primary, false));
        b.setBackground(states);
        b.setElevation(dp(primary ? 8 : 3));
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        // Focus on down so Android does not consume the first tap only to focus.
        b.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) view.requestFocus();
            return false;
        });
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(8);
        b.setLayoutParams(p);
        return b;
    }
    private Button button(int label, boolean primary, Runnable action) {
        return button(getString(label), primary, action);
    }
    private void focus(View view) { view.post(view::requestFocus); }

    private void render() {
        if ("connecting".equals(screen) || "stream".equals(screen)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        buttonReadout = null;
        axesReadout = null;
        devicesReadout = null;
        shell = column();
        shell.setBackgroundColor(Color.TRANSPARENT);
        shell.setPadding(dp(28), dp(14), dp(28), dp(10));
        LinearLayout header = row();
        ImageView brandMark = new ImageView(this);
        brandMark.setImageResource(R.drawable.psrift_mark);
        header.addView(brandMark, new LinearLayout.LayoutParams(dp(43), dp(43)));
        TextView brand = text("PsRift", 22, INK);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = text(getString(R.string.prototype), 10, LIME);
        badge.setGravity(Gravity.END);
        header.addView(badge, new LinearLayout.LayoutParams(-2, -2));
        shell.addView(header, new LinearLayout.LayoutParams(-1, dp(42)));
        View line = new View(this);
        line.setBackgroundColor(Color.rgb(39, 51, 57));
        shell.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        content = new FrameLayout(this);
        shell.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView foot = text(getString(R.string.footer), 10, MUTED);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        shell.addView(foot, new LinearLayout.LayoutParams(-1, dp(29)));
        FrameLayout stage = new FrameLayout(this);
        stage.addView(new AuraView(this), new FrameLayout.LayoutParams(-1, -1));
        stage.addView(shell, new FrameLayout.LayoutParams(-1, -1));
        setContentView(stage);
        switch (screen) {
            case "input": renderInput(); break;
            case "settings": renderSettings(); break;
            case "connecting": renderConnecting(); break;
            case "error": renderError(); break;
            case "stream": renderStream(); break;
            default: renderHome();
        }
    }

    private LinearLayout paddedBody() {
        LinearLayout body = column();
        body.setPadding(0, dp(20), 0, dp(10));
        return body;
    }
    private void scrollBody(LinearLayout body) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        content.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    }
    private void go(String target) {
        cancelSimulation();
        heldButtons.clear();
        screen = target;
        render();
    }

    private void renderHome() {
        LinearLayout body = paddedBody();
        addText(body, R.string.home_title, 30, INK, 20);
        LinearLayout cards = row();
        cards.setGravity(Gravity.TOP);
        LinearLayout console = column();
        console.setPadding(dp(26), dp(22), dp(26), dp(22));
        console.setElevation(dp(8));
        console.setBackground(shape(Color.rgb(32, 47, 53), Color.rgb(45, 61, 67), 1));
        ConsoleStore store = new ConsoleStore(this);
        TextView pairingStatus = text(getString(store.isPaired() ? R.string.console_paired : R.string.console_unpaired), 11, LIME);
        console.addView(pairingStatus);
        LinearLayout hero = row();
        TextView name = text(store.isPaired() ? store.getName() : "PS5", 31, INK);
        hero.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.psrift_mark);
        hero.addView(mark, new LinearLayout.LayoutParams(dp(68), dp(68)));
        console.addView(hero);
        Button connect = button(store.isPaired() ? R.string.connect_real : R.string.pair_ps5, true, () -> {
            if (store.isPaired()) startActivity(new Intent(this, RealStreamActivity.class));
            else startActivityForResult(new Intent(this, PairingActivity.class), 100);
        });
        console.addView(connect);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 1.6f);
        left.rightMargin = dp(18);
        cards.addView(console, left);
        LinearLayout side = column();
        Button controls = button("⌘  " + getString(R.string.device_title), false, () -> go("input"));
        controls.setTextSize(15);
        controls.setMinHeight(dp(78));
        side.addView(controls);
        Button prefs = button("☷  " + getString(R.string.settings_title), false, () -> go("settings"));
        prefs.setTextSize(15);
        prefs.setMinHeight(dp(78));
        connect.setId(View.generateViewId());
        controls.setId(View.generateViewId());
        prefs.setId(View.generateViewId());
        connect.setNextFocusRightId(controls.getId());
        connect.setNextFocusDownId(prefs.getId());
        controls.setNextFocusLeftId(connect.getId());
        controls.setNextFocusDownId(prefs.getId());
        prefs.setNextFocusUpId(controls.getId());
        prefs.setNextFocusLeftId(connect.getId());
        side.addView(prefs);
        cards.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(cards);
        scrollBody(body);
        focus(connect);
    }

    private void startSimulation() {
        if (!session.start()) return;
        handler.removeCallbacksAndMessages(null);
        screen = "connecting";
        final long generation = session.getGeneration();
        render();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (generation != session.getGeneration() || session.getState() != SessionModel.State.CONNECTING) return;
                int nextStage = session.getStage() + 1;
                if (nextStage >= 4) {
                    if (session.simulateConnected(generation)) { screen = "stream"; render(); }
                } else if (session.simulateStage(generation, nextStage)) {
                    updateConnectionSteps();
                    handler.postDelayed(this, 1100);
                }
            }
        }, 1100);
    }
    private void completeSimulatedStop(SessionModel.StopRequest request) {
        heldButtons.clear();
        lastAxisNavigation = 0;
        if (request != null) session.simulateStopped(request.generation);
    }
    private void cancelSimulation() {
        handler.removeCallbacksAndMessages(null);
        completeSimulatedStop(session.pause());
    }
    private void failSimulation() {
        handler.removeCallbacksAndMessages(null);
        if (session.simulateError(session.getGeneration(), SessionModel.ErrorCode.TIMEOUT)) {
            heldButtons.clear();
            screen = "error";
            render();
        }
    }
    private void renderError() {
        LinearLayout body = paddedBody();
        addText(body, R.string.error_title, 28, INK, 8);
        addText(body, R.string.error_note, 13, MUTED, 18);
        Button retry = button(R.string.retry_demo, true, this::startSimulation);
        body.addView(retry);
        body.addView(button(R.string.back_home, false, () -> go("home")));
        scrollBody(body);
        focus(retry);
    }
    private void updateConnectionSteps() {
        int[] names = {R.string.step_find, R.string.step_wake, R.string.step_ready, R.string.step_stream};
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            value.append(i < session.getStage() ? "✓  " : i == session.getStage() ? "●  " : "○  ");
            value.append(getString(names[i])).append(i < 3 ? "\n\n" : "");
        }
        if (connectionSteps != null) connectionSteps.setText(value.toString());
    }
    private void renderConnecting() {
        LinearLayout body = paddedBody();
        addText(body, R.string.connecting_title, 28, INK, 5);
        addText(body, R.string.connecting_note, 12, MUTED, 12);
        LinearLayout sections = row();
        TextView symbol = text("↗", 90, LIME);
        symbol.setGravity(Gravity.CENTER);
        sections.addView(symbol, new LinearLayout.LayoutParams(0, dp(160), 1));
        LinearLayout steps = column();
        connectionSteps = text("", 15, INK);
        connectionSteps.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        steps.addView(connectionSteps);
        Button cancel = button(R.string.cancel_connection, false, () -> go("home"));
        steps.addView(cancel);
        steps.addView(button(R.string.simulate_failure, false, this::failSimulation));
        sections.addView(steps, new LinearLayout.LayoutParams(0, -2, 1.4f));
        body.addView(sections);
        scrollBody(body);
        updateConnectionSteps();
        focus(cancel);
    }

    private void renderStream() {
        content.addView(new LandscapeView(this), new FrameLayout.LayoutParams(-1, -1));
        LinearLayout overlay = column();
        overlay.setPadding(dp(24), dp(20), dp(24), dp(16));
        addText(overlay, R.string.stream_label, 11, LIME, 30);

        View spacer = new View(this);
        overlay.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1));
        Button menu = button(R.string.open_panel, false, this::showQuickPanel);
        overlay.addView(menu, new LinearLayout.LayoutParams(dp(270), -2));
        addText(overlay, R.string.menu_hint, 10, INK, 0);
        content.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        focus(menu);
    }

    private void showDialog(int title, int note, int[] labels, Runnable[] actions, int primaryIndex) {
        if (activeDialog != null) activeDialog.dismiss();
        Dialog dialog = new Dialog(this) {
            @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
                if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                        && event.getAction() == MotionEvent.ACTION_MOVE) {
                    return navigateAxis(event, getCurrentFocus());
                }
                return super.dispatchGenericMotionEvent(event);
            }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body = column();
        body.setPadding(dp(24), dp(20), dp(24), dp(18));
        body.setBackground(shape(BG, Color.rgb(59, 74, 79), 1));
        addText(body, title, 23, INK, 8);
        addText(body, note, 12, MUTED, 12);
        Button preferred = null;
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button b = button(labels[i] == R.string.picture
                    ? getString(R.string.picture_title) + ": " + getString(pictureLabel())
                    : getString(labels[i]), i == primaryIndex, () -> {
                dialog.dismiss();
                if (activeDialog == dialog) activeDialog = null;
                actions[index].run();
            });
            body.addView(b);
            if (i == primaryIndex) preferred = b;
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        dialog.setContentView(scroll);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d -> {
            if (activeDialog == dialog) activeDialog = null;
        });
        dialog.setOnKeyListener((d, code, event) -> {
            if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    dialog.dismiss();
                    if (activeDialog == dialog) activeDialog = null;
                    if (session.getState() == SessionModel.State.STREAMING) {
                        session.back();
                        showCurrentPanel();
                    }
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_BUTTON_A) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    View current = dialog.getCurrentFocus();
                    if (current instanceof Button) current.performClick();
                }
                return true;
            }
            return navigateDpad(event, dialog.getCurrentFocus());
        });
        activeDialog = dialog;
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            int width = Math.min(dp(title == R.string.panel_title ? 370 : 500), getResources().getDisplayMetrics().widthPixels - dp(70));
            if (title == R.string.panel_title) window.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            int height = Math.min(dp(425), getResources().getDisplayMetrics().heightPixels - dp(35));
            window.setLayout(width, height);
            window.setDimAmount(0.38f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        if (preferred != null) focus(preferred);
    }
    private void showCurrentPanel() {
        switch (session.getPanel()) {
            case QUICK: showQuickPanel(); break;
            case TOUCHPAD: showTouchpad(); break;
            case PICTURE: showPicture(); break;
            case END: showEndDialog(); break;
            case REST_CONFIRM: showRestConfirmation(); break;
            default: break;
        }
    }
    private void returnPanel() { session.back(); showCurrentPanel(); }
    private void showQuickPanel() {
        if (session.getPanel() != SessionModel.Panel.QUICK && !session.openQuick()) return;
        heldButtons.clear();
        showDialog(R.string.panel_title, R.string.panel_note,
                new int[]{R.string.ps_button, R.string.touchpad, R.string.picture, R.string.end_stream, R.string.resume},
                new Runnable[]{
                        () -> { toast(R.string.ps_demo_message); showQuickPanel(); },
                        this::showTouchpad, this::showPicture, this::showEndDialog,
                        () -> session.resumeStream()
                }, 0);
    }
    private void showTouchpad() {
        if (session.getPanel() != SessionModel.Panel.TOUCHPAD && !session.openTouchpad()) return;
        showDialog(R.string.touchpad_title, R.string.touchpad_note,
                new int[]{R.string.touchpad_close}, new Runnable[]{this::returnPanel}, 0);
    }
    private int pictureLabel() {
        return new int[]{R.string.picture_smooth, R.string.picture_balanced, R.string.picture_sharp}[session.getPicture().ordinal()];
    }
    private void showPicture() {
        boolean streaming = session.getState() == SessionModel.State.STREAMING;
        if (streaming && session.getPanel() != SessionModel.Panel.PICTURE && !session.openPicture()) return;
        SessionModel.Picture[] values = SessionModel.Picture.values();
        int[] labels = {R.string.picture_smooth, R.string.picture_balanced, R.string.picture_sharp};
        Runnable[] actions = new Runnable[4];
        for (int i = 0; i < values.length; i++) {
            final SessionModel.Picture value = values[i];
            actions[i] = () -> {
                session.setPicture(value);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("picture", value.name()).apply();
                toast(R.string.picture_saved);
                showPicture();
            };
        }
        actions[3] = () -> { if (streaming) returnPanel(); };
        showDialog(R.string.picture_title, R.string.picture_note,
                new int[]{labels[0], labels[1], labels[2], R.string.back}, actions, session.getPicture().ordinal());
    }
    private void showEndDialog() {
        if (session.getPanel() != SessionModel.Panel.END && !session.openEnd()) return;
        showDialog(R.string.end_title, R.string.end_note,
                new int[]{R.string.disconnect, R.string.rest, R.string.resume},
                new Runnable[]{() -> endDemo(false), this::showRestConfirmation, () -> session.resumeStream()}, 0);
    }
    private void showRestConfirmation() {
        if (session.getPanel() != SessionModel.Panel.REST_CONFIRM && !session.requestRest()) return;
        showDialog(R.string.rest_title, R.string.rest_note,
                new int[]{R.string.rest_confirm, R.string.back},
                new Runnable[]{() -> endDemo(true), this::returnPanel}, 1);
    }
    private void endDemo(boolean rest) {
        SessionModel.StopRequest request = rest ? session.confirmRest() : session.disconnect();
        if (request == null) return;
        handler.removeCallbacksAndMessages(null);
        completeSimulatedStop(request);
        screen = "home";
        render();
        toast(R.string.demo_ended);
    }
    private void toast(int resource) { Toast.makeText(this, resource, Toast.LENGTH_SHORT).show(); }

    private void renderSettings() {
        LinearLayout body = paddedBody();
        addText(body, R.string.settings_title, 28, INK, 5);
        addText(body, R.string.language, 15, LIME, 7);
        LinearLayout choices = row();
        String selected = getSharedPreferences(PREFS, MODE_PRIVATE).getString("language", "system");
        String[] codes = {"system", "zh-CN", "en"};
        int[] labels = {R.string.language_system, R.string.language_chinese, R.string.language_english};
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i];
            Button choice = button(getString(labels[i]) + (code.equals(selected) ? "  ✓" : ""), code.equals(selected), () -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("language", code).apply();
                recreate();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (i < codes.length - 1) p.rightMargin = dp(12);
            choices.addView(choice, p);
        }
        body.addView(choices);
        body.addView(button(getString(R.string.picture_title) + ": " + getString(pictureLabel()), false, this::showPicture));
        body.addView(button(R.string.pair_ps5, false, () -> startActivityForResult(new Intent(this, PairingActivity.class), 100)));
        body.addView(button(R.string.connect_demo, false, this::startSimulation));
        body.addView(button(R.string.license_title, false, () -> new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.license_title).setMessage(R.string.license_notice)
                .setPositiveButton(R.string.back, null).show()));
        addText(body, R.string.about_title, 20, INK, 6);
        addText(body, R.string.about_note, 12, MUTED, 10);
        addText(body, R.string.privacy_note, 11, MUTED, 10);
        addText(body, R.string.release_note, 11, MUTED, 10);
        Button back = button(R.string.back_home, false, () -> go("home"));
        body.addView(back);
        scrollBody(body);
        int selectedIndex = 0;
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(selected)) selectedIndex = i;
        focus(choices.getChildAt(selectedIndex));
    }

    private boolean isGamepad(InputDevice device) {
        return device != null && ((device.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (device.getSources() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK);
    }
    private String deviceList() {
        StringBuilder b = new StringBuilder();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (!isGamepad(device)) continue;
            b.append(device.getName()).append(" · id=").append(id)
                    .append(" · vendor=").append(device.getVendorId())
                    .append(" · product=").append(device.getProductId())
                    .append(" · sources=0x").append(Integer.toHexString(device.getSources())).append('\n');
            b.append("axes: ");
            for (InputDevice.MotionRange range : device.getMotionRanges()) {
                b.append(MotionEvent.axisToString(range.getAxis())).append('[')
                        .append(String.format(Locale.ROOT, "%.2f..%.2f", range.getMin(), range.getMax())).append("] ");
            }
            b.append("\n\n");
        }
        return b.length() == 0 ? getString(R.string.no_devices) : b.toString().trim();
    }
    private void renderInput() {
        LinearLayout body = paddedBody();
        addText(body, R.string.input_title, 25, INK, 5);
        addText(body, R.string.input_note, 12, MUTED, 8);
        TextView summary = text(getString(R.string.device_summary, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT), 11, LIME);
        body.addView(summary);
        LinearLayout readouts = row();
        readouts.setGravity(Gravity.TOP);
        LinearLayout left = column();
        addText(left, R.string.last_button, 14, INK, 4);
        buttonReadout = text(getString(R.string.waiting_button), 12, LIME);
        buttonReadout.setMinHeight(dp(55));
        left.addView(buttonReadout);
        addText(left, R.string.last_axes, 14, INK, 4);
        axesReadout = text(getString(R.string.waiting_axes), 11, MUTED);
        left.addView(axesReadout);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.rightMargin = dp(20);
        readouts.addView(left, p);
        LinearLayout right = column();
        addText(right, R.string.input_devices, 14, INK, 4);
        devicesReadout = text(deviceList(), 10, MUTED);
        right.addView(devicesReadout);
        readouts.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(readouts, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout controls = row();
        Button refresh = button(R.string.refresh_devices, false, () -> devicesReadout.setText(deviceList()));
        controls.addView(refresh, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = button(R.string.back_home, false, () -> go("home"));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1);
        bp.leftMargin = dp(12);
        controls.addView(back, bp);
        body.addView(controls);
        scrollBody(body);
        focus(refresh);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        // Never intercept Android's global Home or power keys.
        if (code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_POWER) return super.dispatchKeyEvent(event);
        if ("input".equals(screen) && buttonReadout != null) {
            InputDevice device = event.getDevice();
            buttonReadout.setText(getString(R.string.input_event,
                    device == null ? "Unknown" : device.getName(), event.getDeviceId(),
                    KeyEvent.keyCodeToString(code), code,
                    getString(event.getAction() == KeyEvent.ACTION_DOWN ? R.string.button_down : R.string.button_up),
                    event.getRepeatCount()));
        }
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (down) heldButtons.add(code); else heldButtons.remove(code);
        if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK) {
            if (!down) navigateBack();
            return true;
        }
        if (code == KeyEvent.KEYCODE_BUTTON_A) {
            if (!down) {
                View focused = getCurrentFocus();
                if (focused instanceof Button) focused.performClick();
            }
            return true;
        }
        if ("stream".equals(screen) && (code == KeyEvent.KEYCODE_BUTTON_START || code == KeyEvent.KEYCODE_MENU)) {
            if (!down) showQuickPanel();
            return true;
        }
        if (navigateDpad(event, getCurrentFocus())) return true;
        return super.dispatchKeyEvent(event);
    }

    private boolean navigateDpad(KeyEvent event, View current) {
        int direction;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: direction = View.FOCUS_LEFT; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: direction = View.FOCUS_RIGHT; break;
            case KeyEvent.KEYCODE_DPAD_UP: direction = View.FOCUS_UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: direction = View.FOCUS_DOWN; break;
            default: return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && current != null) {
            View next = current.focusSearch(direction);
            if (next != null) next.requestFocus();
        }
        return true;
    }

    private void navigateBack() {
        if (activeDialog != null) { activeDialog.dismiss(); return; }
        if ("stream".equals(screen)) { showQuickPanel(); return; }
        if (!"home".equals(screen)) { go("home"); return; }
        showDialog(R.string.exit_app_title, R.string.exit_app_note,
                new int[]{R.string.exit_app_confirm, R.string.back},
                new Runnable[]{this::finish, () -> {}}, 1);
    }
    @Override public void onBackPressed() { navigateBack(); }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK
                || event.getAction() != MotionEvent.ACTION_MOVE) return super.onGenericMotionEvent(event);
        if ("input".equals(screen) && axesReadout != null) {
            StringBuilder value = new StringBuilder();
            InputDevice device = event.getDevice();
            value.append(device == null ? "Unknown" : device.getName()).append(" · id=").append(event.getDeviceId()).append('\n');
            int[] axes = {MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
                    MotionEvent.AXIS_RX, MotionEvent.AXIS_RY, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER,
                    MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y};
            for (int i = 0; i < axes.length; i++) {
                value.append(MotionEvent.axisToString(axes[i]).replace("AXIS_", ""))
                        .append('=').append(String.format(Locale.ROOT, "%+.3f", event.getAxisValue(axes[i])))
                        .append(i % 2 == 0 ? "    " : "\n");
            }
            axesReadout.setText(value.toString());
            // The detector must not move focus while users measure analog controls.
            return true;
        }
        return navigateAxis(event, getCurrentFocus()) || super.onGenericMotionEvent(event);
    }
    private boolean navigateAxis(MotionEvent event, View current) {
        float x = event.getAxisValue(MotionEvent.AXIS_X);
        float y = event.getAxisValue(MotionEvent.AXIS_Y);
        float hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (Math.abs(hatX) > 0.5f || Math.abs(hatY) > 0.5f) { x = hatX; y = hatY; }
        if (Math.abs(x) < 0.55f && Math.abs(y) < 0.55f) { lastAxisNavigation = 0; return true; }
        long now = event.getEventTime();
        if (lastAxisNavigation != 0 && now - lastAxisNavigation < 200) return true;
        lastAxisNavigation = now;
        int direction = Math.abs(x) > Math.abs(y)
                ? x < 0 ? View.FOCUS_LEFT : View.FOCUS_RIGHT
                : y < 0 ? View.FOCUS_UP : View.FOCUS_DOWN;
        if (current != null) {
            View next = current.focusSearch(direction);
            if (next != null) next.requestFocus();
        }
        return true;
    }

    private static final class AuraView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        AuraView(Context context) { super(context); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            paint.setShader(new LinearGradient(0, 0, w, h, new int[]{0xff0b172b, 0xff152039, 0xff211a38}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            glow(c, w * .12f, h * .10f, w * .48f, 0x8047a7cb);
            glow(c, w * .87f, h * .85f, w * .50f, 0x706e53af);
            glow(c, w * .55f, h * .38f, w * .33f, 0x303f8f9f);
            paint.setShader(null); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.5f);
            paint.setColor(0x13d6edff);
            c.drawOval(-w * .22f, -h * .9f, w * 1.1f, h * 1.1f, paint);
            c.drawOval(w * .28f, h * .3f, w * 1.5f, h * 1.6f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        private void glow(Canvas c, float x, float y, float radius, int color) {
            paint.setShader(new RadialGradient(x, y, radius, new int[]{color, color & 0x00ffffff}, null, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, radius, paint);
        }
    }

    private static final class LandscapeView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        LandscapeView(Context context) { super(context); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            canvas.drawColor(Color.rgb(46, 76, 81));
            paint.setColor(Color.rgb(205, 186, 139));
            canvas.drawCircle(w * .62f, h * .28f, h * .10f, paint);
            Path mountains = new Path();
            mountains.moveTo(0, h * .65f);
            mountains.lineTo(w * .14f, h * .42f);
            mountains.lineTo(w * .25f, h * .61f);
            mountains.lineTo(w * .45f, h * .18f);
            mountains.lineTo(w * .61f, h * .64f);
            mountains.lineTo(w * .81f, h * .37f);
            mountains.lineTo(w, h * .68f);
            mountains.lineTo(w, h);
            mountains.lineTo(0, h);
            mountains.close();
            paint.setColor(Color.rgb(29, 58, 58));
            canvas.drawPath(mountains, paint);
            paint.setColor(Color.rgb(17, 42, 43));
            canvas.drawOval(-w * .2f, h * .72f, w * .7f, h * 1.8f, paint);
            paint.setColor(Color.argb(65, 0, 10, 12));
            canvas.drawRect(0, 0, w, h, paint);
        }
    }
}
