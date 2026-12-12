package cn.nexview.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static cn.nexview.mobile.MobileUi.*;

/** Floating toolbar and menus over the remote desktop. */
@android.annotation.SuppressLint("ViewConstructor")
final class SessionControls extends FrameLayout {
    interface Actions {
        void disconnect(); void display(); void clipboard(); void key(int code);
        void chord(int code,int[] modifiers); void shortcut(int code); void text(String value); void mute(); void mouse();
        default boolean textEdit(int deletions,String value){return false;}
        void videoSettings(int field,int value);
        default void displayResolution(RemoteDisplayResolutions.Mode mode) { }
        default void selectDisplay(int index) { display(); }
        void sendFile(); void saveFile(); void secureAttention();
        default void togglePrivacy() { }
    }

    private static final int GLASS_PANEL_BG = 0xFA101F31;
    private static final int GLASS_BAR_BG = 0xF70E1C2F;
    private static final int GLASS_CAPSULE_BG = 0xF00E1C2F;
    private static final int GLASS_BORDER = 0x332D5165;
    private static final int GLASS_ITEM_BG = 0x450E141C;
    private static final int GLASS_ACTIVE_BLUE = 0xED16796F;
    private static final int GLASS_DIVIDER = 0x32FFFFFF;
    private static final int TEXT_PRIMARY = 0xF8FFFFFF;
    private static final int TEXT_SECONDARY = 0xDCE1ECFA;
    private static final int TEXT_DANGER = 0xFFFF9892;
    private static final int NET_GOOD = 0xFF79E7D3;
    private static final int NET_WARN = 0xFFFFC54D;
    private static final int NET_BAD = 0xFFFF6B6B;

    private final MobileUi ui;
    private final Actions actions;
    private final SharedPreferences preferences;
    private static final long MENU_IDLE_MS = 15000;
    private final Runnable menuIdle = () -> {
        if (this.menu == null && !this.keyboardOpen()) collapseMenu();
    };
    private boolean keyboardOpen() { return keyboard != null && keyboard.isOpen(); }
    private final FrameLayout videoArea, overlayLayer, mouseDock;
    private final LinearLayout waiting, privacyNotice;
    private final TextView privacyNoticeText;

    // Collapsed top-left capsule.
    private final LinearLayout collapsedBar;
    private final View collapsedNetDivider;
    private final LinearLayout collapsedNetButton;
    private final View collapsedNetDot;
    private final TextView collapsedNetText;

    // The controls share a fixed top lane. Never cover the Windows title bar.
    private final HorizontalScrollView primaryScroll;
    private final LinearLayout primaryBar;
    private final TextView keyboardTab, controlsTab, videoTab, toolsTab, disconnectTab;
    private final LinearLayout primaryNetButton;
    private final View primaryNetDot;
    private final TextView primaryNetText;

    private LinearLayout menu;
    private ScrollView menuScroll;
    private String menuPage = "";
    private boolean primaryExpanded = false;
    private boolean liveNetworkVisible = true;
    private int bottomNavInset = 0;

    private final RemoteKeyboard keyboard;
    private VirtualMouseBar mouseBar;
    private boolean mouseVisible = true;
    private final ViewTreeObserver.OnGlobalLayoutListener legacyKeyboardLayout = this::legacyKeyboardLayout;

    private void legacyKeyboardLayout() {
        if (android.os.Build.VERSION.SDK_INT >= 30) return;
        android.graphics.Rect visible = new android.graphics.Rect();
        getWindowVisibleDisplayFrame(visible);
        int height = Math.max(0, getRootView().getHeight() - visible.bottom);
        keyboardInsets(height, height > ui.dp(80), 0);
    }

    // Video & display settings state
    private TextView videoFeedback, displayValueButton, resolutionButton, resolutionFeedback;
    private LinearLayout displayListContainer, resolutionListContainer;
    private boolean displayListExpanded, resolutionListExpanded;
    private JSONArray displays = new JSONArray();
    private RemoteDisplayResolutions resolutions = new RemoteDisplayResolutions();
    private int resolutionDisplay;
    private RemoteVideoSettings settings = new RemoteVideoSettings(1);
    private final List<GlassSegmentRow> settingRows = new ArrayList<>();
    private SeekBar bitrateSlider;
    private TextView bitrateValue, bitrateHint;
    private boolean trackingBitrate;
    private final Runnable commitBitrate = this::commitBitrateSelection;

    private void commitBitrateSelection() {
        if (bitrateSlider != null && settings.bitrateSupported && !settings.pending
                && settings.selection.bitrateMbps != bitrateSlider.getProgress()) {
            actions.videoSettings(0, bitrateSlider.getProgress());
        }
    }

    // Privacy & file transfer state
    private RemotePrivacyScreen privacy = new RemotePrivacyScreen();
    private View privacyRow;
    private GlassSwitch privacySwitch;
    private TextView privacyFeedback, privacyLabel;
    private TextView transferLabel, saveFileButton;
    private String transferStatus = "";
    private boolean hasReceivedFile;

    // Control switches (live synced)
    private GlassSwitch virtualMouseSwitch, relativeMouseSwitch, nativeTouchSwitch, gameModeSwitch;
    private View virtualMouseRow, relativeMouseRow, nativeTouchRow;
    private GlassSwitch soundSwitch, liveNetSwitch;

    // Network statistics state
    private RemoteNetworkStatistics.Snapshot network = new RemoteNetworkStatistics().snapshot(0);
    private TextView[][] trafficCells;
    private LinearLayout[] trafficRows;
    private static final int CONNECTION_MODE = 4, LOCAL_ENDPOINT = 5, REMOTE_ENDPOINT = 6, ENCRYPTION = 7;
    private TextView[] networkDetails;
    private boolean endpointsExpanded;
    private View encryptionLock, encryptionOpen;

    private boolean muted, relative = true, secureAttentionVisible;
    private NativeSession gameSession;
    private boolean viewOnly;
    private RemoteVideoView gameVideo;
    private GamePadView gamePad;
    private boolean gameActive;

    SessionControls(Context context, MobileUi ui, RemoteVideoView video,
                    SharedPreferences preferences, Actions actions) {
        super(context);
        this.ui = ui;
        this.actions = actions;
        this.preferences = preferences;
        SharedPreferences defaults = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        mouseVisible = preferences.getBoolean("virtualMouse", defaults.getBoolean("virtualMouse", true));
        liveNetworkVisible = preferences.getBoolean("liveNetwork", defaults.getBoolean("liveNetwork", true));
        setMotionEventSplittingEnabled(true);

        // Reserve independent toolbar and panel space outside the video surface.
        videoArea = new FrameLayout(context);
        videoArea.setMotionEventSplittingEnabled(true);
        videoArea.addView(video, new LayoutParams(-1, -1));
        waiting = ui.column();
        waiting.setMinimumWidth(ui.dp(200));
        waiting.setGravity(Gravity.CENTER);
        waiting.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        waiting.setBackground(ui.background(0xE0202024, 14));
        ProgressBar progress = new ProgressBar(context);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        waiting.addView(progress, ui.size(28, 28));
        ui.gap(waiting, 12);
        TextView message = ui.text(L10n.tr("等待远端画面…"), 14, false);
        message.setTextColor(Color.WHITE);
        message.setGravity(Gravity.CENTER);
        waiting.addView(message);
        videoArea.addView(waiting, new LayoutParams(-2, -2, Gravity.CENTER));
        // Tapping the remote desktop passes directly to Windows without hijacking touches.
        video.remoteInputStarted = () -> { if (primaryExpanded) restartMenuTimer(); };
        addView(videoArea, new LayoutParams(-1, -1));

        // Floating overlay layer above remote desktop
        overlayLayer = new FrameLayout(context);
        overlayLayer.setMotionEventSplittingEnabled(true);
        addView(overlayLayer, new LayoutParams(-1, -1));

        // Privacy warning banner (only visible when remote reports privacy warning)
        privacyNotice = ui.row();
        GradientDrawable noticeBg = ui.background(0xCC292D32, 14);
        noticeBg.setStroke(ui.dp(1), 0x32FFFFFF);
        privacyNotice.setBackground(noticeBg);
        privacyNotice.setGravity(Gravity.CENTER_VERTICAL);
        privacyNotice.setPadding(ui.dp(14), 0, ui.dp(4), 0);
        privacyNotice.setClickable(true);
        privacyNotice.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        privacyNoticeText = ui.text("", 13, false);
        privacyNotice.addView(ui.icon("eye", 0xFFFFC56D), ui.size(18, 18));
        privacyNoticeText.setTextColor(Color.WHITE);
        privacyNoticeText.setPadding(ui.dp(10), ui.dp(8), 0, ui.dp(8));
        privacyNoticeText.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        privacyNotice.addView(privacyNoticeText, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton dismissNotice = new ImageButton(context, null, android.R.attr.borderlessButtonStyle);
        dismissNotice.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        dismissNotice.setColorFilter(0xFFD4D6DA);
        dismissNotice.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dismissNotice.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        dismissNotice.setContentDescription(L10n.tr("知道了"));
        dismissNotice.setOnClickListener(v -> privacyNotice.setVisibility(GONE));
        privacyNotice.addView(dismissNotice, ui.size(40, 40));
        privacyNotice.setVisibility(GONE);
        LayoutParams noticeParams = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        noticeParams.topMargin = ui.dp(16);
        noticeParams.leftMargin = ui.dp(24);
        noticeParams.rightMargin = ui.dp(24);
        overlayLayer.addView(privacyNotice, noticeParams);

        // Collapsed top-left capsule.
        collapsedBar = ui.row();
        collapsedBar.setBackground(glassDrawable(GLASS_CAPSULE_BG, 21));
        collapsedBar.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        collapsedBar.setClickable(true);

        LinearLayout menuTrigger = ui.row();
        menuTrigger.setPadding(ui.dp(10), 0, ui.dp(12), 0);
        menuTrigger.setClickable(true);
        menuTrigger.setFocusable(true);
        menuTrigger.setContentDescription(L10n.tr("菜单"));
        menuTrigger.addView(ui.icon("menu", TEXT_PRIMARY), ui.size(16, 16));
        TextView menuTriggerText = glassText(L10n.tr("菜单"), 13, true, TEXT_PRIMARY);
        menuTriggerText.setPadding(ui.dp(6), 0, 0, 0);
        menuTrigger.addView(menuTriggerText);
        menuTrigger.setOnClickListener(v -> expandPrimaryBar());
        collapsedBar.addView(menuTrigger, ui.size(-2, 42));

        collapsedNetDivider = verticalDivider(18);
        collapsedBar.addView(collapsedNetDivider);

        collapsedNetButton = ui.row();
        collapsedNetButton.setPadding(ui.dp(10), 0, ui.dp(12), 0);
        collapsedNetButton.setClickable(true);
        collapsedNetButton.setFocusable(true);
        collapsedNetButton.setContentDescription(L10n.tr("网络状态"));
        collapsedNetDot = statusDot();
        collapsedNetButton.addView(collapsedNetDot, ui.size(8, 8));
        collapsedNetText = glassText("—", 12, true, TEXT_PRIMARY);
        collapsedNetText.setFontFeatureSettings("tnum");
        collapsedNetText.setSingleLine();
        collapsedNetText.setPadding(ui.dp(7), 0, 0, 0);
        collapsedNetButton.addView(collapsedNetText);
        collapsedNetButton.setOnClickListener(v -> {
            expandPrimaryBar();
            openMenu("network");
        });
        collapsedBar.addView(collapsedNetButton, ui.size(-2, 42));
        overlayLayer.addView(collapsedBar, new LayoutParams(-2, ui.dp(42), Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // The controls share a fixed top lane. Never cover the Windows title bar.
        primaryScroll = new HorizontalScrollView(context);
        primaryScroll.setHorizontalScrollBarEnabled(false);
        primaryScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        primaryScroll.setVisibility(GONE);

        primaryBar = ui.row();
        primaryBar.setBackground(glassDrawable(GLASS_BAR_BG, 23));
        primaryBar.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        primaryBar.setClickable(true);

        keyboardTab = primaryTab(L10n.tr("键盘"), TEXT_PRIMARY, () -> {
            if (!closeKeyboard()) toggleMenu("keyboard");
        });
        controlsTab = primaryTab(L10n.tr("操控"), TEXT_PRIMARY, () -> toggleMenu("controls"));
        videoTab = primaryTab(L10n.tr("画面"), TEXT_PRIMARY, () -> toggleMenu("video"));
        toolsTab = primaryTab(L10n.tr("工具"), TEXT_PRIMARY, () -> toggleMenu("tools"));
        disconnectTab = primaryTab(L10n.tr("断开"), TEXT_DANGER, () -> {
            closeMenu();
            closeKeyboard();
            actions.disconnect();
        });
        primaryBar.addView(keyboardTab, tabParams());
        primaryBar.addView(controlsTab, tabParams());
        primaryBar.addView(videoTab, tabParams());
        primaryBar.addView(toolsTab, tabParams());
        primaryBar.addView(disconnectTab, 0, tabParams());
        primaryBar.addView(verticalDivider(20));

        primaryNetButton = ui.row();
        primaryNetButton.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        primaryNetButton.setClickable(true);
        primaryNetButton.setFocusable(true);
        primaryNetButton.setContentDescription(L10n.tr("网络状态"));
        primaryNetDot = statusDot();
        primaryNetButton.addView(primaryNetDot, ui.size(8, 8));
        primaryNetText = glassText("—", 12, true, TEXT_PRIMARY);
        primaryNetText.setFontFeatureSettings("tnum");
        primaryNetText.setSingleLine();
        primaryNetText.setPadding(ui.dp(6), 0, 0, 0);
        primaryNetButton.addView(primaryNetText);
        primaryNetButton.setOnClickListener(v -> toggleMenu("network"));
        primaryBar.addView(primaryNetButton, ui.size(-2, 38));

        FrameLayout collapseBtn = new FrameLayout(context);
        collapseBtn.setClickable(true);
        collapseBtn.setFocusable(true);
        collapseBtn.setContentDescription(L10n.tr("收起菜单"));
        collapseBtn.addView(ui.icon("close", TEXT_SECONDARY), new LayoutParams(ui.dp(16), ui.dp(16), Gravity.CENTER));
        collapseBtn.setOnClickListener(v -> collapsePrimaryBar());
        primaryBar.addView(collapseBtn, 0, ui.size(42, 38));

        primaryScroll.addView(primaryBar, new LayoutParams(-2, ui.dp(46)));
        overlayLayer.addView(primaryScroll, new LayoutParams(-2, ui.dp(46), Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // Floating virtual mouse bar at bottom-right (doesn't squeeze remote desktop)
        mouseDock = new FrameLayout(context);
        mouseDock.setMotionEventSplittingEnabled(true);
        mouseDock.setVisibility(GONE);
        overlayLayer.addView(mouseDock, new LayoutParams(ui.dp(VirtualMouseBar.WIDTH_DP), ui.dp(VirtualMouseBar.HEIGHT_DP), Gravity.BOTTOM | Gravity.END));

        keyboard = new RemoteKeyboard(context, ui, actions, () -> {
            positionMouse();
            requestLayout();
        });
        keyboard.setDeviceOptions(preferences);
        addView(keyboard, new LayoutParams(-1, ui.dp(44), Gravity.BOTTOM));

        renderLiveNetworkPills();
        updatePrimaryTabStyles();
    }

    private GradientDrawable glassDrawable(int color, int radiusDp) {
        GradientDrawable shape = ui.background(color, radiusDp);
        shape.setStroke(ui.dp(1), GLASS_BORDER);
        return shape;
    }

    private TextView glassText(String label, int sizeSp, boolean bold, int color) {
        TextView view = ui.text(label, sizeSp, bold);
        view.setTextColor(color);
        view.setShadowLayer(2.5f, 0f, 1f, 0xB0000000);
        return view;
    }

    private View verticalDivider(int heightDp) {
        View line = new View(getContext());
        line.setBackgroundColor(GLASS_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(1), ui.dp(heightDp));
        lp.leftMargin = ui.dp(3);
        lp.rightMargin = ui.dp(3);
        line.setLayoutParams(lp);
        return line;
    }

    private View statusDot() {
        View dot = new View(getContext());
        dot.setBackground(ui.background(NET_WARN, 4));
        dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return dot;
    }

    private TextView primaryTab(String label, int color, Runnable action) {
        TextView tab = glassText(label, 13, false, color);
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine();
        tab.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        tab.setClickable(true);
        tab.setFocusable(true);
        tab.setContentDescription(label);
        tab.setOnClickListener(v -> action.run());
        return tab;
    }

    private LinearLayout.LayoutParams tabParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, ui.dp(38));
        lp.leftMargin = ui.dp(1);
        lp.rightMargin = ui.dp(1);
        return lp;
    }

    private void expandPrimaryBar() {
        restartMenuTimer();
        if (primaryExpanded) return;
        primaryExpanded = true;
        collapsedBar.animate().cancel();
        primaryScroll.animate().cancel();
        collapsedBar.setVisibility(GONE);
        collapsedBar.setAlpha(1f);
        collapsedBar.setTranslationY(0f);
        primaryScroll.setAlpha(1f);
        primaryScroll.setTranslationY(0f);
        primaryScroll.scrollTo(0,0);
        primaryScroll.setVisibility(VISIBLE);
        updatePrimaryTabStyles();
        requestLayout();
    }

    private void collapsePrimaryBar() {
        closeKeyboard();
        collapseMenu();
    }

    private void restartMenuTimer() {
        removeCallbacks(menuIdle);
        postDelayed(menuIdle, MENU_IDLE_MS);
    }

    private void collapseMenu() {
        if (!primaryExpanded) return;
        removeCallbacks(menuIdle);
        closeMenu();
        primaryExpanded = false;
        primaryScroll.animate().cancel();
        collapsedBar.animate().cancel();
        primaryScroll.setVisibility(GONE);
        collapsedBar.setVisibility(VISIBLE);
        updatePrimaryTabStyles();
        requestLayout();
    }

    private void toggleMenu(String page) {
        if (menu != null && page.equals(menuPage)) {
            closeMenu();
        } else {
            openMenu(page);
        }
    }

    private void updatePrimaryTabStyles() {
        styleTab(controlsTab, menu != null && "controls".equals(menuPage), TEXT_PRIMARY);
        styleTab(videoTab, menu != null && "video".equals(menuPage), TEXT_PRIMARY);
        styleTab(toolsTab, menu != null && "tools".equals(menuPage), TEXT_PRIMARY);
        styleTab(keyboardTab, keyboard.isOpen() || "keyboard".equals(menuPage), TEXT_PRIMARY);
        boolean netActive = menu != null && "network".equals(menuPage);
        primaryNetButton.setBackground(netActive ? ui.background(GLASS_ACTIVE_BLUE, 18) : null);
    }

    private void styleTab(TextView tab, boolean active, int defaultColor) {
        tab.setBackground(active ? ui.background(GLASS_ACTIVE_BLUE, 18) : null);
        tab.setTextColor(active ? Color.WHITE : defaultColor);
        tab.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    void setDisplays(JSONArray list, int selected) {
        displays = list == null ? new JSONArray() : list;
        resolutionDisplay = selected;
        renderDisplaySelector();
    }

    void setRelative(boolean value) {
        relative = value;
        syncControlSwitches();
    }

    void setHostPlatform(String platform) {
        keyboard.setPlatform(platform);
        boolean visible = "windows".equals(platform);
        if (secureAttentionVisible == visible) return;
        secureAttentionVisible = visible;
        if (menu != null && "tools".equals(menuPage)) openMenu("tools");
    }

    void attachGamePad(NativeSession session, RemoteVideoView video) {
        gameSession = session;
        viewOnly = session.viewOnly;
        if (session.viewOnly) {
            keyboardTab.setVisibility(GONE);
            controlsTab.setVisibility(GONE);
            primaryBar.addView(glassText("仅观看", 14, true, NET_GOOD), 0);
        }
        gameVideo = video;
        video.setStreamFrameRate(settings.applied.frameRate);
        video.setHostCursor(preferences.getBoolean("hostCursor", true));
        if (!viewOnly && preferences.getBoolean("gameMode", false)) setGameMode(true);
    }

    private void setNativeTouch(boolean enabled) {
        if (gameVideo == null) return;
        preferences.edit().putBoolean("nativeTouch", enabled).apply();
        gameVideo.setNativeTouch(enabled);
        positionMouse();
        syncControlSwitches();
    }

    void refreshTouchCapability() {
        if (gameVideo == null) return;
        boolean useTouch = gameSession != null && !viewOnly && gameSession.supportsNativeTouch()
                && preferences.getBoolean("nativeTouch", getContext().getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("nativeTouch", false));
        if (gameVideo.nativeTouchEnabled() != useTouch) gameVideo.setNativeTouch(useTouch);
        positionMouse();
        if (menu != null && "controls".equals(menuPage)) openMenu("controls");
    }

    private void setGameMode(boolean enabled) {
        if (gameActive == enabled) return;
        closeKeyboard();
        cancelMouseInput();
        gameActive = enabled;
        preferences.edit().putBoolean("gameMode", enabled).apply();
        keyboardTab.setEnabled(!gameActive);
        keyboardTab.setAlpha(gameActive ? 0.45f : 1f);
        if (gameVideo != null) gameVideo.setGameMode(gameActive);
        if (gameActive && gamePad == null && gameSession != null) {
            gamePad = new GamePadView(getContext(), gameSession);
            videoArea.addView(gamePad, new LayoutParams(-1, -1));
        }
        if (gamePad != null) {
            gamePad.setVisibility(gameActive && waiting.getVisibility() == GONE ? VISIBLE : GONE);
        }
        positionMouse();
        syncControlSwitches();
    }

    void attachMouseBar(VirtualMouseBar bar) {
        mouseBar = bar;
        mouseDock.removeAllViews();
        mouseDock.addView(bar, new LayoutParams(ui.dp(VirtualMouseBar.WIDTH_DP), ui.dp(VirtualMouseBar.HEIGHT_DP)));
        positionMouse();
    }

    void cancelMouseInput() {
        if (gameVideo != null) gameVideo.releaseMouse();
        if (mouseBar != null) mouseBar.cancelInput();
        if (gameActive && gamePad != null) gamePad.release();
    }

    private void setVirtualMouseVisible(boolean visible) {
        cancelMouseInput();
        mouseVisible = visible;
        preferences.edit().putBoolean("virtualMouse", visible).apply();
        positionMouse();
        syncControlSwitches();
    }

    private void positionMouse() {
        if (mouseBar == null || gameVideo == null) return;
        boolean visible = !viewOnly && !gameActive && !gameVideo.nativeTouchEnabled() && mouseVisible
                && waiting.getVisibility() == GONE;
        if (!visible && mouseDock.getVisibility() == VISIBLE) cancelMouseInput();
        mouseDock.setVisibility(visible ? VISIBLE : GONE);
        requestLayout();
    }

    void setMuted(boolean value) {
        muted = value;
        if (soundSwitch != null) soundSwitch.setChecked(!muted);
    }

    void videoSize(int width, int height) {
        waiting.setVisibility(GONE);
        if (gameActive && gamePad != null) gamePad.setVisibility(VISIBLE);
        positionMouse();
    }

    void resetVideoStatistics() {
        statistics(new RemoteNetworkStatistics.Snapshot(network.report, 0, 0, 0, Double.NaN,
                network.rtt, network.remoteEncoder, network.localDecoder));
    }

    void statistics(RemoteNetworkStatistics.Snapshot value) {
        network = value;
        renderLiveNetworkPills();
        renderNetwork();
    }

    void videoSettings(RemoteVideoSettings value) {
        settings = value;
        if (gameVideo != null) gameVideo.setStreamFrameRate(value.applied.frameRate);
        renderVideoSettings();
    }

    void displayResolutions(RemoteDisplayResolutions value, int display) {
        resolutions = value;
        resolutionDisplay = display;
        renderDisplaySelector();
        renderResolutions();
    }

    void privacyScreen(RemotePrivacyScreen value) {
        privacy = value;
        renderPrivacy();
    }

    void fileStatus(String status, boolean received) {
        transferStatus = status;
        hasReceivedFile = received;
        renderFileStatus();
    }

    private void renderFileStatus() {
        if (transferLabel != null) {
            transferLabel.setText(transferStatus);
            transferLabel.setVisibility(transferStatus.isEmpty() ? GONE : VISIBLE);
        }
        if (saveFileButton != null) {
            View row = saveFileButton.getTag() instanceof View ? (View) saveFileButton.getTag() : saveFileButton;
            row.setVisibility(hasReceivedFile ? VISIBLE : GONE);
        }
    }

    private void saveMenuPosition() {
        if (menuScroll != null && menuScroll.getHeight() > 0 && !menuPage.isEmpty()) {
            SharedPreferences.Editor editor = preferences.edit().putInt("menuScroll." + menuPage, menuScroll.getScrollY());
            if ("video".equals(menuPage)) editor.putString("videoPicker",
                    displayListExpanded ? "display" : resolutionListExpanded ? "resolution" : "");
            editor.apply();
        }
    }

    private void closeMenu() {
        saveMenuPosition();
        displayListExpanded = false;
        resolutionListExpanded = false;
        displayValueButton = resolutionButton = resolutionFeedback = null;
        displayListContainer = resolutionListContainer = null;
        if (menu != null) {
            overlayLayer.removeView(menu);
            menu = null;
            menuScroll = null;
        }
        menuPage = "";
        videoFeedback = transferLabel = saveFileButton = null;
        privacyFeedback = privacyLabel = null;
        privacyRow = null;
        privacySwitch = null;
        virtualMouseSwitch = relativeMouseSwitch = nativeTouchSwitch = gameModeSwitch = null;
        virtualMouseRow = relativeMouseRow = nativeTouchRow = null;
        soundSwitch = liveNetSwitch = null;
        trafficCells = null;
        trafficRows = null;
        networkDetails = null;
        encryptionLock = encryptionOpen = null;
        removeCallbacks(commitBitrate);
        bitrateSlider = null;
        bitrateValue = bitrateHint = null;
        trackingBitrate = false;
        settingRows.clear();
        updatePrimaryTabStyles();
    }

    boolean closeTools() {
        if (menu != null) {
            closeMenu();
            return true;
        }
        if (primaryExpanded) {
            collapsePrimaryBar();
            return true;
        }
        return false;
    }

    private void openMenu(String page) {
        cancelMouseInput();
        closeKeyboard();
        closeMenu();
        if (!primaryExpanded) expandPrimaryBar();
        restartMenuTimer();
        menuPage = page;
        if ("video".equals(page)) {
            String expanded = preferences.getString("videoPicker", "");
            displayListExpanded = "display".equals(expanded);
            resolutionListExpanded = "resolution".equals(expanded);
        }

        menu = ui.column();
        menu.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(12));
        menu.setBackground(glassDrawable(GLASS_PANEL_BG, 18));
        menu.setClickable(true);
        menu.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        // Panel header
        LinearLayout header = ui.row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        String heading = "keyboard".equals(page) ? L10n.tr("键盘")
                : "controls".equals(page) ? L10n.tr("操控开关")
                : "video".equals(page) ? L10n.tr("画面设置")
                : "tools".equals(page) ? L10n.tr("工具与安全")
                : L10n.tr("实时网络状态");
        TextView title = glassText(heading, 15, true, TEXT_PRIMARY);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout closeBtn = new FrameLayout(getContext());
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setContentDescription(L10n.tr("关闭控制栏"));
        closeBtn.addView(ui.icon("close", TEXT_SECONDARY), new LayoutParams(ui.dp(16), ui.dp(16), Gravity.CENTER));
        closeBtn.setOnClickListener(v -> closeMenu());
        header.addView(closeBtn, 0, ui.size(38, 38));
        TextView leave = primaryTab(L10n.tr("断开"), TEXT_DANGER, () -> {
            closeMenu();
            closeKeyboard();
            actions.disconnect();
        });
        header.addView(leave, 1, ui.size(58, 38));
        title.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        menu.addView(header);

        View headerLine = new View(getContext());
        headerLine.setBackgroundColor(GLASS_DIVIDER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, ui.dp(1));
        hlp.topMargin = ui.dp(6);
        hlp.bottomMargin = ui.dp(8);
        menu.addView(headerLine, hlp);

        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        menuScroll = scroll;
        menu.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = ui.column();
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));

        if ("keyboard".equals(page)) {
            boolean computerFirst = preferences.getBoolean("computerKeyboard", true);
            for (boolean desktop : new boolean[]{computerFirst, !computerFirst}) {
                String label = L10n.tr(desktop ? "虚拟键盘" : "系统键盘");
                if (desktop == computerFirst && preferences.contains("computerKeyboard")) label += "  ✓";
                TextView option = glassPillButton(label, () -> openKeyboard(desktop));
                body.addView(option, new LinearLayout.LayoutParams(-1, ui.dp(40)));
                if (desktop == computerFirst) ui.gap(body, 6);
            }
        } else if ("controls".equals(page)) {
            buildControlsPage(body);
        } else if ("video".equals(page)) {
            buildVideoPage(body);
        } else if ("tools".equals(page)) {
            buildToolsPage(body);
        } else {
            scroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_INSET);
            body.setPadding(0, 0, ui.dp(4), 0);
            buildNetworkPage(body);
        }

        overlayLayer.addView(menu, new LayoutParams(ui.dp("network".equals(page) ? 308 : 276), -2,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        int previousY = preferences.getInt("menuScroll." + page, 0);
        scroll.post(() -> { if (menuScroll == scroll) scroll.scrollTo(0, previousY); });
        primaryScroll.bringToFront();
        mouseDock.bringToFront();
        menu.bringToFront();
        updatePrimaryTabStyles();
        requestLayout();
    }

    private void buildControlsPage(LinearLayout body) {
        virtualMouseSwitch = new GlassSwitch(getContext(), ui, L10n.tr("虚拟鼠标"), mouseVisible,
                checked -> setVirtualMouseVisible(checked));
        virtualMouseRow = addSwitchRow(body, L10n.tr("虚拟鼠标"), virtualMouseSwitch);

        relativeMouseSwitch = new GlassSwitch(getContext(), ui, L10n.tr("相对鼠标（触控板）"), relative,
                checked -> {
                    if (checked != relative) actions.mouse();
                });
        relativeMouseRow = addSwitchRow(body, L10n.tr("相对鼠标（触控板）"), relativeMouseSwitch);

        if (gameSession != null && gameSession.supportsNativeTouch()) {
            boolean nt = gameVideo != null && gameVideo.nativeTouchEnabled();
            nativeTouchSwitch = new GlassSwitch(getContext(), ui, L10n.tr("原生触控"), nt, this::setNativeTouch);
            nativeTouchRow = addSwitchRow(body, L10n.tr("原生触控"), nativeTouchSwitch);
        }

        GlassSwitch hostCursor = new GlassSwitch(getContext(), ui, "跟随被控端鼠标",
                preferences.getBoolean("hostCursor", true), enabled -> {
                    preferences.edit().putBoolean("hostCursor", enabled).apply();
                    if (gameVideo != null) gameVideo.setHostCursor(enabled);
                });
        addSwitchRow(body, "跟随被控端鼠标", hostCursor);

        gameModeSwitch = new GlassSwitch(getContext(), ui, L10n.tr("游戏模式"), gameActive, this::setGameMode);
        addSwitchRow(body, L10n.tr("游戏模式"), gameModeSwitch);

        syncControlSwitches();
    }

    private void syncControlSwitches() {
        boolean nativeTouch = gameVideo != null && gameVideo.nativeTouchEnabled();
        if (virtualMouseSwitch != null) {
            boolean canUseMouse = !gameActive && !nativeTouch;
            virtualMouseSwitch.setChecked(mouseVisible);
            virtualMouseSwitch.setEnabled(canUseMouse);
            if (virtualMouseRow != null) {
                virtualMouseRow.setEnabled(canUseMouse);
                virtualMouseRow.setAlpha(canUseMouse ? 1f : 0.45f);
            }
        }
        if (relativeMouseSwitch != null) {
            boolean canRelative = !gameActive && !nativeTouch;
            relativeMouseSwitch.setChecked(relative);
            relativeMouseSwitch.setEnabled(canRelative);
            if (relativeMouseRow != null) {
                relativeMouseRow.setEnabled(canRelative);
                relativeMouseRow.setAlpha(canRelative ? 1f : 0.45f);
            }
        }
        if (nativeTouchSwitch != null) {
            boolean canTouch = !gameActive && gameSession != null && gameSession.supportsNativeTouch();
            nativeTouchSwitch.setChecked(nativeTouch);
            nativeTouchSwitch.setEnabled(canTouch);
            if (nativeTouchRow != null) {
                nativeTouchRow.setEnabled(canTouch);
                nativeTouchRow.setAlpha(canTouch ? 1f : 0.45f);
            }
        }
        if (gameModeSwitch != null) {
            gameModeSwitch.setChecked(gameActive);
        }
    }

    private void buildVideoPage(LinearLayout body) {
        videoFeedback = glassText("", 11, false, TEXT_SECONDARY);
        videoFeedback.setPadding(0, 0, 0, ui.dp(6));
        body.addView(videoFeedback);

        // Display row with inline translucent picker
        LinearLayout displayRow = ui.row();
        displayRow.setMinimumHeight(ui.dp(36));
        displayRow.addView(glassText(L10n.tr("显示器"), 13, true, TEXT_SECONDARY), new LinearLayout.LayoutParams(0, -2, 1));
        displayValueButton = glassPillButton(L10n.tr("主屏"), this::toggleDisplayList);
        displayRow.addView(displayValueButton, ui.size(-2, 30));
        body.addView(displayRow, new LinearLayout.LayoutParams(-1, -2));

        displayListContainer = ui.column();
        displayListContainer.setVisibility(GONE);
        body.addView(displayListContainer, new LinearLayout.LayoutParams(-1, -2));
        ui.gap(body, 8);

        // Resolution row with inline translucent picker (no opaque AlertDialog!)
        LinearLayout resRow = ui.row();
        resRow.setMinimumHeight(ui.dp(36));
        resRow.addView(glassText(L10n.tr("分辨率"), 13, true, TEXT_SECONDARY), new LinearLayout.LayoutParams(0, -2, 1));
        resolutionButton = glassPillButton("—", this::toggleResolutionList);
        resRow.addView(resolutionButton, ui.size(-2, 30));
        body.addView(resRow, new LinearLayout.LayoutParams(-1, -2));

        resolutionListContainer = ui.column();
        resolutionListContainer.setVisibility(GONE);
        body.addView(resolutionListContainer, new LinearLayout.LayoutParams(-1, -2));

        resolutionFeedback = glassText("", 11, false, TEXT_SECONDARY);
        resolutionFeedback.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(resolutionFeedback);
        ui.gap(body, 10);

        buildBitrateSlider(body);
        ui.gap(body, 10);
        settingRows.add(new GlassSegmentRow(body, 1, L10n.tr("采集帧率"),
                new String[]{"30", "60", "120", "144"}, new int[]{30, 60, 120, 144}));
        ui.gap(body, 10);
        settingRows.add(new GlassSegmentRow(body, 2, L10n.tr("画面偏好"),
                new String[]{L10n.tr("帧率"), L10n.tr("画质"), L10n.tr("平衡")}, new int[]{0, 1, 2}));

        renderDisplaySelector();
        renderResolutions();
        renderVideoSettings();
    }

    private void buildToolsPage(LinearLayout body) {
        soundSwitch = new GlassSwitch(getContext(), ui, L10n.tr("远端声音"), !muted, checked -> {
            if (checked == muted) actions.mute();
        });
        addSwitchRow(body, L10n.tr("远端声音"), soundSwitch);

        if (privacy.desktopAvailable && !viewOnly) {
            privacySwitch = new GlassSwitch(getContext(), ui, L10n.tr("被控端隐私屏"), false, checked -> actions.togglePrivacy());
            privacyRow = addSwitchRow(body, L10n.tr("被控端隐私屏"), privacySwitch);
            privacyLabel = (TextView) ((LinearLayout) privacyRow).getChildAt(0);
            privacyFeedback = glassText("", 11, false, TEXT_SECONDARY);
            privacyFeedback.setPadding(ui.dp(2), 0, 0, ui.dp(6));
            privacyFeedback.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            body.addView(privacyFeedback);
        }

        liveNetSwitch = new GlassSwitch(getContext(), ui, L10n.tr("实时网络浮窗"), liveNetworkVisible, checked -> {
            liveNetworkVisible = checked;
            preferences.edit().putBoolean("liveNetwork", checked).apply();
            renderLiveNetworkPills();
        });
        addSwitchRow(body, L10n.tr("实时网络浮窗"), liveNetSwitch);

        View divider = new View(getContext());
        divider.setBackgroundColor(GLASS_DIVIDER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, ui.dp(1));
        dlp.topMargin = ui.dp(6);
        dlp.bottomMargin = ui.dp(8);
        body.addView(divider, dlp);

        if (viewOnly) return;
        addActionRow(body, L10n.tr("发送文件"), () -> {
            closeMenu();
            actions.sendFile();
        });
        transferLabel = glassText(transferStatus, 11, false, TEXT_SECONDARY);
        transferLabel.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(4));
        transferLabel.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(transferLabel);

        saveFileButton = addActionRow(body, L10n.tr("保存收到的文件"), () -> {
            closeMenu();
            actions.saveFile();
        });
        addActionRow(body, L10n.tr("同步剪贴板"), () -> {
            closeMenu();
            actions.clipboard();
        });
        if (secureAttentionVisible) {
            addActionRow(body, L10n.tr("发送 Ctrl+Alt+Del"), () -> {
                closeMenu();
                actions.secureAttention();
            });
        }

        renderPrivacy();
        renderFileStatus();
    }

    private LinearLayout addSwitchRow(LinearLayout body, String label, GlassSwitch toggle) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(42));
        row.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
        TextView title = glassText(label, 14, true, TEXT_PRIMARY);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(toggle, ui.size(44, 24));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(label);
        row.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.toggle();
        });
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private TextView addActionRow(LinearLayout body, String label, Runnable action) {
        LinearLayout row = ui.row();
        row.setBackground(glassItemDrawable(false));
        row.setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(9));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(label);
        row.setOnClickListener(v -> action.run());
        TextView text = glassText(label, 13, true, TEXT_PRIMARY);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        TextView chevron = glassText(">", 14, true, TEXT_SECONDARY);
        row.addView(chevron);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = ui.dp(7);
        body.addView(row, lp);
        // Return a TextView-compatible handle for saveFileButton visibility toggling by tagging the row
        text.setTag(row);
        return text;
    }

    private TextView glassPillButton(String label, Runnable click) {
        TextView button = glassText(label, 12, true, TEXT_PRIMARY);
        button.setBackground(glassItemDrawable(false));
        button.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine();
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(v -> click.run());
        return button;
    }

    private GradientDrawable glassItemDrawable(boolean selected) {
        GradientDrawable shape = ui.background(selected ? GLASS_ACTIVE_BLUE : GLASS_ITEM_BG, 10);
        shape.setStroke(ui.dp(1), selected ? 0xB892CCFF : 0x32FFFFFF);
        return shape;
    }

    private void toggleDisplayList() {
        int count = Math.min(displays.length(), 8);
        if (count <= 1) {
            actions.display();
            return;
        }
        resolutionListExpanded = false;
        if (resolutionListContainer != null) resolutionListContainer.setVisibility(GONE);
        displayListExpanded = !displayListExpanded;
        renderDisplaySelector();
        requestLayout();
    }

    private void renderDisplaySelector() {
        if (displayValueButton == null) return;
        int count = Math.min(displays.length(), 8);
        String label;
        if (count <= 0) {
            label = L10n.tr("等待中");
        } else if (count == 1) {
            label = L10n.tr("主屏");
        } else {
            label = L10n.format("屏 {0}/{1}", resolutionDisplay + 1, count) + (displayListExpanded ? " ^" : " v");
        }
        displayValueButton.setText(label);
        displayValueButton.setContentDescription(L10n.tr("显示器") + "，" + label);
        if (displayListContainer == null) return;
        displayListContainer.removeAllViews();
        if (!displayListExpanded || count <= 1) {
            displayListContainer.setVisibility(GONE);
            return;
        }
        displayListContainer.setVisibility(VISIBLE);
        for (int i = 0; i < count; i++) {
            final int index = i;
            JSONObject d = displays.optJSONObject(i);
            String name = (i + 1) + " · " + (d == null ? L10n.tr("显示器") : d.optString("name", L10n.tr("显示器")));
            TextView item = glassText(name, 12, i == resolutionDisplay, TEXT_PRIMARY);
            item.setBackground(glassItemDrawable(i == resolutionDisplay));
            item.setPadding(ui.dp(10), ui.dp(7), ui.dp(10), ui.dp(7));
            item.setClickable(true);
            item.setFocusable(true);
            item.setOnClickListener(v -> {
                displayListExpanded = false;
                actions.selectDisplay(index);
                renderDisplaySelector();
                requestLayout();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = ui.dp(5);
            displayListContainer.addView(item, lp);
        }
    }

    private void toggleResolutionList() {
        RemoteDisplayResolutions.Display display = resolutions.display(resolutionDisplay);
        if (display == null || resolutions.pending || display.modes.isEmpty()) return;
        displayListExpanded = false;
        if (displayListContainer != null) displayListContainer.setVisibility(GONE);
        resolutionListExpanded = !resolutionListExpanded;
        renderResolutions();
        requestLayout();
    }

    private void renderResolutions() {
        if (resolutionButton == null) return;
        RemoteDisplayResolutions.Display display = resolutions.display(resolutionDisplay);
        boolean enabled = !viewOnly && display != null && !display.modes.isEmpty() && !resolutions.pending;
        String text = display == null ? L10n.tr("不支持")
                : display.current.label() + (resolutionListExpanded ? " ^" : " v");
        resolutionButton.setText(text);
        resolutionButton.setEnabled(enabled);
        resolutionButton.setAlpha(enabled ? 1f : 0.45f);
        String feedback = resolutions.feedback();
        if (resolutionFeedback != null) {
            resolutionFeedback.setText(feedback);
            resolutionFeedback.setVisibility(feedback.isEmpty() ? GONE : VISIBLE);
        }
        if (resolutionListContainer == null) return;
        resolutionListContainer.removeAllViews();
        if (!resolutionListExpanded || !enabled) {
            resolutionListContainer.setVisibility(GONE);
            return;
        }
        resolutionListContainer.setVisibility(VISIBLE);
        for (RemoteDisplayResolutions.Mode mode : display.modes) {
            boolean current = display.current.same(mode);
            TextView item = glassText(mode.label(), 12, current, TEXT_PRIMARY);
            item.setBackground(glassItemDrawable(current));
            item.setPadding(ui.dp(10), ui.dp(7), ui.dp(10), ui.dp(7));
            item.setClickable(true);
            item.setFocusable(true);
            item.setOnClickListener(v -> {
                resolutionListExpanded = false;
                RemoteDisplayResolutions.Display latest = resolutions.display(resolutionDisplay);
                if (latest != null && latest.id == display.id && latest.key.equals(display.key)) {
                    actions.displayResolution(mode);
                }
                renderResolutions();
                requestLayout();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = ui.dp(5);
            resolutionListContainer.addView(item, lp);
        }
    }

    private void buildBitrateSlider(LinearLayout body) {
        LinearLayout title = ui.row();
        String label = getContext().getString(R.string.session_bitrate_limit);
        title.addView(glassText(label, 12, true, TEXT_SECONDARY), new LinearLayout.LayoutParams(0, -2, 1));
        bitrateValue = glassText("", 12, true, TEXT_PRIMARY);
        bitrateValue.setFontFeatureSettings("tnum");
        title.addView(bitrateValue);
        body.addView(title);

        bitrateSlider = new SeekBar(getContext());
        bitrateSlider.setMax(RemoteVideoSettings.MAX_BITRATE_MBPS);
        bitrateSlider.setContentDescription(label);
        bitrateSlider.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF5BAAFF));
        bitrateSlider.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFACD4FF));
        bitrateSlider.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        body.addView(bitrateSlider, new LinearLayout.LayoutParams(-1, ui.dp(38)));
        bitrateHint = glassText("", 11, false, TEXT_SECONDARY);
        body.addView(bitrateHint);

        bitrateSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                renderBitrateValue(value);
                if (fromUser && !trackingBitrate) {
                    removeCallbacks(commitBitrate);
                    postDelayed(commitBitrate, 250);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {
                trackingBitrate = true;
                removeCallbacks(commitBitrate);
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                trackingBitrate = false;
                commitBitrate.run();
            }
        });
    }

    private void renderBitrateValue(int value) {
        String text = value == 0 ? getContext().getString(R.string.session_bitrate_auto) : value + " Mbps";
        bitrateValue.setText(text);
        if (android.os.Build.VERSION.SDK_INT >= 30) bitrateSlider.setStateDescription(text);
    }

    private void renderVideoSettings() {
        if (videoFeedback != null) {
            String feedback = settings.feedback();
            videoFeedback.setText(feedback);
            videoFeedback.setVisibility(feedback.isEmpty() ? GONE : VISIBLE);
        }
        if (bitrateSlider != null) {
            bitrateSlider.setEnabled(settings.bitrateSupported && !settings.pending);
            if (!trackingBitrate) bitrateSlider.setProgress(settings.selection.bitrateMbps);
            renderBitrateValue(bitrateSlider.getProgress());
            bitrateHint.setText(settings.bitrateSupported ? R.string.session_bitrate_hint
                    : R.string.session_bitrate_unavailable);
        }
        for (GlassSegmentRow row : settingRows) row.render();
    }

    private void renderPrivacy() {
        if (menu != null && "tools".equals(menuPage) && (privacyRow != null) != privacy.desktopAvailable) {
            openMenu("tools");
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        privacy.tick(now);
        String warning = privacy.sessionWarning(now);
        if (!android.text.TextUtils.equals(privacyNoticeText.getText(), warning)) {
            privacyNotice.setVisibility(warning.isEmpty() ? GONE : VISIBLE);
            privacyNoticeText.setText(warning);
        }
        if (privacyFeedback != null) {
            String feedback = privacy.feedback(now);
            if (!android.text.TextUtils.equals(privacyFeedback.getText(), feedback)) privacyFeedback.setText(feedback);
            privacyFeedback.setVisibility(feedback.isEmpty() ? GONE : VISIBLE);
        }
        if (privacySwitch == null || privacyRow == null) return;
        boolean enabled = privacy.enabled(now);
        boolean canToggle = privacy.canToggle(now);
        privacySwitch.setChecked(enabled);
        privacySwitch.setEnabled(canToggle);
        privacyRow.setEnabled(canToggle);
        privacyRow.setAlpha(canToggle ? 1f : 0.45f);
        if (privacyLabel != null) {
            privacyLabel.setText(L10n.tr("被控端隐私屏"));
        }
        String action = privacy.active() ? L10n.tr("关闭隐私屏") : L10n.tr("开启隐私屏");
        privacyRow.setContentDescription(action + "，" + privacy.status(now));
    }

    private void renderLiveNetworkPills() {
        collapsedNetDivider.setVisibility(liveNetworkVisible ? VISIBLE : GONE);
        collapsedNetButton.setVisibility(liveNetworkVisible ? VISIBLE : GONE);

        String summary = formatCompactNetwork(network);
        int dotColor = networkHealthColor(network);
        collapsedNetDot.setBackground(ui.background(dotColor, 4));
        collapsedNetText.setText(summary);

        if (liveNetworkVisible) {
            primaryNetDot.setVisibility(VISIBLE);
            primaryNetDot.setBackground(ui.background(dotColor, 4));
            primaryNetText.setText(summary);
            primaryNetText.setPadding(ui.dp(6), 0, 0, 0);
        } else {
            primaryNetDot.setVisibility(GONE);
            primaryNetText.setText(L10n.tr("网络"));
            primaryNetText.setPadding(0, 0, 0, 0);
        }
    }

    private static String formatCompactNetwork(RemoteNetworkStatistics.Snapshot snap) {
        if (snap == null || (snap.report == null && snap.fps <= 0 && !Double.isFinite(snap.rtt))) {
            return L10n.tr("网络待同步");
        }
        String rttStr = Double.isFinite(snap.rtt) && snap.rtt >= 0
                ? (snap.rtt < 1 ? "<1ms" : String.format(Locale.ROOT, "%.0fms", snap.rtt)) : "--ms";
        String fpsStr = snap.fps + "fps";
        String rateStr = "";
        if (snap.report != null && snap.report.traffic[3] != null && snap.report.traffic[3].inbound >= 0) {
            long bps = snap.report.traffic[3].inbound;
            rateStr = bps >= 1_000_000 ? String.format(Locale.ROOT, "%.1fM", bps / 1_000_000.0)
                    : bps >= 1000 ? String.format(Locale.ROOT, "%.0fK", bps / 1000.0)
                    : bps + "b";
        }
        String modeStr = snap.report == null ? "" : snap.report.mode == 0 ? "P2P" : snap.report.mode == 1 ? "TURN" : "";
        StringBuilder sb = new StringBuilder();
        sb.append(rttStr).append(" · ").append(fpsStr);
        if (!rateStr.isEmpty()) sb.append(" · ").append(rateStr);
        if (!modeStr.isEmpty()) sb.append(" · ").append(modeStr);
        return sb.toString();
    }

    private static int networkHealthColor(RemoteNetworkStatistics.Snapshot snap) {
        if (snap == null || snap.report == null) return NET_WARN;
        double loss = snap.report.traffic[3] != null ? snap.report.traffic[3].loss : 0;
        double rtt = Double.isFinite(snap.rtt) ? snap.rtt : 0;
        if (rtt > 180 || (Double.isFinite(loss) && loss > 0.05)) return NET_BAD;
        if (rtt > 80 || (Double.isFinite(loss) && loss > 0.02) || snap.report.mode == 1) return NET_WARN;
        return NET_GOOD;
    }

    private void buildNetworkPage(LinearLayout body) {
        endpointsExpanded = preferences.getBoolean("showEndpoints", false);
        trafficCells = new TextView[4][3];
        trafficRows = new LinearLayout[4];
        String[] names = {L10n.tr("视频"), L10n.tr("音频"), L10n.tr("数据"), L10n.tr("合计")};
        LinearLayout heading = trafficRow(body, "", new TextView[3], false);
        ((TextView) heading.getChildAt(1)).setText(L10n.tr("接收"));
        ((TextView) heading.getChildAt(2)).setText(L10n.tr("发送"));
        ((TextView) heading.getChildAt(3)).setText(L10n.tr("丢包率"));
        for (int i = 0; i < heading.getChildCount(); i++) ((TextView) heading.getChildAt(i)).setTextColor(TEXT_SECONDARY);
        for (int i = 0; i < 4; i++) trafficRows[i] = trafficRow(body, names[i], trafficCells[i], i == 3);

        View divider = new View(getContext());
        divider.setBackgroundColor(GLASS_DIVIDER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, ui.dp(1));
        dlp.topMargin = ui.dp(8);
        dlp.bottomMargin = ui.dp(8);
        body.addView(divider, dlp);

        String[] titles = {
            "目标 / 解码 / 显示", L10n.tr("分辨率"), L10n.tr("画面延时"), L10n.tr("连接延时（RTT）"),
            L10n.tr("连接方式"), L10n.tr("本端地址"), L10n.tr("对端地址"),
            L10n.tr("媒体加密"), L10n.tr("被控端编码器"), L10n.tr("控制端解码器"), "首帧耗时"
        };
        networkDetails = new TextView[titles.length];
        for (int i = 0; i < titles.length; i++) {
            LinearLayout row = ui.row();
            boolean longValue = i >= LOCAL_ENDPOINT && i != ENCRYPTION;
            TextView title = glassText(titles[i], 12, false, TEXT_SECONDARY);
            row.addView(title, longValue ? new LinearLayout.LayoutParams(-2, -2) : new LinearLayout.LayoutParams(0, -2, 1));
            if (i == ENCRYPTION) {
                encryptionLock = ui.icon("lock", NET_GOOD);
                encryptionOpen = ui.icon("unlock", TEXT_SECONDARY);
                for (View icon : new View[]{encryptionLock, encryptionOpen}) {
                    LinearLayout.LayoutParams p = ui.size(13, 13);
                    p.rightMargin = ui.dp(4);
                    row.addView(icon, p);
                }
            }
            TextView value = glassText("—", 12, true, TEXT_PRIMARY);
            value.setFontFeatureSettings("tnum");
            if (longValue) {
                value.setGravity(Gravity.END);
                value.setSingleLine();
                value.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
                value.setMarqueeRepeatLimit(-1);
                value.setSelected(true);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
                p.leftMargin = ui.dp(8);
                row.addView(value, p);
            } else {
                row.addView(value);
            }
            if (i == CONNECTION_MODE) {
                row.setOnClickListener(v -> {
                    endpointsExpanded = !endpointsExpanded;
                    preferences.edit().putBoolean("showEndpoints", endpointsExpanded).apply();
                    renderNetwork();
                    requestLayout();
                });
            }
            networkDetails[i] = value;
            LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) layout.topMargin = ui.dp(6);
            body.addView(row, layout);
        }
        addActionRow(body, "复制诊断摘要", () -> {
            if (gameSession == null) return;
            android.content.ClipboardManager manager = getContext().getSystemService(android.content.ClipboardManager.class);
            manager.setPrimaryClip(android.content.ClipData.newPlainText("NexView",
                    gameSession.diagnosticSummary() + " · 目标 " + settings.applied.frameRate + " FPS"));
            android.widget.Toast.makeText(getContext(), "已复制诊断摘要", android.widget.Toast.LENGTH_SHORT).show();
        });
        renderNetwork();
    }

    private LinearLayout trafficRow(LinearLayout body, String title, TextView[] cells, boolean total) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        body.addView(row);
        if (total) row.setBackground(ui.background(0x553494FF, 6));
        TextView label = glassText(title, 11, total, TEXT_PRIMARY);
        row.addView(label, ui.size(28, -2));
        for (int i = 0; i < 3; i++) {
            TextView cell = glassText("—", 11, total, TEXT_PRIMARY);
            cell.setGravity(Gravity.END);
            cell.setSingleLine();
            cell.setFontFeatureSettings("tnum");
            cell.setAutoSizeTextTypeUniformWithConfiguration(8 + MobileUi.FONT_INCREASE_SP, 11 + MobileUi.FONT_INCREASE_SP, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            LinearLayout.LayoutParams p = i == 2 ? ui.size(46, 16) : new LinearLayout.LayoutParams(0, ui.dp(16), 1);
            p.leftMargin = ui.dp(4);
            row.addView(cell, p);
            cells[i] = cell;
        }
        return row;
    }

    private void renderNetwork() {
        if (trafficCells == null) return;
        String[] names = {L10n.tr("视频"), L10n.tr("音频"), L10n.tr("数据"), L10n.tr("合计")};
        for (int i = 0; i < 4; i++) {
            RemoteNetworkStatistics.Traffic traffic = network.report == null ? null : network.report.traffic[i];
            String in = RemoteNetworkStatistics.bitrate(traffic == null ? -1 : traffic.inbound);
            String out = RemoteNetworkStatistics.bitrate(traffic == null ? -1 : traffic.outbound);
            String loss = RemoteNetworkStatistics.loss(traffic == null ? Double.NaN : traffic.loss);
            trafficCells[i][0].setText(in);
            trafficCells[i][1].setText(out);
            trafficCells[i][2].setText(loss);
            trafficRows[i].setContentDescription(L10n.format("{0}，接收 {1}，发送 {2}，丢包率 {3}", names[i], in, out, loss));
        }
        boolean direct = network.report != null && network.report.mode == 0
                && !network.report.localEndpoint.isEmpty() && !network.report.remoteEndpoint.isEmpty();
        View modeRow = (View) networkDetails[CONNECTION_MODE].getParent();
        modeRow.setClickable(direct);
        modeRow.setFocusable(direct);
        String mode = network.mode();
        if (direct) mode += endpointsExpanded ? " v" : " >";
        String[] values = {
            settings.applied.frameRate + " / " + network.decodeRate() + " / " + network.fps, network.resolution(),
            RemoteNetworkStatistics.latency(network.latency),
            RemoteNetworkStatistics.latency(network.rtt),
            mode, direct ? network.report.localEndpoint : "",
            direct ? network.report.remoteEndpoint : "",
            network.report == null ? "—" : network.report.srtp ? L10n.tr("SRTP 已启用") : L10n.tr("未启用"),
            network.remoteEncoder.isEmpty() ? "—" : network.remoteEncoder,
            network.localDecoder.isEmpty() ? "—" : network.localDecoder,
            gameSession == null ? "—" : gameSession.diagnostics.firstFrameTime()
        };
        for (int i = LOCAL_ENDPOINT; i <= REMOTE_ENDPOINT; i++) {
            ((View) networkDetails[i].getParent()).setVisibility(direct && endpointsExpanded ? VISIBLE : GONE);
        }
        for (int i = 0; i < values.length; i++) {
            if (!android.text.TextUtils.equals(networkDetails[i].getText(), values[i])) {
                networkDetails[i].setText(values[i]);
            }
        }
        networkDetails[CONNECTION_MODE].setTextColor(direct ? 0xFF82D2FF : TEXT_PRIMARY);
        networkDetails[ENCRYPTION].setTextColor(network.report != null && network.report.srtp ? NET_GOOD : TEXT_SECONDARY);
        encryptionLock.setVisibility(network.report != null && network.report.srtp ? VISIBLE : GONE);
        encryptionOpen.setVisibility(network.report != null && !network.report.srtp ? VISIBLE : GONE);
    }

    /** Translucent frame-rate and adaptation preference controls. */
    private final class GlassSegmentRow {
        final int field;
        final int[] values;
        final LinearLayout group;
        final TextView[] buttons;

        GlassSegmentRow(LinearLayout body, int field, String title, String[] labels, int[] values) {
            this.field = field;
            this.values = values;
            this.buttons = new TextView[labels.length];
            body.addView(glassText(title, 12, true, TEXT_SECONDARY));
            ui.gap(body, 4);
            group = ui.row();
            group.setBackground(glassItemDrawable(false));
            group.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                TextView btn = glassText(labels[i], 12, false, TEXT_PRIMARY);
                btn.setGravity(Gravity.CENTER);
                btn.setSingleLine();
                btn.setAutoSizeTextTypeUniformWithConfiguration(9 + MobileUi.FONT_INCREASE_SP, 12 + MobileUi.FONT_INCREASE_SP, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                btn.setContentDescription(title + "，" + labels[i]);
                btn.setClickable(true);
                btn.setFocusable(true);
                btn.setOnClickListener(v -> {
                    if (settings.supported && !settings.pending) actions.videoSettings(field, values[idx]);
                });
                buttons[i] = btn;
                group.addView(btn, new LinearLayout.LayoutParams(0, ui.dp(28), 1));
            }
            body.addView(group, new LinearLayout.LayoutParams(-1, ui.dp(32)));
        }

        int selectionIndex() {
            int selected = field == 1 ? settings.selection.frameRate : settings.selection.preference;
            for (int i = 0; i < values.length; i++) if (values[i] == selected) return i;
            return 0;
        }

        void render() {
            int selected = selectionIndex();
            group.setAlpha(settings.supported ? 1f : 0.45f);
            for (int i = 0; i < buttons.length; i++) {
                boolean active = i == selected;
                buttons[i].setEnabled(settings.supported && !settings.pending);
                buttons[i].setBackground(active ? ui.background(GLASS_ACTIVE_BLUE, 8) : null);
                buttons[i].setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
                if (field == 1) {
                    buttons[i].setVisibility(values[i] <= 60 || settings.highFrameRate ? VISIBLE : GONE);
                }
            }
        }
    }

    /** Custom translucent pill switch so rendering stays uniform across all tablet ROMs. */
    private static final class GlassSwitch extends View implements Checkable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float strokeWidth;
        private final java.util.function.Consumer<Boolean> listener;
        private boolean checked;

        GlassSwitch(Context context, MobileUi ui, String description, boolean initial,
                    java.util.function.Consumer<Boolean> listener) {
            super(context);
            this.checked = initial;
            this.listener = listener;
            this.strokeWidth = ui.dp(1);
            setClickable(true);
            setFocusable(true);
            setContentDescription(description);
            setOnClickListener(v -> toggle());
            setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName("android.widget.Switch");
                    info.setCheckable(true);
                    info.setChecked(checked);
                }
            });
        }

        @Override public void setChecked(boolean value) {
            if (checked == value) return;
            checked = value;
            invalidate();
        }

        @Override public boolean isChecked() { return checked; }

        @Override public void toggle() {
            if (!isEnabled()) return;
            checked = !checked;
            invalidate();
            if (listener != null) listener.accept(checked);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            rect.set(strokeWidth / 2f, strokeWidth / 2f, w - strokeWidth / 2f, h - strokeWidth / 2f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(checked ? 0xEB3494FF : 0x6E0C121C);
            canvas.drawRoundRect(rect, r, r, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setColor(checked ? 0xE686C8FF : 0x88FFFFFF);
            canvas.drawRoundRect(rect, r, r, paint);

            float knobRadius = h * 0.36f;
            float cx = checked ? w - r : r;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFAFFFFFF);
            canvas.drawCircle(cx, r, knobRadius, paint);
        }
    }

    boolean closeKeyboard() {
        boolean closed = keyboard.close();
        updatePrimaryTabStyles();
        return closed;
    }

    boolean isSystemImeOpen() { return keyboard.isSystemImeActive(); }

    void setImePolicyListener(java.util.function.Consumer<Boolean> listener) { keyboard.imePolicyChanged = listener; }

    void resetKeyboardContext() { keyboard.resetContext(); }

    void keyboardInsets(int height, boolean visible, int navigation) {
        bottomNavInset = Math.max(0, navigation);
        keyboard.updateInsets(height, visible, navigation);
        requestLayout();
    }

    private void openKeyboard(boolean computer) {
        closeMenu();
        keyboard.bringToFront();
        keyboard.open(computer);
        updatePrimaryTabStyles();
    }

    void constrainPanels() {
        cancelMouseInput();
        requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);

        LayoutParams videoParams = (LayoutParams) videoArea.getLayoutParams();
        LayoutParams keyParams = (LayoutParams) keyboard.getLayoutParams();
        int keyboardReserve = 0;
        if (keyboard.isOpen()) {
            int available = Math.max(0, height - ui.dp(52) - keyboard.bottomInset());
            keyParams.height = Math.min(keyboard.preferredHeight(), available);
            int dockMargin = keyboard.isComputer() ? ui.dp(12) : 0;
            keyParams.leftMargin = keyParams.rightMargin = dockMargin;
            keyParams.bottomMargin = Math.max(keyboard.bottomInset(), dockMargin + bottomNavInset);
            keyboardReserve = Math.min(height, keyParams.height + keyParams.bottomMargin);
            videoParams.bottomMargin = keyboard.isComputer() ? 0 : keyboardReserve;
        } else {
            videoParams.bottomMargin = 0;
        }

        // Safe margins keep floating bars clear of bottom swipe-home and left swipe-back gestures.
        int safeSide = ui.dp(18);
        int safeBottom = Math.max(ui.dp(18), bottomNavInset + ui.dp(10)) + keyboardReserve;

        LayoutParams collapsedParams = (LayoutParams) collapsedBar.getLayoutParams();
        collapsedParams.leftMargin = safeSide;
        collapsedParams.rightMargin = safeSide;
        collapsedParams.topMargin = ui.dp(6);
        videoParams.topMargin = ui.dp(56);
        videoParams.rightMargin = 0;

        LayoutParams primaryParams = (LayoutParams) primaryScroll.getLayoutParams();
        primaryParams.leftMargin = safeSide;
        primaryParams.rightMargin = safeSide;
        primaryParams.topMargin = collapsedParams.topMargin;

        LayoutParams mouseParams = (LayoutParams) mouseDock.getLayoutParams();
        mouseParams.rightMargin = safeSide;
        mouseParams.bottomMargin = safeBottom;

        if (menu != null) {
            int preferredWidth = ui.dp("network".equals(menuPage) ? 308 : 276);
            int panelWidth = Math.min(preferredWidth, Math.max(ui.dp(200), width - safeSide * 2));
            LayoutParams menuParams = (LayoutParams) menu.getLayoutParams();
            menuParams.width = panelWidth;
            boolean sidePanel = width >= ui.dp(680);
            menuParams.gravity = Gravity.TOP | Gravity.RIGHT;
            menuParams.leftMargin = 0;
            menuParams.rightMargin = safeSide;
            menuParams.topMargin = videoParams.topMargin;

            LinearLayout.LayoutParams scrollParams = (LinearLayout.LayoutParams) menuScroll.getLayoutParams();
            scrollParams.height = LayoutParams.WRAP_CONTENT;
            scrollParams.weight = 0;
            menu.measure(MeasureSpec.makeMeasureSpec(panelWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int maxPanelHeight = Math.max(0, Math.min(ui.dp(370),
                    height - menuParams.topMargin - keyboardReserve - ui.dp(18)));
            menuParams.height = Math.min(menu.getMeasuredHeight(), maxPanelHeight);
            if (sidePanel) {
                videoParams.rightMargin = panelWidth + safeSide + ui.dp(8);
                mouseParams.rightMargin += videoParams.rightMargin;
            } else {
                menuParams.height = Math.min(menuParams.height, Math.max(0, (height - videoParams.topMargin - keyboardReserve) / 2));
                menuParams.topMargin = height - keyboardReserve - menuParams.height - ui.dp(6);
                videoParams.bottomMargin = height - menuParams.topMargin + ui.dp(6);
                mouseParams.bottomMargin = videoParams.bottomMargin + safeSide;
            }
            scrollParams.height = 0;
            scrollParams.weight = 1;
            menu.forceLayout();
            menuScroll.forceLayout();
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (primaryExpanded) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                restartMenuTimer();
            } else {
                removeCallbacks(menuIdle);
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override public boolean dispatchHoverEvent(MotionEvent event) {
        if (primaryExpanded && event.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE
                && (overOverlay(event, menu) || overOverlay(event, primaryScroll))) {
            restartMenuTimer();
        }
        return super.dispatchHoverEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return (gameVideo != null && gameVideo.dispatchActiveMouseButton(event))
                || super.dispatchGenericMotionEvent(event);
    }

    private boolean overOverlay(MotionEvent event, View view) {
        if (view == null || view.getVisibility() != VISIBLE) return false;
        view.getLocationOnScreen(overlayLocation);
        float x = event.getRawX() - overlayLocation[0];
        float y = event.getRawY() - overlayLocation[1];
        return x >= 0 && y >= 0 && x < view.getWidth() && y < view.getHeight();
    }

    private final int[] overlayLocation = new int[2];

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (android.os.Build.VERSION.SDK_INT < 30) {
            getViewTreeObserver().addOnGlobalLayoutListener(legacyKeyboardLayout);
        }
    }

    @Override protected void onDetachedFromWindow() {
        saveMenuPosition();
        getViewTreeObserver().removeOnGlobalLayoutListener(legacyKeyboardLayout);
        removeCallbacks(menuIdle);
        cancelMouseInput();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        post(this::constrainPanels);
    }
}
