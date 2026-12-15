package dev.local.phonevoiceremote;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * v5 one-screen remote. Two themes share one layout: light (warm white × emerald) and
 * dark (graphite × lime). Tokens mirror design/v5/remote-v5.html (THEMES).
 */
final class RemoteUi {
    interface Listener {
        void onVoiceDown();
        void onVoiceUp();
        void onKey(int code);
        void onTakeoverChanged(boolean enabled);
        void onHotkeyChanged(String value);
    }

    /** Design tokens. Field names match the HTML design source. */
    static final class Theme {
        boolean dark;
        int bgTop, bg, card, surface, surfaceHi, line, ink, muted;
        int accent, accentHi, accentDeep, accentText, accentGlow, onAccent, ok, bad;
        int shadow, tick, micTop, micMid, micBot, micRim;
        int padBase, keyTop, keyBot, centerTop, centerBot, pressTop, pressBot, keyShadow, selectRing;

        static Theme light() {
            Theme t = new Theme();
            t.dark = false;
            t.bgTop = 0xFFFFFFFF; t.bg = 0xFFF5F2EB; t.card = 0xFFFFFFFF; t.surface = 0xFFFFFFFF;
            t.surfaceHi = 0xFFF4F0E8; t.line = 0x17463214; t.ink = 0xFF1B1917; t.muted = 0xFF78736B;
            t.accent = 0xFF00A465; t.accentHi = 0xFF35D08F; t.accentDeep = 0xFF008552; t.accentText = 0xFF00894F;
            t.accentGlow = 0x4D00A465; t.onAccent = 0xFFFFFFFF; t.ok = 0xFF00A465; t.bad = 0xFFD85650;
            t.shadow = 0x296E5028; t.tick = 0x29463214;
            t.micTop = 0xFFFFFFFF; t.micMid = 0xFFFCFAF6; t.micBot = 0xFFF1ECE3; t.micRim = 0xFFFFFFFF;
            t.padBase = 0xFFECE6DB; t.keyTop = 0xFFFFFFFF; t.keyBot = 0xFFF5F1EA;
            t.centerTop = 0xFFFFFFFF; t.centerBot = 0xFFF2EDE4; t.pressTop = 0xFFE3F6EC; t.pressBot = 0xFFCDEEDC;
            t.keyShadow = 0x386E5028; t.selectRing = 0xFF00A465;
            return t;
        }

        static Theme dark() {
            Theme t = new Theme();
            t.dark = true;
            t.bgTop = 0xFF1C2120; t.bg = 0xFF0D0F10; t.card = 0x09FFFFFF; t.surface = 0xFF1A1D1E;
            t.surfaceHi = 0xFF272B2C; t.line = 0x12FFFFFF; t.ink = 0xFFF2F2EE; t.muted = 0xFF8D918E;
            t.accent = 0xFFC3F55C; t.accentHi = 0xFFDAFF85; t.accentDeep = 0xFF8FD62A; t.accentText = 0xFFC3F55C;
            t.accentGlow = 0x66C3F55C; t.onAccent = 0xFF0D0F10; t.ok = 0xFF3BE08A; t.bad = 0xFFFF5C5C;
            t.shadow = 0x8C000000; t.tick = 0x24FFFFFF;
            t.micTop = 0xFF2E3233; t.micMid = 0xFF1B1E1F; t.micBot = 0xFF141617; t.micRim = 0x17FFFFFF;
            t.padBase = 0xFF121415; t.keyTop = 0xFF2A2E2F; t.keyBot = 0xFF1A1D1E;
            t.centerTop = 0xFF32373A; t.centerBot = 0xFF1D2021; t.pressTop = 0xFF3B4A22; t.pressBot = 0xFF26301A;
            t.keyShadow = 0x80000000; t.selectRing = 0xFFC3F55C;
            return t;
        }
    }

    static final int THEME_SYSTEM = 0;
    static final int THEME_LIGHT = 1;
    static final int THEME_DARK = 2;
    private static final String PREF_THEME = "theme-mode";
    private static final long REPEAT_START_MS = 340;
    private static final long REPEAT_INTERVAL_MS = 105;

    private final Activity activity;
    private final Listener listener;
    private final SharedPreferences prefs;
    private final Handler repeatHandler = new Handler(Looper.getMainLooper());
    private Theme t;
    private float k = 1f;

    private MicButton micButton;
    private DirectionPad directionPad;
    private TextView voiceHint;
    private TextView statusTitle;
    private TextView statusMeta;
    private DotView statusDot;
    private LinearLayout keycaps;
    private Switch takeoverSwitch;
    private TextView hotkeyButton;
    private AlertDialog settingsDialog;

    private String hotkeyValue = "Ctrl+Win";
    private String connectionMessage = "正在检查连接";
    private boolean internalSwitchUpdate;
    private boolean takeoverRequested;
    private boolean takeoverActive;
    private boolean connected;
    private boolean selecting;
    private boolean recording;
    private boolean keysEnabled;

    RemoteUi(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        this.prefs = activity.getSharedPreferences("remote-settings", Activity.MODE_PRIVATE);
        build();
        refreshHotkeyCaps();
        setConnection(false, "正在检查连接");
    }

    // ---------------------------------------------------------------- theme

    private int themeMode() { return prefs.getInt(PREF_THEME, THEME_SYSTEM); }

    private Theme resolveTheme() {
        int mode = themeMode();
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = mode == THEME_DARK || (mode == THEME_SYSTEM && night);
        return dark ? Theme.dark() : Theme.light();
    }

    boolean isDark() { return t.dark; }

    /** Called by the activity, which handles uiMode/size changes itself to keep Bluetooth alive. */
    void onConfigurationChanged() {
        rebuild();
    }

    private void setThemeMode(int mode) {
        if (mode == themeMode()) return;
        prefs.edit().putInt(PREF_THEME, mode).apply();
        boolean reopen = settingsDialog != null && settingsDialog.isShowing();
        rebuild();
        if (reopen) showSettingsDialog();
    }

    private void rebuild() {
        if (settingsDialog != null) settingsDialog.dismiss();
        build();
        refreshAll();
    }

    @SuppressWarnings("deprecation")
    void applySystemBars() {
        activity.getWindow().setStatusBarColor(t.bgTop);
        activity.getWindow().setNavigationBarColor(t.bg);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = activity.getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(t.dark ? 0 : WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.navigationBars());
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            if (!t.dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            activity.getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    // ---------------------------------------------------------------- helpers

    private int dp(float size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int fill, float radius, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (border != 0) shape.setStroke(dp(1), border);
        return shape;
    }

    private GradientDrawable oval(int fill, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(fill);
        if (border != 0) shape.setStroke(dp(1), border);
        return shape;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView label = new TextView(activity);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setIncludeFontPadding(false);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(activity);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private LinearLayout row() {
        LinearLayout result = new LinearLayout(activity);
        result.setOrientation(LinearLayout.HORIZONTAL);
        result.setGravity(Gravity.CENTER_VERTICAL);
        return result;
    }

    private static int withAlpha(int color, float alpha) {
        return Color.argb(Math.round(Color.alpha(color) * alpha), Color.red(color), Color.green(color), Color.blue(color));
    }

    // ---------------------------------------------------------------- layout

    @SuppressLint("ClickableViewAccessibility")
    @SuppressWarnings("deprecation")
    private void build() {
        t = resolveTheme();
        Configuration config = activity.getResources().getConfiguration();
        k = Math.max(0.72f, Math.min(1f, Math.min(config.screenHeightDp / 850f, config.screenWidthDp / 400f)));

        FrameLayout root = new FrameLayout(activity);
        GradientDrawable background = new GradientDrawable();
        background.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        background.setColors(new int[]{t.bgTop, t.bg});
        background.setGradientCenter(0.5f, -0.05f);
        background.setGradientRadius(activity.getResources().getDisplayMetrics().heightPixels * 0.55f);
        root.setBackground(background);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout page = column();
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        page.setPadding(dp(20), dp(6), dp(20), dp(20));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            page.setPadding(dp(20), insets.getSystemWindowInsetTop() + dp(6), dp(20),
                    insets.getSystemWindowInsetBottom() + dp(20));
            return insets;
        });
        activity.setContentView(root);
        applySystemBars();

        // Header: logo, wordmark, settings
        LinearLayout header = row();
        page.addView(header, new LinearLayout.LayoutParams(-1, dp(44)));
        FrameLayout logo = new FrameLayout(activity);
        GradientDrawable logoShape = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{t.accentHi, t.accentDeep});
        logoShape.setCornerRadius(dp(13));
        logo.setBackground(logoShape);
        logo.setElevation(dp(3));
        logo.addView(new LogoIcon(activity, t.onAccent), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        header.addView(logo, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout brand = column();
        TextView name = text("VibeCoding", 21, t.ink, true);
        name.setLetterSpacing(-0.02f);
        brand.addView(name);
        TextView sub = text("Remote for Windows", 12, t.muted, false);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-2, -2);
        subParams.topMargin = dp(3);
        brand.addView(sub, subParams);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(0, -2, 1f);
        brandParams.leftMargin = dp(12);
        header.addView(brand, brandParams);
        FrameLayout settingsButton = new FrameLayout(activity);
        settingsButton.setBackground(oval(t.surface, t.line));
        settingsButton.setElevation(dp(t.dark ? 6 : 3));
        settingsButton.setClickable(true);
        settingsButton.setContentDescription("设置，管理麦克风接管、语音快捷键和外观");
        settingsButton.addView(new GearIcon(activity, t.ink), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        settingsButton.setOnClickListener(view -> {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            showSettingsDialog();
        });
        header.addView(settingsButton, new LinearLayout.LayoutParams(dp(44), dp(44)));

        // Status card: connection + hotkey keycaps
        LinearLayout card = row();
        card.setBackground(round(t.card, 20, t.line));
        card.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, dp(64));
        cardParams.topMargin = dp(18 * k);
        page.addView(card, cardParams);
        statusDot = new DotView(activity);
        card.addView(statusDot, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout statusText = column();
        statusTitle = text("未连接", 15, t.ink, true);
        statusText.addView(statusTitle);
        statusMeta = text("", 12, t.muted, false);
        statusMeta.setSingleLine(true);
        statusMeta.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-2, -2);
        metaParams.topMargin = dp(4);
        statusText.addView(statusMeta, metaParams);
        LinearLayout.LayoutParams statusTextParams = new LinearLayout.LayoutParams(0, -2, 1f);
        statusTextParams.leftMargin = dp(8);
        card.addView(statusText, statusTextParams);
        keycaps = row();
        keycaps.setClickable(true);
        keycaps.setOnClickListener(view -> showHotkeyDialog());
        card.addView(keycaps, new LinearLayout.LayoutParams(-2, -1));

        // Voice button (300-unit box: 252 ring + glow room)
        micButton = new MicButton(activity);
        micButton.setClickable(true);
        LinearLayout.LayoutParams micParams = new LinearLayout.LayoutParams(dp(300 * k), dp(300 * k));
        micParams.topMargin = dp(6 * k);
        page.addView(micButton, micParams);
        micButton.setOnTouchListener((view, event) -> {
            if (!view.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN && !micButton.hit(event.getX(), event.getY())) return false;
            if (!takeoverActive) {
                if (action == MotionEvent.ACTION_UP) view.performClick();
                return true;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                listener.onVoiceDown();
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                listener.onVoiceUp();
                view.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                if (action == MotionEvent.ACTION_UP) view.performClick();
                return true;
            }
            return true;
        });
        micButton.setOnClickListener(view -> {
            if (connected && !takeoverActive) showSettingsDialog();
        });

        voiceHint = text("", 14, t.muted, false);
        voiceHint.setGravity(Gravity.CENTER);
        voiceHint.setSingleLine(true);
        voiceHint.setMinHeight(dp(22));
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-2, -2);
        hintParams.topMargin = dp(-8 * k);
        page.addView(voiceHint, hintParams);

        directionPad = new DirectionPad(activity);
        LinearLayout.LayoutParams padParams = new LinearLayout.LayoutParams(dp(312 * k), dp(312 * k));
        padParams.topMargin = dp(16 * k);
        page.addView(directionPad, padParams);
    }

    // ---------------------------------------------------------------- state

    private void refreshAll() {
        refreshStatus();
        refreshHotkeyCaps();
        refreshVoice();
        directionPad.setEnabled(keysEnabled);
        directionPad.setAlpha(connected ? 1f : 0.42f);
        updateSelection();
    }

    private void refreshStatus() {
        statusTitle.setText(connected ? "已连接" : "未连接");
        statusMeta.setText(!connected ? connectionMessage :
                takeoverActive ? "Windows · 麦克风已接管" : "Windows · 蓝牙串口");
        statusDot.setColor(connected ? t.ok : t.bad);
    }

    private void refreshHotkeyCaps() {
        keycaps.removeAllViews();
        String[] parts = hotkeyValue.split("\\+");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                TextView plus = text("+", 11, t.muted, false);
                plus.setPadding(dp(4), 0, dp(4), 0);
                keycaps.addView(plus);
            }
            TextView cap = text(parts[i].trim(), 12, t.ink, true);
            cap.setGravity(Gravity.CENTER);
            cap.setMinWidth(dp(30));
            cap.setPadding(dp(7), 0, dp(7), 0);
            cap.setBackground(round(t.surfaceHi, 7, t.line));
            cap.setElevation(dp(1));
            keycaps.addView(cap, new LinearLayout.LayoutParams(-2, dp(26)));
        }
        keycaps.setContentDescription("语音快捷键 " + hotkeyValue + "，点击修改");
    }

    private void refreshVoice() {
        String title = recording ? "正在聆听" : !connected ? "等待连接" :
                takeoverActive ? "按住说话" : takeoverRequested ? "正在接管" : "开启接管";
        micButton.setState(title, recording, connected);
        micButton.setEnabled(connected);
        micButton.setContentDescription(!connected ? "电脑未连接，" + connectionMessage :
                takeoverActive ? "按住说话，松开后输入到电脑" : "打开设置，开启电脑麦克风接管");
        refreshHint();
    }

    private void refreshHint() {
        if (selecting && connected && !recording) {
            voiceHint.setText("选字模式 · 方向键选中文字 · 长按回车退出");
            voiceHint.setTextSize(12);
            voiceHint.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            voiceHint.setTextColor(t.accentText);
            GradientDrawable chip = round(withAlpha(t.accent, 0.14f), 999, 0);
            chip.setStroke(dp(1), withAlpha(t.accent, 0.4f));
            voiceHint.setBackground(chip);
            voiceHint.setPadding(dp(12), dp(4), dp(12), dp(4));
            return;
        }
        voiceHint.setText(recording ? "松开后输入到电脑" : !connected ? "请检查蓝牙，并启动电脑接收程序" :
                takeoverActive ? "松开后输入到电脑" : takeoverRequested ?
                        "正在等待电脑确认麦克风接管" : "点击麦克风，在设置中开启接管");
        voiceHint.setTextSize(14);
        voiceHint.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        voiceHint.setTextColor(t.muted);
        voiceHint.setBackground(null);
        voiceHint.setPadding(0, dp(4), 0, dp(4));
    }

    private void updateSelection() {
        directionPad.setContentDescription(selecting ? "选字模式。按住方向可连续选中文字；长按中心上半圆退出" :
                "方向遥控盘。中心上半圆轻点回车，长按切换选字；下半圆删除，按住连续删除");
        directionPad.invalidate();
        refreshHint();
    }

    void setHotkey(String value) {
        hotkeyValue = value;
        refreshHotkeyCaps();
        if (hotkeyButton != null) {
            hotkeyButton.setText("语音快捷键  " + value + "   ›");
            hotkeyButton.setContentDescription("设置语音输入快捷键，当前" + value);
        }
    }

    void showHotkeyError(String message) {
        Toast.makeText(activity, "快捷键设置失败：" + message, Toast.LENGTH_LONG).show();
    }

    void showTakeoverError(String message) {
        Toast.makeText(activity, "接管电脑麦克风失败：" + message, Toast.LENGTH_LONG).show();
    }

    void setTakeoverStatus(boolean requested, boolean active, String message) {
        takeoverRequested = requested;
        takeoverActive = active;
        if (takeoverSwitch != null) {
            internalSwitchUpdate = true;
            takeoverSwitch.setChecked(requested);
            internalSwitchUpdate = false;
        }
        refreshStatus();
        refreshVoice();
    }

    void setConnection(boolean isConnected, String message) {
        connected = isConnected;
        connectionMessage = message;
        if (!isConnected) {
            takeoverActive = false;
            selecting = false;
        }
        refreshStatus();
        refreshVoice();
        updateSelection();
        updateKeys(isConnected && !recording);
    }

    void setRecording(boolean active) {
        recording = active;
        refreshVoice();
        if (active) updateKeys(false);
    }

    void updateKeys(boolean enabled) {
        keysEnabled = enabled;
        directionPad.setEnabled(enabled);
        directionPad.setAlpha(connected ? 1f : 0.42f);
    }

    // ---------------------------------------------------------------- dialogs

    private AlertDialog.Builder dialogBuilder() {
        return new AlertDialog.Builder(activity, t.dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    private void styleDialog(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(round(t.dark ? 0xFF1A1D1E : 0xFFFFFFFF, 24, t.line));
        }
        if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(t.accentText);
        }
        if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(t.muted);
        }
    }

    private void showSettingsDialog() {
        if (settingsDialog != null && settingsDialog.isShowing()) return;
        LinearLayout panel = column();
        panel.setPadding(dp(24), dp(8), dp(24), dp(10));

        takeoverSwitch = new Switch(activity);
        takeoverSwitch.setText("接管电脑麦克风");
        takeoverSwitch.setTextSize(16);
        takeoverSwitch.setTextColor(t.ink);
        takeoverSwitch.setChecked(takeoverRequested);
        takeoverSwitch.setThumbTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{t.accent, t.dark ? 0xFF6B6F6C : 0xFFB7A99F}));
        takeoverSwitch.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{withAlpha(t.accent, 0.45f), t.dark ? 0xFF2E3233 : 0xFFE4D9D0}));
        takeoverSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!internalSwitchUpdate) listener.onTakeoverChanged(checked);
        });
        panel.addView(takeoverSwitch, new LinearLayout.LayoutParams(-1, dp(56)));

        TextView takeoverHelp = text("开启后，按住首页麦克风按钮即可向电脑输入语音。", 13, t.muted, false);
        takeoverHelp.setLineSpacing(dp(2), 1f);
        panel.addView(takeoverHelp, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(new View(activity), new LinearLayout.LayoutParams(1, dp(18)));

        hotkeyButton = text("语音快捷键  " + hotkeyValue + "   ›", 15, t.ink, false);
        hotkeyButton.setGravity(Gravity.CENTER_VERTICAL);
        hotkeyButton.setPadding(dp(14), 0, dp(14), 0);
        hotkeyButton.setBackground(round(t.surfaceHi, 14, t.line));
        hotkeyButton.setClickable(true);
        hotkeyButton.setContentDescription("设置语音输入快捷键，当前" + hotkeyValue);
        hotkeyButton.setOnClickListener(view -> showHotkeyDialog());
        panel.addView(hotkeyButton, new LinearLayout.LayoutParams(-1, dp(52)));
        panel.addView(new View(activity), new LinearLayout.LayoutParams(1, dp(18)));

        TextView appearance = text("外观", 13, t.muted, true);
        panel.addView(appearance, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout segments = row();
        segments.setBackground(round(t.surfaceHi, 14, t.line));
        segments.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] labels = {"跟随系统", "浅色", "暗色"};
        int mode = themeMode();
        for (int i = 0; i < labels.length; i++) {
            final int option = i;
            TextView segment = text(labels[i], 14, i == mode ? t.onAccent : t.ink, i == mode);
            segment.setGravity(Gravity.CENTER);
            if (i == mode) segment.setBackground(round(t.accent, 10, 0));
            segment.setClickable(true);
            segment.setContentDescription("外观：" + labels[i] + (i == mode ? "，已选择" : ""));
            segment.setOnClickListener(view -> {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setThemeMode(option);
            });
            segments.addView(segment, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        LinearLayout.LayoutParams segParams = new LinearLayout.LayoutParams(-1, dp(46));
        segParams.topMargin = dp(8);
        panel.addView(segments, segParams);
        panel.addView(new View(activity), new LinearLayout.LayoutParams(1, dp(16)));

        TextView connectionHelp = text(connected ? "电脑已连接" : connectionMessage, 13, t.muted, false);
        connectionHelp.setLineSpacing(dp(2), 1f);
        panel.addView(connectionHelp, new LinearLayout.LayoutParams(-1, -2));

        settingsDialog = dialogBuilder()
                .setTitle("设置")
                .setView(panel)
                .setPositiveButton("完成", null)
                .create();
        settingsDialog.setOnDismissListener(dialog -> {
            settingsDialog = null;
            takeoverSwitch = null;
            hotkeyButton = null;
        });
        settingsDialog.show();
        styleDialog(settingsDialog);
    }

    private void showHotkeyDialog() {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setText(hotkeyValue);
        input.setTextColor(t.ink);
        input.setBackgroundTintList(ColorStateList.valueOf(t.accent));
        input.setSelection(input.length());
        int margin = dp(22);
        FrameLayout box = new FrameLayout(activity);
        box.setPadding(margin, 0, margin, 0);
        box.addView(input, new FrameLayout.LayoutParams(-1, -2));
        AlertDialog dialog = dialogBuilder()
                .setTitle("语音输入快捷键")
                .setMessage("输入法使用的组合键，例如 Ctrl+Win 或 Ctrl+Shift+V")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        dialog.setOnShowListener(unused -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = input.getText().toString().trim();
            if (!validHotkey(value)) {
                input.setError("请输入有效的组合键，如 Ctrl+Win、Alt+V、F8");
                return;
            }
            setHotkey(value);
            listener.onHotkeyChanged(value);
            dialog.dismiss();
        }));
        dialog.show();
        styleDialog(dialog);
    }

    private boolean validHotkey(String value) {
        if (value.isEmpty() || value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 64) return false;
        String[] parts = value.toUpperCase(java.util.Locale.ROOT).split("\\+", -1);
        if (parts.length < 1) return false;
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String raw : parts) {
            String part = raw.trim();
            if (part.equals("CONTROL")) part = "CTRL";
            if (part.equals("WINDOWS")) part = "WIN";
            if (part.equals("RETURN")) part = "ENTER";
            if (part.equals("ESC")) part = "ESCAPE";
            if (!seen.add(part)) return false;
            if (part.matches("CTRL|ALT|SHIFT|WIN|SPACE|ENTER|TAB|ESCAPE|[A-Z0-9]|F([1-9]|1[0-2])")) continue;
            return false;
        }
        return !(seen.size() == 1 && seen.iterator().next().matches("CTRL|ALT|SHIFT|WIN"));
    }

    // ---------------------------------------------------------------- views

    /** Status dot with soft halo. */
    private static final class DotView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int color = Color.RED;

        DotView(Activity activity) { super(activity); }

        void setColor(int value) { color = value; invalidate(); }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float unit = getHeight() / 20f;
            paint.setColor(withAlpha(color, 0.18f));
            canvas.drawCircle(cx, cy, 9 * unit, paint);
            paint.setColor(color);
            canvas.drawCircle(cx, cy, 5 * unit, paint);
        }
    }

    /** Big push-to-talk button: tick ring, convex face, lime/emerald glow while listening. */
    private final class MicButton extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private final int[] bars = {14, 26, 40, 22, 46, 30, 18, 38, 24, 12};
        private String label = "";
        private boolean listening;
        private boolean online;
        private long startedAt;

        MicButton(Activity context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        }

        void setState(String title, boolean isListening, boolean isOnline) {
            if (isListening && !listening) startedAt = SystemClock.uptimeMillis();
            label = title;
            listening = isListening;
            online = isOnline;
            invalidate();
        }

        private float unit() { return Math.min(getWidth(), getHeight()) / 300f; }

        boolean hit(float x, float y) {
            float u = unit();
            return Math.hypot(x - getWidth() / 2f, y - getHeight() / 2f) <= 126 * u;
        }

        @Override protected void onDraw(Canvas canvas) {
            float u = unit();
            canvas.save();
            canvas.translate((getWidth() - 300 * u) / 2f, (getHeight() - 300 * u) / 2f);
            canvas.scale(u, u);
            final float c = 150f, r = 102f;

            // tick ring
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6f);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(listening ? withAlpha(t.accent, 0.7f) : online ? t.tick : withAlpha(t.tick, 0.45f));
            rect.set(c - 122, c - 122, c + 122, c + 122);
            for (int i = 0; i < 60; i++) canvas.drawArc(rect, i * 6f - 90f, 1.2f, false, paint);
            paint.setStyle(Paint.Style.FILL);

            int restore = online ? -1 : canvas.saveLayerAlpha(0, 0, 300, 300, 153);
            if (listening) {
                paint.setColor(withAlpha(t.accent, 0.06f));
                canvas.drawCircle(c, c, r + 26, paint);
                paint.setColor(withAlpha(t.accent, 0.12f));
                canvas.drawCircle(c, c, r + 12, paint);
                paint.setColor(t.accent);
                paint.setShadowLayer(34f, 0, 0, t.accentGlow);
                canvas.drawCircle(c, c, r, paint);
                paint.clearShadowLayer();
            } else {
                paint.setColor(t.micMid);
                paint.setShadowLayer(22f, 0, 14f, t.shadow);
                canvas.drawCircle(c, c, r, paint);
                paint.clearShadowLayer();
            }
            int[] face = listening ? new int[]{t.accentHi, t.accent, t.accentDeep} : new int[]{t.micTop, t.micMid, t.micBot};
            float[] stops = listening ? new float[]{0f, 0.45f, 1f} : new float[]{0f, 0.55f, 1f};
            paint.setShader(new RadialGradient(c, c - r + 0.28f * 2 * r, 179f, face, stops, Shader.TileMode.CLAMP));
            canvas.drawCircle(c, c, r, paint);
            paint.setShader(null);
            // hairline + top rim highlight
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f);
            paint.setColor(t.line);
            canvas.drawCircle(c, c, r, paint);
            paint.setStrokeWidth(1.5f);
            paint.setColor(listening ? 0x66FFFFFF : t.micRim);
            rect.set(c - r + 1, c - r + 1.5f, c + r - 1, c + r);
            canvas.drawArc(rect, 205, 130, false, paint);
            paint.setStyle(Paint.Style.FILL);

            int content = listening ? t.onAccent : t.ink;
            if (listening) {
                long elapsed = SystemClock.uptimeMillis() - startedAt;
                float x = c - 43;
                paint.setColor(content);
                for (int i = 0; i < bars.length; i++) {
                    float level = 0.55f + 0.45f * (float) Math.abs(Math.sin(elapsed / 180.0 + i * 0.9));
                    float h = bars[i] * level;
                    rect.set(x, 120 - h / 2f, x + 5, 120 + h / 2f);
                    canvas.drawRoundRect(rect, 2.5f, 2.5f, paint);
                    x += 9;
                }
                textPaint.setColor(content);
                textPaint.setTextSize(22f);
                textPaint.setLetterSpacing(0.05f);
                canvas.drawText(label, c, 180, textPaint);
                textPaint.setTextSize(12f);
                textPaint.setLetterSpacing(0.04f);
                textPaint.setColor(withAlpha(content, 0.7f));
                long seconds = elapsed / 1000;
                canvas.drawText(String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60), c, 200, textPaint);
                postInvalidateOnAnimation();
            } else {
                drawMic(canvas, c, 120, online ? t.accent : t.muted);
                textPaint.setColor(online ? content : t.muted);
                textPaint.setTextSize(22f);
                textPaint.setLetterSpacing(0.05f);
                canvas.drawText(label, c, 184, textPaint);
            }
            if (restore >= 0) canvas.restoreToCount(restore);
            canvas.restore();
        }

        /** Mic glyph from the design's 24-unit icon, drawn 54 units tall centered at (cx, cy). */
        private void drawMic(Canvas canvas, float cx, float cy, int color) {
            canvas.save();
            float s = 54f / 24f;
            canvas.translate(cx - 12 * s, cy - 12 * s);
            canvas.scale(s, s);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            rect.set(8.5f, 2.5f, 15.5f, 14.5f);
            canvas.drawRoundRect(rect, 3.5f, 3.5f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            rect.set(5, 4, 19, 18);
            canvas.drawArc(rect, 0, 180, false, paint);
            canvas.drawLine(12, 18, 12, 21.5f, paint);
            canvas.drawLine(8.5f, 21.5f, 15.5f, 21.5f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.restore();
        }
    }

    /** Four held directions around a center split into Enter (top) and Delete (bottom). */
    private final class DirectionPad extends View {
        private static final int CENTER_ENTER = 4;
        private static final int CENTER_DELETE = 5;
        private static final float C = 150f, R = 142f, RI = 70f, CR = 60f;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path sector = new Path();
        private final Path symbol = new Path();
        private final RectF rect = new RectF();
        private int pressed = -1;
        private boolean centerHeld;
        private boolean gestureCancelled;
        private final Runnable repeat = new Runnable() {
            @Override public void run() {
                if (isEnabled() && pressed >= 0 && pressed < CENTER_ENTER) {
                    sendDirection(pressed);
                    repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS);
                }
            }
        };
        private final Runnable repeatDelete = new Runnable() {
            @Override public void run() {
                if (isEnabled() && pressed == CENTER_DELETE) {
                    listener.onKey(2);
                    repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS);
                }
            }
        };
        private final Runnable selectOnHold = new Runnable() {
            @Override public void run() {
                if (isEnabled() && pressed == CENTER_ENTER) {
                    centerHeld = true;
                    performClick();
                    Toast.makeText(activity, selecting ? "选字模式已开启" : "选字模式已关闭",
                            Toast.LENGTH_SHORT).show();
                }
            }
        };

        DirectionPad(Activity context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setClickable(true);
            setContentDescription("方向遥控盘。中心上半圆轻点回车，长按切换选字；下半圆删除，按住连续删除");
        }

        private float unit() { return Math.min(getWidth(), getHeight()) / 312f; }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float u = unit();
            canvas.save();
            canvas.translate((getWidth() - 300 * u) / 2f, (getHeight() - 300 * u) / 2f);
            canvas.scale(u, u);

            // base plate (+ glowing ring in selection mode)
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(t.padBase);
            canvas.drawCircle(C, C, 148, paint);
            paint.setStyle(Paint.Style.STROKE);
            if (selecting) {
                paint.setStrokeWidth(2f);
                paint.setColor(t.selectRing);
                paint.setShadowLayer(9f, 0, 0, withAlpha(t.selectRing, 0.6f));
                canvas.drawCircle(C, C, 148, paint);
                paint.clearShadowLayer();
            } else {
                paint.setStrokeWidth(1f);
                paint.setColor(t.line);
                canvas.drawCircle(C, C, 148, paint);
            }

            // four keys
            int[] mids = {-90, 0, 90, 180};
            for (int d = 0; d < 4; d++) {
                buildSector(mids[d]);
                boolean on = pressed == d;
                sector.computeBounds(rect, true);
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        on ? t.pressTop : t.keyTop, on ? t.pressBot : t.keyBot, Shader.TileMode.CLAMP));
                if (!on) paint.setShadowLayer(6f, 0, 3f, t.keyShadow);
                canvas.drawPath(sector, paint);
                paint.clearShadowLayer();
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(7f);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(t.padBase);
                canvas.drawPath(sector, paint);
                drawChevron(canvas, mids[d], on ? t.accentText : t.ink);
            }

            // center plate split into Enter / Delete halves
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(t.padBase);
            canvas.drawCircle(C, C, CR + 6, paint);
            Shader centerShader = new RadialGradient(C, 108, 110, t.centerTop, t.centerBot, Shader.TileMode.CLAMP);
            paint.setShadowLayer(6f, 0, 3f, t.keyShadow);
            if (selecting) {
                paint.setShader(new LinearGradient(0, 88, 0, 148, t.accentHi, t.accentDeep, Shader.TileMode.CLAMP));
            } else if (pressed == CENTER_ENTER) {
                paint.setShader(new LinearGradient(0, 88, 0, 148, t.pressTop, t.pressBot, Shader.TileMode.CLAMP));
            } else {
                paint.setShader(centerShader);
            }
            rect.set(C - CR, 148 - CR, C + CR, 148 + CR);
            canvas.drawArc(rect, 180, 180, true, paint);
            paint.setShader(pressed == CENTER_DELETE
                    ? new LinearGradient(0, 152, 0, 212, t.pressTop, t.pressBot, Shader.TileMode.CLAMP)
                    : centerShader);
            rect.set(C - CR, 152 - CR, C + CR, 152 + CR);
            canvas.drawArc(rect, 0, 180, true, paint);
            paint.setShader(null);
            paint.clearShadowLayer();

            int topInk = selecting ? t.onAccent : t.ink;
            drawEnter(canvas, selecting ? t.onAccent : t.accentText);
            drawDelete(canvas, t.ink);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            paint.setTextSize(14f);
            paint.setColor(topInk);
            canvas.drawText(selecting ? "选字中" : "回车", C, 140, paint);
            paint.setColor(t.ink);
            canvas.drawText("删除", C, 198, paint);
            canvas.restore();
        }

        private float px(float radius, float deg) { return C + radius * (float) Math.cos(Math.toRadians(deg)); }
        private float py(float radius, float deg) { return C + radius * (float) Math.sin(Math.toRadians(deg)); }

        private void buildSector(float mid) {
            float a0 = mid - 45, a1 = mid + 45;
            sector.reset();
            sector.moveTo(px(R, a0), py(R, a0));
            rect.set(C - R, C - R, C + R, C + R);
            sector.arcTo(rect, a0, 90, false);
            sector.lineTo(px(RI, a1), py(RI, a1));
            rect.set(C - RI, C - RI, C + RI, C + RI);
            sector.arcTo(rect, a1, -90, false);
            sector.close();
        }

        private void drawChevron(Canvas canvas, float mid, int color) {
            float x = px((R + RI) / 2f, mid), y = py((R + RI) / 2f, mid);
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(mid + 90);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
            symbol.reset();
            symbol.moveTo(-9, 4); symbol.lineTo(0, -6); symbol.lineTo(9, 4);
            canvas.drawPath(symbol, paint);
            canvas.restore();
        }

        private void drawEnter(Canvas canvas, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
            symbol.reset();
            symbol.moveTo(C + 9, 105); symbol.lineTo(C + 9, 114); symbol.lineTo(C - 9, 114);
            symbol.moveTo(C - 4, 109); symbol.lineTo(C - 9, 114); symbol.lineTo(C - 4, 119);
            canvas.drawPath(symbol, paint);
        }

        private void drawDelete(Canvas canvas, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
            symbol.reset();
            symbol.moveTo(C - 12, 172); symbol.lineTo(C - 6, 165); symbol.lineTo(C + 11, 165);
            symbol.lineTo(C + 11, 179); symbol.lineTo(C - 6, 179); symbol.close();
            symbol.moveTo(C, 169); symbol.lineTo(C + 5, 175);
            symbol.moveTo(C + 5, 169); symbol.lineTo(C, 175);
            canvas.drawPath(symbol, paint);
        }

        private int directionAt(float x, float y) {
            float u = unit();
            float dx = (x - getWidth() / 2f) / u;
            float dy = (y - getHeight() / 2f) / u;
            float radius = (float) Math.hypot(dx, dy);
            if (radius < CR + 4) return dy < 0 ? CENTER_ENTER : CENTER_DELETE;
            if (radius > 150) return -1;
            if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? 1 : 3;
            return dy > 0 ? 2 : 0;
        }

        private void sendDirection(int direction) {
            int[] codes = {5, 4, 6, 3};
            listener.onKey(codes[direction] + (selecting ? 4 : 0));
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pressed = directionAt(event.getX(), event.getY());
                gestureCancelled = false;
                centerHeld = false;
                invalidate();
                if (pressed >= 0 && pressed < CENTER_ENTER) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    sendDirection(pressed);
                    repeatHandler.postDelayed(repeat, REPEAT_START_MS);
                } else if (pressed == CENTER_DELETE) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    listener.onKey(2);
                    repeatHandler.postDelayed(repeatDelete, REPEAT_START_MS);
                } else if (pressed == CENTER_ENTER) {
                    repeatHandler.postDelayed(selectOnHold, 520);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (!gestureCancelled && directionAt(event.getX(), event.getY()) != pressed) {
                    gestureCancelled = true;
                    repeatHandler.removeCallbacks(repeat);
                    repeatHandler.removeCallbacks(repeatDelete);
                    repeatHandler.removeCallbacks(selectOnHold);
                    pressed = -1;
                    invalidate();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                int released = pressed;
                repeatHandler.removeCallbacks(repeat);
                repeatHandler.removeCallbacks(repeatDelete);
                repeatHandler.removeCallbacks(selectOnHold);
                pressed = -1;
                invalidate();
                if (action == MotionEvent.ACTION_UP && released == CENTER_ENTER && !centerHeld && !gestureCancelled &&
                        directionAt(event.getX(), event.getY()) == CENTER_ENTER) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    listener.onKey(1);
                }
                return true;
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            if (!isEnabled()) return false;
            selecting = !selecting;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            updateSelection();
            return true;
        }

        @Override public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            if (!enabled) {
                repeatHandler.removeCallbacks(repeat);
                repeatHandler.removeCallbacks(repeatDelete);
                repeatHandler.removeCallbacks(selectOnHold);
                pressed = -1;
                invalidate();
            }
        }
    }

    /** Five-bar waveform mark inside the app logo. */
    private static final class LogoIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;

        LogoIcon(Activity activity, int color) { super(activity); this.color = color; }

        @Override protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            paint.setColor(color);
            paint.setStrokeWidth(2.6f * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            float[][] bars = {{4, 10, 14}, {8, 6, 18}, {12, 9, 15}, {16, 4, 20}, {20, 10, 14}};
            for (float[] b : bars) canvas.drawLine(b[0] * s, b[1] * s, b[0] * s, b[2] * s, paint);
        }
    }

    /** Outline gear (design icon, 24-unit grid). */
    private static final class GearIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outline = new Path();
        private final int color;

        GearIcon(Activity activity, int color) { super(activity); this.color = color; }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth(), getHeight()) / 32f;
            canvas.save();
            canvas.translate((getWidth() - 32 * scale) / 2f, (getHeight() - 32 * scale) / 2f);
            canvas.scale(scale, scale);
            outline.reset();
            for (int i = 0; i < 48; i++) {
                float phase = i % 6;
                float radius = phase == 0 || phase == 5 ? 11.3f : 14.2f;
                double angle = (i * 7.5 - 90) * Math.PI / 180;
                float x = 16 + radius * (float) Math.cos(angle);
                float y = 16 + radius * (float) Math.sin(angle);
                if (i == 0) outline.moveTo(x, y);
                else outline.lineTo(x, y);
            }
            outline.close();
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f);
            paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(outline, paint);
            canvas.drawCircle(16, 16, 4.3f, paint);
            canvas.restore();
        }
    }
}
