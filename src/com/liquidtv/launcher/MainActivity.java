package com.liquidtv.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.liquidtv.launcher.model.AppItem;
import com.liquidtv.launcher.model.LiquidTheme;
import com.liquidtv.launcher.service.PhoneRemoteServer;
import com.liquidtv.launcher.service.UsageStatsWatcher;
import com.liquidtv.launcher.ui.AppTileView;
import com.liquidtv.launcher.ui.Icons;
import com.liquidtv.launcher.ui.LiquidBackdropView;
import com.liquidtv.launcher.ui.LiquidGlassDrawable;
import com.liquidtv.launcher.util.AppLoader;
import com.liquidtv.launcher.util.ColorUtil;
import com.liquidtv.launcher.util.Prefs;
import com.liquidtv.launcher.util.SystemInfo;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements AppTileView.Listener, PhoneRemoteServer.RemoteBridge {
    private static final String TAB_HOME = "home";
    private static final String TAB_APPS = "apps";
    private static final String TAB_FAVS = "favs";

    private Prefs prefs;
    private LiquidTheme currentTheme;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService loaderPool = Executors.newSingleThreadExecutor();

    private PhoneRemoteServer remoteServer;
    private UsageStatsWatcher usageWatcher;

    private List<AppItem> allApps = new ArrayList<>();
    private AppItem focusedApp;
    private String currentTab = TAB_HOME;

    // Root views
    private FrameLayout root;
    private LiquidBackdropView backdrop;
    private ScrollView mainScroll;
    private LinearLayout contentStack;

    // Top bar views
    private TextView tabHomeBtn;
    private TextView tabAppsBtn;
    private TextView tabFavsBtn;
    private TextView netLabel;
    private TextView remotePillText;
    private TextView clockView;
    private TextView dateView;

    // Hero Top Shelf
    private FrameLayout heroCard;
    private ImageView heroBgImage;
    private View heroTintOverlay;
    private ImageView heroAppIcon;
    private TextView heroBadge;
    private TextView heroTitle;
    private TextView heroSubtitle;
    private TextView heroOpenBtn;
    private TextView heroPinBtn;
    private TextView heroInfoBtn;

    // Dock & grid
    private FrameLayout dockShell;
    private LinearLayout dockRow;
    private TextView gridHeader;
    private GridLayout appGrid;

    // Overlays
    private FrameLayout controlCenterOverlay;
    private LinearLayout controlCenterPanel;
    private FrameLayout contextOverlay;
    private LinearLayout contextPanel;
    private FrameLayout hiddenOverlay;
    private LinearLayout hiddenPanel;

    private View firstDockFocusTarget;
    private boolean pkgReceiverRegistered = false;

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            updateClockAndStatus();
            ui.postDelayed(this, 15000L);
        }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (remoteServer != null) remoteServer.clearIconCache();
            reloadAppsAsync();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        prefs = new Prefs(this);
        currentTheme = LiquidTheme.byId(prefs.getThemeId());
        usageWatcher = new UsageStatsWatcher(this, prefs);

        buildUi();
        setContentView(root);

        remoteServer = new PhoneRemoteServer(this, prefs, this);
        remoteServer.start();

        registerPkgReceiver();
        updateClockAndStatus();
        reloadAppsAsync();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeAllOverlays();
        if (!TAB_HOME.equals(currentTab)) {
            switchTab(TAB_HOME);
        }
        focusPrimaryTile();
    }

    @Override
    protected void onResume() {
        super.onResume();
        backdrop.start();
        ui.removeCallbacks(clockTick);
        ui.post(clockTick);
        if (prefs.isHomeWatchEnabled()) {
            usageWatcher.start();
        }
        if (remoteServer != null) remoteServer.start();
    }

    @Override
    protected void onPause() {
        backdrop.stop();
        ui.removeCallbacks(clockTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (usageWatcher != null) usageWatcher.stop();
        if (remoteServer != null) remoteServer.stop();
        loaderPool.shutdownNow();
        if (pkgReceiverRegistered) {
            try {
                unregisterReceiver(pkgReceiver);
            } catch (Throwable ignored) {}
            pkgReceiverRegistered = false;
        }
        super.onDestroy();
    }

    private void registerPkgReceiver() {
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_PACKAGE_ADDED);
            f.addAction(Intent.ACTION_PACKAGE_REMOVED);
            f.addAction(Intent.ACTION_PACKAGE_REPLACED);
            f.addDataScheme("package");
            registerReceiver(pkgReceiver, f);
            pkgReceiverRegistered = true;
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ UI Construction

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(currentTheme.baseBottom);
        root.setClipChildren(false);

        backdrop = new LiquidBackdropView(this);
        backdrop.setTheme(currentTheme);
        backdrop.setGlowLevel(prefs.getGlowLevel());
        root.addView(backdrop, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        mainColumn.setClipChildren(false);
        root.addView(mainColumn, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Floating Liquid Glass Top Nav Bar
        mainColumn.addView(buildTopBar(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Scrollable Body
        mainScroll = new ScrollView(this);
        mainScroll.setVerticalScrollBarEnabled(false);
        mainScroll.setFillViewport(false);
        mainScroll.setClipChildren(false);
        mainScroll.setClipToPadding(false);
        mainScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        contentStack = new LinearLayout(this);
        contentStack.setOrientation(LinearLayout.VERTICAL);
        contentStack.setPadding(dp(44), dp(8), dp(44), dp(48));
        contentStack.setClipChildren(false);
        contentStack.setClipToPadding(false);
        mainScroll.addView(contentStack, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mainColumn.addView(mainScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Build Hero, Dock, Grid sections
        buildHeroCard();
        contentStack.addView(heroCard);

        buildDock();
        contentStack.addView(dockShell);

        gridHeader = new TextView(this);
        gridHeader.setText("All Apps");
        gridHeader.setTextColor(0xD8FFFFFF);
        gridHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        gridHeader.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ghLp.topMargin = dp(20);
        ghLp.bottomMargin = dp(10);
        ghLp.leftMargin = dp(6);
        contentStack.addView(gridHeader, ghLp);

        appGrid = new GridLayout(this);
        appGrid.setColumnCount(computeGridColumns());
        appGrid.setClipChildren(false);
        appGrid.setClipToPadding(false);
        contentStack.addView(appGrid, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Overlays
        buildControlCenterOverlay();
        buildContextOverlay();
        buildHiddenOverlay();
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(44), dp(20), dp(44), dp(12));
        bar.setClipChildren(false);

        // Brand badge
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] { 0xFF38BDF8, 0xFF818CF8, 0xFFEC4899 }
        );
        dotBg.setShape(GradientDrawable.OVAL);
        dot.setBackground(dotBg);
        brand.addView(dot, new LinearLayout.LayoutParams(dp(12), dp(12)));

        TextView brandTxt = new TextView(this);
        brandTxt.setText("LiquidTV");
        brandTxt.setTextColor(0xFFFFFFFF);
        brandTxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        brandTxt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        brandTxt.setLetterSpacing(-0.02f);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = dp(9);
        brand.addView(brandTxt, bLp);
        bar.addView(brand);

        // Segmented Liquid Glass Tab Pill
        LinearLayout tabGroup = new LinearLayout(this);
        tabGroup.setOrientation(LinearLayout.HORIZONTAL);
        tabGroup.setGravity(Gravity.CENTER_VERTICAL);
        tabGroup.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabGroup.setBackground(LiquidGlassDrawable.pill(dp(99), false, currentTheme.orb1));
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tgLp.leftMargin = dp(26);
        bar.addView(tabGroup, tgLp);

        tabHomeBtn = makeTabPill("Home", TAB_HOME);
        tabAppsBtn = makeTabPill("Apps", TAB_APPS);
        tabFavsBtn = makeTabPill("Favorites", TAB_FAVS);
        tabGroup.addView(tabHomeBtn);
        tabGroup.addView(tabAppsBtn);
        tabGroup.addView(tabFavsBtn);
        refreshTabStyles();

        // Spacer
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Status + Phone Remote + Clock cluster
        LinearLayout rightGroup = new LinearLayout(this);
        rightGroup.setOrientation(LinearLayout.HORIZONTAL);
        rightGroup.setGravity(Gravity.CENTER_VERTICAL);

        // Phone Remote quick pill
        LinearLayout remotePill = makeGlassIconPill(Icons.PHONE, "Remote", () -> showControlCenter());
        remotePillText = (TextView) remotePill.getChildAt(1);
        LinearLayout.LayoutParams rpLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rpLp.rightMargin = dp(10);
        rightGroup.addView(remotePill, rpLp);

        // Network + Clock Glass Pill
        LinearLayout statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dp(13), dp(6), dp(14), dp(6));
        statusPill.setBackground(LiquidGlassDrawable.pill(dp(99), false, currentTheme.orb1));

        ImageView wifiIcon = new ImageView(this);
        wifiIcon.setImageDrawable(Icons.make(Icons.WIFI, 0xD8FFFFFF));
        statusPill.addView(wifiIcon, new LinearLayout.LayoutParams(dp(16), dp(16)));

        netLabel = new TextView(this);
        netLabel.setText("Wi-Fi");
        netLabel.setTextColor(0xD8FFFFFF);
        netLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams nlLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlLp.leftMargin = dp(6);
        nlLp.rightMargin = dp(12);
        statusPill.addView(netLabel, nlLp);

        View sep = new View(this);
        sep.setBackgroundColor(0x38FFFFFF);
        statusPill.addView(sep, new LinearLayout.LayoutParams(dp(1), dp(16)));

        LinearLayout clockCol = new LinearLayout(this);
        clockCol.setOrientation(LinearLayout.VERTICAL);
        clockCol.setGravity(Gravity.END);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.leftMargin = dp(12);

        clockView = new TextView(this);
        clockView.setTextColor(0xFFFFFFFF);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        clockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clockCol.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor(0xA8FFFFFF);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        clockCol.addView(dateView);

        statusPill.addView(clockCol, ccLp);
        rightGroup.addView(statusPill);

        // Control Center round glass icon button
        View ccBtn = makeRoundIconButton(Icons.CONTROL_CENTER, () -> showControlCenter());
        LinearLayout.LayoutParams ccbLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        ccbLp.leftMargin = dp(10);
        rightGroup.addView(ccBtn, ccbLp);

        // Settings round glass icon button
        View setBtn = makeRoundIconButton(Icons.SETTINGS, () -> openSystemSettings("main"));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        sbLp.leftMargin = dp(8);
        rightGroup.addView(setBtn, sbLp);

        bar.addView(rightGroup);
        return bar;
    }

    private TextView makeTabPill(String title, final String tabId) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(dp(16), dp(6), dp(16), dp(6));
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setOnClickListener(v -> switchTab(tabId));
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(140L).start();
            if (hasFocus) {
                v.setBackground(LiquidGlassDrawable.pill(dp(99), true, currentTheme.orb1));
                ((TextView) v).setTextColor(0xFFFFFFFF);
            } else {
                refreshTabStyles();
            }
        });
        return tv;
    }

    private void refreshTabStyles() {
        applyTabStyle(tabHomeBtn, TAB_HOME.equals(currentTab));
        applyTabStyle(tabAppsBtn, TAB_APPS.equals(currentTab));
        applyTabStyle(tabFavsBtn, TAB_FAVS.equals(currentTab));
    }

    private void applyTabStyle(TextView tv, boolean active) {
        if (tv == null) return;
        if (active) {
            tv.setBackground(LiquidGlassDrawable.pill(dp(99), true, currentTheme.orb1));
            tv.setTextColor(0xFFFFFFFF);
        } else {
            tv.setBackground(null);
            tv.setTextColor(0xB8FFFFFF);
        }
    }

    private LinearLayout makeGlassIconPill(int iconType, String label, Runnable onClick) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), dp(8), dp(13), dp(8));
        pill.setBackground(LiquidGlassDrawable.pill(dp(99), false, currentTheme.orb1));
        pill.setFocusable(true);
        pill.setClickable(true);

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(Icons.make(iconType, 0xEEFFFFFF));
        pill.addView(iv, new LinearLayout.LayoutParams(dp(15), dp(15)));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(0xEEFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        pill.addView(tv, lp);

        pill.setOnClickListener(v -> onClick.run());
        pill.setOnFocusChangeListener((v, f) -> {
            v.animate().scaleX(f ? 1.09f : 1f).scaleY(f ? 1.09f : 1f).setDuration(140L).start();
            v.setBackground(LiquidGlassDrawable.pill(dp(99), f, currentTheme.orb1));
        });
        return pill;
    }

    private View makeRoundIconButton(int iconType, Runnable onClick) {
        FrameLayout btn = new FrameLayout(this);
        btn.setBackground(LiquidGlassDrawable.pill(dp(99), false, currentTheme.orb1));
        btn.setFocusable(true);
        btn.setClickable(true);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(Icons.make(iconType, 0xEEFFFFFF));
        btn.addView(iv, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        btn.setOnClickListener(v -> onClick.run());
        btn.setOnFocusChangeListener((v, f) -> {
            v.animate().scaleX(f ? 1.12f : 1f).scaleY(f ? 1.12f : 1f).setDuration(150L)
                .setInterpolator(new OvershootInterpolator(1.2f)).start();
            v.setBackground(LiquidGlassDrawable.pill(dp(99), f, currentTheme.orb1));
        });
        return btn;
    }

    private void buildHeroCard() {
        heroCard = new FrameLayout(this);
        float radius = dp(26);
        heroCard.setBackground(new LiquidGlassDrawable(radius, 0x36FFFFFF, 0x160C1220, 0xAAFFFFFF, 0x48FFFFFF, dp(1.5f)));
        heroCard.setClipToOutline(true);
        heroCard.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(192));
        hLp.topMargin = dp(4);
        heroCard.setLayoutParams(hLp);

        heroBgImage = new ImageView(this);
        heroBgImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroBgImage.setAlpha(0.32f);
        heroCard.addView(heroBgImage, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        heroTintOverlay = new View(this);
        heroCard.addView(heroTintOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Glass rim drawn on top so banner tint stays inside the bezel
        View rimOverlay = new View(this);
        LiquidGlassDrawable rim = new LiquidGlassDrawable(radius, 0x00000000, 0x00000000, 0xB0FFFFFF, 0x44FFFFFF, dp(1.4f));
        rim.setInnerSheen(true);
        rimOverlay.setBackground(rim);
        heroCard.addView(rimOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        inner.setPadding(dp(28), dp(20), dp(28), dp(20));
        heroCard.addView(inner, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Left app icon medallion
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(new LiquidGlassDrawable(dp(22), 0x38FFFFFF, 0x16FFFFFF, 0xB0FFFFFF, 0x40FFFFFF, dp(1.3f)));
        heroAppIcon = new ImageView(this);
        heroAppIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconBox.addView(heroAppIcon, new FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER));
        inner.addView(iconBox, new LinearLayout.LayoutParams(dp(106), dp(106)));

        // Right metadata & actions
        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mLp.leftMargin = dp(24);
        inner.addView(meta, mLp);

        heroBadge = new TextView(this);
        heroBadge.setText("LIQUID GLASS HOME");
        heroBadge.setTextColor(0xD8E0F2FE);
        heroBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        heroBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heroBadge.setLetterSpacing(0.10f);
        meta.addView(heroBadge);

        heroTitle = new TextView(this);
        heroTitle.setText("LiquidTV");
        heroTitle.setTextColor(0xFFFFFFFF);
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        heroTitle.setTypeface(Typeface.create("sans-serif-light", Typeface.BOLD));
        heroTitle.setSingleLine(true);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTitle.setShadowLayer(dp(10), 0f, dp(2), 0x80000000);
        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        htLp.topMargin = dp(3);
        meta.addView(heroTitle, htLp);

        heroSubtitle = new TextView(this);
        heroSubtitle.setText("Use your Fire TV remote or scan the Phone Remote link in Control Center");
        heroSubtitle.setTextColor(0xC2FFFFFF);
        heroSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        heroSubtitle.setSingleLine(true);
        heroSubtitle.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(heroSubtitle);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(14);
        meta.addView(actionRow, arLp);

        heroOpenBtn = makeHeroAction("Open", true, () -> {
            if (focusedApp != null) launchApp(focusedApp.packageName);
        });
        heroPinBtn = makeHeroAction("Pin to Dock", false, () -> {
            if (focusedApp != null) togglePin(focusedApp);
        });
        heroInfoBtn = makeHeroAction("App Info", false, () -> {
            if (focusedApp != null) openAppInfo(focusedApp.packageName);
        });

        actionRow.addView(heroOpenBtn);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p2.leftMargin = dp(10);
        actionRow.addView(heroPinBtn, p2);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p3.leftMargin = dp(10);
        actionRow.addView(heroInfoBtn, p3);
    }

    private TextView makeHeroAction(String text, boolean primary, Runnable onClick) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setPadding(dp(18), dp(8), dp(18), dp(8));
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setTextColor(primary ? 0xFF0A0F1A : 0xEEFFFFFF);
        btn.setBackground(primary
            ? new LiquidGlassDrawable(dp(99), 0xF5FFFFFF, 0xDCEAF6FF, 0xFFFFFFFF, 0xCCFFFFFF, dp(1f))
            : LiquidGlassDrawable.pill(dp(99), false, currentTheme.orb1));
        btn.setOnClickListener(v -> onClick.run());
        btn.setOnFocusChangeListener((v, f) -> {
            v.animate().scaleX(f ? 1.09f : 1f).scaleY(f ? 1.09f : 1f).setDuration(150L)
                .setInterpolator(new OvershootInterpolator(1.3f)).start();
            if (primary) {
                v.setBackground(new LiquidGlassDrawable(dp(99),
                    f ? 0xFFFFFFFF : 0xEAFFFFFF,
                    f ? 0xFFEAF5FF : 0xCCE8F4FF,
                    0xFFFFFFFF, 0xFFFFFFFF, dp(1.5f)));
            } else {
                v.setBackground(LiquidGlassDrawable.pill(dp(99), f, currentTheme.orb1));
            }
        });
        return btn;
    }

    private void buildDock() {
        dockShell = new FrameLayout(this);
        dockShell.setBackground(LiquidGlassDrawable.dock(dp(26)));
        dockShell.setClipChildren(false);
        dockShell.setClipToPadding(false);
        dockShell.setPadding(dp(18), dp(16), dp(18), dp(12));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(18);
        dlp.gravity = Gravity.CENTER_HORIZONTAL;
        dockShell.setLayoutParams(dlp);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipChildren(false);
        hsv.setClipToPadding(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);

        dockRow = new LinearLayout(this);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dockRow.setClipChildren(false);
        dockRow.setClipToPadding(false);
        hsv.addView(dockRow);
        dockShell.addView(hsv);
    }

    // ------------------------------------------------------------------ Data & Rendering

    private void reloadAppsAsync() {
        loaderPool.execute(() -> {
            List<AppItem> loaded = AppLoader.loadAll(MainActivity.this, prefs);
            ui.post(() -> {
                allApps = loaded;
                renderApps();
            });
        });
    }

    private void renderApps() {
        boolean squircle = "squircle".equals(prefs.getTileStyle());
        List<AppItem> visible = new ArrayList<>();
        List<AppItem> pinned = new ArrayList<>();
        for (AppItem a : allApps) {
            if (!a.isHidden) {
                visible.add(a);
                if (a.isPinned) pinned.add(a);
            }
        }

        // Preserve pinned order from SharedPreferences
        List<String> order = prefs.getPinnedPackages();
        List<AppItem> orderedPinned = new ArrayList<>();
        for (String pkg : order) {
            for (AppItem a : pinned) {
                if (a.packageName.equals(pkg) && !orderedPinned.contains(a)) {
                    orderedPinned.add(a);
                }
            }
        }
        for (AppItem a : pinned) {
            if (!orderedPinned.contains(a)) orderedPinned.add(a);
        }

        boolean showHome = TAB_HOME.equals(currentTab);
        boolean showFavs = TAB_FAVS.equals(currentTab);

        heroCard.setVisibility(showHome ? View.VISIBLE : View.GONE);
        dockShell.setVisibility(showHome && !orderedPinned.isEmpty() ? View.VISIBLE : View.GONE);

        // Render Dock
        dockRow.removeAllViews();
        firstDockFocusTarget = null;
        int dockW = dp(squircle ? 104 : 138);
        int dockH = dp(squircle ? 104 : 82);
        for (int i = 0; i < Math.min(orderedPinned.size(), 7); i++) {
            AppItem item = orderedPinned.get(i);
            AppTileView tile = new AppTileView(this, item, dockW, dockH, true, squircle, this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = dp(14);
            dockRow.addView(tile, lp);
            if (firstDockFocusTarget == null) firstDockFocusTarget = tile;
        }

        // Render Grid
        List<AppItem> gridItems = showFavs ? orderedPinned : visible;
        if (showFavs) {
            gridHeader.setText("Favorites  ·  " + gridItems.size());
        } else if (showHome) {
            gridHeader.setText("All Apps  ·  " + gridItems.size());
        } else {
            gridHeader.setText("App Library  ·  " + gridItems.size());
        }

        appGrid.removeAllViews();
        int cols = computeGridColumns();
        appGrid.setColumnCount(cols);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int usableW = dm.widthPixels - dp(88);
        int gap = dp(16);
        int cardW = squircle ? Math.min(dp(120), (usableW - gap * (cols - 1)) / cols) : (usableW - gap * (cols - 1)) / cols;
        int cardH = squircle ? cardW : Math.round(cardW * 0.58f);

        for (int i = 0; i < gridItems.size(); i++) {
            AppItem item = gridItems.get(i);
            AppTileView tile = new AppTileView(this, item, cardW, cardH, false, squircle, this);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cardW;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.columnSpec = GridLayout.spec(i % cols, 1f);
            lp.rightMargin = (i % cols == cols - 1) ? 0 : gap;
            lp.bottomMargin = dp(18);
            appGrid.addView(tile, lp);
            if (firstDockFocusTarget == null) firstDockFocusTarget = tile;
        }

        if (focusedApp == null && !orderedPinned.isEmpty()) {
            updateHero(orderedPinned.get(0));
        } else if (focusedApp == null && !visible.isEmpty()) {
            updateHero(visible.get(0));
        }

        if (getCurrentFocus() == null) {
            focusPrimaryTile();
        }
    }

    private void updateHero(AppItem item) {
        this.focusedApp = item;
        if (item == null) return;
        backdrop.setFocusAccent(item.accentColor, item.secondaryColor);

        heroTitle.setText(item.label);
        String badge = item.isPinned ? (item.category.toUpperCase(Locale.US) + "  ·  DOCK FAVORITE")
            : item.category.toUpperCase(Locale.US);
        heroBadge.setText(badge);
        heroSubtitle.setText(item.packageName + "  ·  Hold OK or press Menu for options");
        heroPinBtn.setText(item.isPinned ? "Unpin" : "Pin to Dock");

        heroAppIcon.setImageDrawable(item.icon != null ? item.icon : item.banner);
        if (item.banner != null) {
            heroBgImage.setImageDrawable(item.banner);
            heroBgImage.setAlpha(0.38f);
        } else {
            heroBgImage.setImageDrawable(null);
        }

        GradientDrawable scrim = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] {
                ColorUtil.withAlpha(item.accentColor, 0x62),
                ColorUtil.withAlpha(0x090D16, 0xB8),
                ColorUtil.withAlpha(item.secondaryColor, 0x42)
            }
        );
        heroTintOverlay.setBackground(scrim);
    }

    private void focusPrimaryTile() {
        ui.post(() -> {
            if (firstDockFocusTarget != null) {
                firstDockFocusTarget.requestFocus();
                mainScroll.smoothScrollTo(0, 0);
            }
        });
    }

    private void switchTab(String tab) {
        this.currentTab = tab;
        refreshTabStyles();
        renderApps();
        mainScroll.smoothScrollTo(0, 0);
    }

    private int computeGridColumns() {
        int widthDp = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        if ("squircle".equals(prefs.getTileStyle())) {
            return widthDp >= 900 ? 6 : 5;
        }
        return widthDp >= 900 ? 5 : 4;
    }

    // ------------------------------------------------------------------ Tile callbacks

    @Override
    public void onTileFocused(AppItem item, AppTileView view) {
        updateHero(item);
    }

    @Override
    public void onTileClicked(AppItem item) {
        launchApp(item.packageName);
    }

    @Override
    public void onTileLongClicked(AppItem item) {
        showContextMenu(item);
    }

    // ------------------------------------------------------------------ Actions

    @Override
    public void launchApp(String pkg) {
        ui.post(() -> {
            try {
                Intent i = AppLoader.getLaunchIntent(getPackageManager(), pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } else {
                    Toast.makeText(this, "Cannot launch " + pkg, Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(this, "Launch failed: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void togglePin(AppItem item) {
        List<String> pinned = prefs.getPinnedPackages();
        if (item.isPinned) {
            pinned.remove(item.packageName);
            item.isPinned = false;
            Toast.makeText(this, "Removed " + item.label + " from Dock", Toast.LENGTH_SHORT).show();
        } else {
            if (!pinned.contains(item.packageName)) pinned.add(item.packageName);
            item.isPinned = true;
            Toast.makeText(this, "Pinned " + item.label + " to Dock", Toast.LENGTH_SHORT).show();
        }
        prefs.setPinnedPackages(pinned);
        renderApps();
        updateHero(item);
    }

    private void hideApp(AppItem item) {
        Set<String> hidden = new LinkedHashSet<>(prefs.getHiddenPackages());
        hidden.add(item.packageName);
        prefs.setHiddenPackages(hidden);
        item.isHidden = true;
        Toast.makeText(this, "Hidden " + item.label + " (restore in Control Center)", Toast.LENGTH_SHORT).show();
        renderApps();
    }

    private void openAppInfo(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void uninstallApp(String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void openSystemSettings(String target) {
        ui.post(() -> {
            Intent i;
            if ("wifi".equals(target)) i = new Intent(Settings.ACTION_WIFI_SETTINGS);
            else if ("bluetooth".equals(target)) i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            else if ("display".equals(target)) i = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
            else if ("accessibility".equals(target)) i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            else if ("usage".equals(target)) i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            else i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(i);
            } catch (Throwable ignored) {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable ignored2) {}
            }
        });
    }

    private void updateClockAndStatus() {
        Date now = new Date();
        SimpleDateFormat timeFmt = new SimpleDateFormat(prefs.isClock24h() ? "HH:mm" : "h:mm a", Locale.US);
        SimpleDateFormat dateFmt = new SimpleDateFormat("EEE, MMM d", Locale.US);
        clockView.setText(timeFmt.format(now));
        dateView.setText(dateFmt.format(now));
        netLabel.setText(SystemInfo.getNetworkLabel(this));

        String ip = SystemInfo.getLocalIp();
        remotePillText.setText(ip != null ? (ip + ":" + PhoneRemoteServer.PORT) : "Remote");
    }

    // ------------------------------------------------------------------ Overlays: Control Center, Context Menu, Hidden Apps

    private void buildControlCenterOverlay() {
        controlCenterOverlay = new FrameLayout(this);
        controlCenterOverlay.setBackgroundColor(0x8803050C);
        controlCenterOverlay.setVisibility(View.GONE);
        controlCenterOverlay.setClickable(true);
        controlCenterOverlay.setOnClickListener(v -> closeAllOverlays());

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setBackground(LiquidGlassDrawable.panel(dp(26)));
        sv.setPadding(dp(22), dp(22), dp(22), dp(22));
        controlCenterPanel = new LinearLayout(this);
        controlCenterPanel.setOrientation(LinearLayout.VERTICAL);
        sv.addView(controlCenterPanel);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            dp(390), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        lp.setMargins(0, dp(22), dp(22), dp(22));
        controlCenterOverlay.addView(sv, lp);
        root.addView(controlCenterOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showControlCenter() {
        closeAllOverlays();
        controlCenterPanel.removeAllViews();

        TextView heading = new TextView(this);
        heading.setText("Control Center");
        heading.setTextColor(0xFFFFFFFF);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        controlCenterPanel.addView(heading);

        // Phone Remote Card
        addSectionTitle(controlCenterPanel, "Phone Remote (No PC Needed)");
        LinearLayout remoteCard = new LinearLayout(this);
        remoteCard.setOrientation(LinearLayout.VERTICAL);
        remoteCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        remoteCard.setBackground(LiquidGlassDrawable.pill(dp(16), false, currentTheme.orb1));
        String ip = SystemInfo.getLocalIp();
        String url = ip != null ? ("http://" + ip + ":" + PhoneRemoteServer.PORT) : "Connect Fire TV to Wi-Fi";
        TextView urlTv = new TextView(this);
        urlTv.setText(url);
        urlTv.setTextColor(0xFF7DD3FC);
        urlTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        urlTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        remoteCard.addView(urlTv);

        TextView pinTv = new TextView(this);
        pinTv.setText("Open on any phone on the same Wi-Fi.\nPIN Lock: "
            + (prefs.isPinRequired() ? ("ON  ·  Code " + prefs.getRemotePin()) : "OFF (instant connect)"));
        pinTv.setTextColor(0xC2FFFFFF);
        pinTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.topMargin = dp(4);
        remoteCard.addView(pinTv, ptLp);
        controlCenterPanel.addView(remoteCard);

        addPanelButton(controlCenterPanel,
            prefs.isPinRequired() ? "Disable Phone Remote PIN" : "Enable 6-Digit Remote PIN", () -> {
                prefs.setPinRequired(!prefs.isPinRequired());
                showControlCenter();
            });

        // Themes
        addSectionTitle(controlCenterPanel, "Liquid Glass Theme");
        for (LiquidTheme t : LiquidTheme.ALL) {
            boolean active = t.id.equals(currentTheme.id);
            addPanelButton(controlCenterPanel, (active ? "●  " : "○  ") + t.name + "  —  " + t.subtitle, () -> {
                applyTheme(t.id);
                showControlCenter();
            });
        }

        // Display Options
        addSectionTitle(controlCenterPanel, "Appearance");
        addPanelButton(controlCenterPanel, "Clock Format: " + (prefs.isClock24h() ? "24-hour" : "12-hour"), () -> {
            prefs.setClock24h(!prefs.isClock24h());
            updateClockAndStatus();
            showControlCenter();
        });
        addPanelButton(controlCenterPanel,
            "Tile Style: " + ("squircle".equals(prefs.getTileStyle()) ? "iOS Squircles" : "Banner Cards"), () -> {
                setTileStyle("squircle".equals(prefs.getTileStyle()) ? "card" : "squircle");
                showControlCenter();
            });
        String glowLbl = prefs.getGlowLevel() == 0 ? "Low" : (prefs.getGlowLevel() == 1 ? "Medium" : "High");
        addPanelButton(controlCenterPanel, "Ambient Glow: " + glowLbl, () -> {
            int next = (prefs.getGlowLevel() + 1) % 3;
            prefs.setGlowLevel(next);
            backdrop.setGlowLevel(next);
            showControlCenter();
        });

        // Fire TV Home Override
        addSectionTitle(controlCenterPanel, "Fire TV Home Screen");
        boolean watchOn = prefs.isHomeWatchEnabled();
        boolean usageOk = UsageStatsWatcher.hasUsageAccess(this);
        addPanelButton(controlCenterPanel,
            "Home Button Watch: " + (watchOn ? "ON" : "OFF") + (usageOk ? " (Usage Ready)" : ""), () -> {
                boolean next = !prefs.isHomeWatchEnabled();
                prefs.setHomeWatchEnabled(next);
                if (next) usageWatcher.start();
                else usageWatcher.stop();
                Toast.makeText(this,
                    next ? "Home Watch ON (enable Accessibility or ADB Usage grant)" : "Home Watch OFF",
                    Toast.LENGTH_LONG).show();
                showControlCenter();
            });
        addPanelButton(controlCenterPanel, "Open Accessibility Settings", () -> openSystemSettings("accessibility"));

        // Quick Shortcuts
        addSectionTitle(controlCenterPanel, "Quick Shortcuts");
        addPanelButton(controlCenterPanel, "Wi-Fi Settings", () -> openSystemSettings("wifi"));
        addPanelButton(controlCenterPanel, "Bluetooth & Remotes", () -> openSystemSettings("bluetooth"));
        addPanelButton(controlCenterPanel, "Display & Sounds", () -> openSystemSettings("display"));
        addPanelButton(controlCenterPanel, "Hidden Apps (" + prefs.getHiddenPackages().size() + ")", this::showHiddenAppsModal);
        addPanelButton(controlCenterPanel, "Refresh App List", () -> {
            closeAllOverlays();
            reloadAppsAsync();
        });
        addPanelButton(controlCenterPanel, "Reset Dock & Hidden Apps", () -> {
            prefs.resetLayout();
            closeAllOverlays();
            reloadAppsAsync();
            Toast.makeText(this, "Layout reset to defaults", Toast.LENGTH_SHORT).show();
        });

        // Stats Footer
        TextView stats = new TextView(this);
        stats.setText(SystemInfo.getNetworkLabel(this) + "  ·  "
            + SystemInfo.getFreeStorage() + "  ·  " + SystemInfo.getFreeRam(this));
        stats.setTextColor(0x90FFFFFF);
        stats.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        stats.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(16);
        controlCenterPanel.addView(stats, slp);

        controlCenterOverlay.setVisibility(View.VISIBLE);
        controlCenterOverlay.setAlpha(0f);
        controlCenterOverlay.animate().alpha(1f).setDuration(180L).start();
        View firstBtn = findFirstFocusable(controlCenterPanel);
        if (firstBtn != null) ui.post(firstBtn::requestFocus);
    }

    private void buildContextOverlay() {
        contextOverlay = new FrameLayout(this);
        contextOverlay.setBackgroundColor(0x8803050C);
        contextOverlay.setVisibility(View.GONE);
        contextOverlay.setClickable(true);
        contextOverlay.setOnClickListener(v -> closeAllOverlays());

        contextPanel = new LinearLayout(this);
        contextPanel.setOrientation(LinearLayout.VERTICAL);
        contextPanel.setPadding(dp(24), dp(22), dp(24), dp(22));
        contextPanel.setBackground(LiquidGlassDrawable.panel(dp(24)));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(360), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        contextOverlay.addView(contextPanel, lp);
        root.addView(contextOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showContextMenu(AppItem item) {
        closeAllOverlays();
        contextPanel.removeAllViews();

        TextView title = new TextView(this);
        title.setText(item.label);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        contextPanel.addView(title);

        TextView sub = new TextView(this);
        sub.setText(item.packageName);
        sub.setTextColor(0x98FFFFFF);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(12);
        contextPanel.addView(sub, slp);

        addPanelButton(contextPanel, "Open App", () -> {
            closeAllOverlays();
            launchApp(item.packageName);
        });
        addPanelButton(contextPanel, item.isPinned ? "Remove from Dock" : "Pin to Dock (Favorite)", () -> {
            closeAllOverlays();
            togglePin(item);
        });
        addPanelButton(contextPanel, "Hide App", () -> {
            closeAllOverlays();
            hideApp(item);
        });
        addPanelButton(contextPanel, "App Info (Clear Cache / Stop)", () -> {
            closeAllOverlays();
            openAppInfo(item.packageName);
        });
        if (!item.isSystemApp) {
            addPanelButton(contextPanel, "Uninstall App", () -> {
                closeAllOverlays();
                uninstallApp(item.packageName);
            });
        }

        contextOverlay.setVisibility(View.VISIBLE);
        View first = findFirstFocusable(contextPanel);
        if (first != null) ui.post(first::requestFocus);
    }

    private void buildHiddenOverlay() {
        hiddenOverlay = new FrameLayout(this);
        hiddenOverlay.setBackgroundColor(0x8803050C);
        hiddenOverlay.setVisibility(View.GONE);
        hiddenOverlay.setClickable(true);
        hiddenOverlay.setOnClickListener(v -> closeAllOverlays());

        ScrollView sv = new ScrollView(this);
        sv.setBackground(LiquidGlassDrawable.panel(dp(24)));
        sv.setPadding(dp(24), dp(22), dp(24), dp(22));
        hiddenPanel = new LinearLayout(this);
        hiddenPanel.setOrientation(LinearLayout.VERTICAL);
        sv.addView(hiddenPanel);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(400), dp(420), Gravity.CENTER);
        hiddenOverlay.addView(sv, lp);
        root.addView(hiddenOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showHiddenAppsModal() {
        closeAllOverlays();
        hiddenPanel.removeAllViews();

        TextView title = new TextView(this);
        title.setText("Hidden Apps");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        hiddenPanel.addView(title);

        Set<String> hidden = prefs.getHiddenPackages();
        if (hidden.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No apps are hidden.");
            empty.setTextColor(0xB8FFFFFF);
            empty.setPadding(0, dp(16), 0, dp(16));
            hiddenPanel.addView(empty);
        } else {
            for (String pkg : new ArrayList<>(hidden)) {
                String lbl = pkg;
                for (AppItem a : allApps) {
                    if (a.packageName.equals(pkg)) {
                        lbl = a.label;
                        break;
                    }
                }
                addPanelButton(hiddenPanel, "Unhide  " + lbl, () -> {
                    Set<String> updated = new LinkedHashSet<>(prefs.getHiddenPackages());
                    updated.remove(pkg);
                    prefs.setHiddenPackages(updated);
                    for (AppItem a : allApps) {
                        if (a.packageName.equals(pkg)) a.isHidden = false;
                    }
                    renderApps();
                    showHiddenAppsModal();
                });
            }
        }
        addPanelButton(hiddenPanel, "Close", this::closeAllOverlays);

        hiddenOverlay.setVisibility(View.VISIBLE);
        View first = findFirstFocusable(hiddenPanel);
        if (first != null) ui.post(first::requestFocus);
    }

    private void addSectionTitle(LinearLayout parent, String label) {
        TextView tv = new TextView(this);
        tv.setText(label.toUpperCase(Locale.US));
        tv.setTextColor(0x9AFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(6);
        parent.addView(tv, lp);
    }

    private void addPanelButton(LinearLayout parent, String text, Runnable onClick) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextColor(0xEEFFFFFF);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(dp(14), dp(10), dp(14), dp(10));
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setBackground(LiquidGlassDrawable.pill(dp(14), false, currentTheme.orb1));
        btn.setOnClickListener(v -> onClick.run());
        btn.setOnFocusChangeListener((v, f) -> {
            v.animate().scaleX(f ? 1.03f : 1f).scaleY(f ? 1.03f : 1f).setDuration(120L).start();
            v.setBackground(LiquidGlassDrawable.pill(dp(14), f, currentTheme.orb1));
            ((TextView) v).setTextColor(f ? 0xFFFFFFFF : 0xEEFFFFFF);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        parent.addView(btn, lp);
    }

    private View findFirstFocusable(ViewGroup vg) {
        for (int i = 0; i < vg.getChildCount(); i++) {
            View c = vg.getChildAt(i);
            if (c.isFocusable() && c.getVisibility() == View.VISIBLE) return c;
            if (c instanceof ViewGroup) {
                View nested = findFirstFocusable((ViewGroup) c);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    private boolean isOverlayOpen() {
        return controlCenterOverlay.getVisibility() == View.VISIBLE
            || contextOverlay.getVisibility() == View.VISIBLE
            || hiddenOverlay.getVisibility() == View.VISIBLE;
    }

    private void closeAllOverlays() {
        controlCenterOverlay.setVisibility(View.GONE);
        contextOverlay.setVisibility(View.GONE);
        hiddenOverlay.setVisibility(View.GONE);
        focusPrimaryTile();
    }

    private void applyTheme(String id) {
        prefs.setThemeId(id);
        currentTheme = LiquidTheme.byId(id);
        backdrop.setTheme(currentTheme);
        if (focusedApp != null) {
            backdrop.setFocusAccent(focusedApp.accentColor, focusedApp.secondaryColor);
        }
        refreshTabStyles();
    }

    // ------------------------------------------------------------------ Fire TV Remote Keys

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (isOverlayOpen()) {
                closeAllOverlays();
                return true;
            }
            if (!TAB_HOME.equals(currentTab)) {
                switchTab(TAB_HOME);
                return true;
            }
            // Never accidentally drop out of our home launcher
            focusPrimaryTile();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (isOverlayOpen()) {
                closeAllOverlays();
                return true;
            }
            View cur = getCurrentFocus();
            if (cur instanceof AppTileView) {
                showContextMenu(((AppTileView) cur).getItem());
            } else {
                showControlCenter();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ PhoneRemoteServer Bridge

    @Override
    public List<AppItem> getApps() {
        return allApps;
    }

    @Override
    public void sendNavKey(String key) {
        ui.post(() -> {
            int code;
            switch (key) {
                case "up": code = KeyEvent.KEYCODE_DPAD_UP; break;
                case "down": code = KeyEvent.KEYCODE_DPAD_DOWN; break;
                case "left": code = KeyEvent.KEYCODE_DPAD_LEFT; break;
                case "right": code = KeyEvent.KEYCODE_DPAD_RIGHT; break;
                case "ok": code = KeyEvent.KEYCODE_DPAD_CENTER; break;
                case "back": code = KeyEvent.KEYCODE_BACK; break;
                case "menu": code = KeyEvent.KEYCODE_MENU; break;
                case "home":
                    closeAllOverlays();
                    switchTab(TAB_HOME);
                    return;
                default: return;
            }
            dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        });
    }

    @Override
    public void setTheme(String themeId) {
        ui.post(() -> applyTheme(themeId));
    }

    @Override
    public void setTileStyle(String style) {
        ui.post(() -> {
            prefs.setTileStyle(style);
            renderApps();
        });
    }

    @Override
    public void openSettings(String target) {
        openSystemSettings(target);
    }

    @Override
    public void refreshApps() {
        ui.post(this::reloadAppsAsync);
    }

    @Override
    public String getCurrentThemeId() {
        return currentTheme != null ? currentTheme.id : "obsidian";
    }

    @Override
    public String getCurrentTileStyle() {
        return prefs.getTileStyle();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
