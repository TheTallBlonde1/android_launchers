package com.gathin.tvwifi;

import android.Manifest;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.net.wifi.ScanResult;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSuggestion;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Set Internet (the "Ring" design): a ring for the connection in use, its details, and a short list of your networks,
 * Ethernet included. The class keeps its old name because the launchers open com.gathin.tvwifi/.WifiActivity.
 *
 * <p>Two layouts from one set of parts (NetRules.compact): the TV layout, placed on a 1920 x 1080 mock, and a one-column
 * layout for phones and portrait screens, placed on a 720-wide column that scrolls.
 *
 * <p>Wi-Fi changes: on Android 9 and older (the TVs) the app adds, switches and forgets networks itself. Android 10 and
 * later no longer allow that to ordinary apps ({@link #modern()}), so there it hands over to Android's own add-network
 * dialog and Wi-Fi panel.
 *
 * <p>Works with location off: signal, speed, IP, gateway and DNS never need it. The Add network box lists networks
 * around you; Android only reveals those while location is on, so the box switches location on for the scan if the app
 * was granted WRITE_SECURE_SETTINGS and puts it back when the box closes. Without that grant it explains what to do and
 * offers typing the name instead. Also: statistics and a speed test.
 */
@SuppressLint({"MissingPermission", "HardwareIds"})
public class WifiActivity extends Activity {
    // Colours and button style; the defaults below, or theme.json in the app's files folder (WifiTheme).
    private int GREEN = 0xFF4ADE80, AMBER = 0xFFFFB454, RED = 0xFFFF5A5F;
    private int TEXT = 0xFFF2F5F8, MUTED = 0x9EF2F5F8, LINE = 0x1FFFFFFF;
    private int BG = 0xFF05070C, FOCUS = 0xFFFFFFFF;
    private boolean buttonIcons = true, focusGrow = true;
    private static final String PREFS = "wifi_screen";
    private static final int REQ_LOC = 77, REQ_ADD = 78;
    private static final int DOWN = 0, JOINING = 1, UP = 2;
    private static final int HOME = 0, STATS = 1, SPEED = 2;

    // samples survive the activity being recreated while the process lives
    private static final List<int[]> HISTORY = new ArrayList<>();   // {rssi}
    private static final List<Long> HISTORY_AT = new ArrayList<>();

    private float s;
    /** One-column layout (phones, portrait); false: the TV layout. */
    private boolean compact;
    /** An Android TV (leanback). Off: a phone or tablet, driven by touch. */
    private boolean tv;
    private Typeface fExtra, fLight, fReg;
    private WifiManager wm;
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback netCb;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int screen = HOME;
    /** state: the screen's link (Ethernet or Wi-Fi); wifiState: Wi-Fi alone, for joining and the Wi-Fi rows. */
    private int state = DOWN, lastState = -1, wifiState = DOWN;
    private Connection link = new Connection();
    private boolean lastEthUp, lastEthPresent, lastWired;
    private String pendingSsid, failedSsid, pendingAdd;
    private long pendingSince;
    private boolean pendingCreated, pendingSawDown;
    private int tickCount;
    private final Set<String> favs = new HashSet<>(), mine = new HashSet<>();
    private boolean disconnectArmed, askedLocation;

    // views
    private FrameLayout root, overlay;
    private ViewGroup homeL, statsL, speedL;
    private RingView ring, speedRing;
    private TextView title, ringBig, ringSmall, ringStatus, ringSub, speedBig, speedSmall, speedStatus;
    private View ringDot;
    private TextView vpnBadge, banner;
    private LinearLayout netList;
    private final Map<String, TextView> kv = new HashMap<>();
    private final Map<String, TextView> skv = new HashMap<>();
    private final Map<String, TextView> tkv = new HashMap<>();
    private GraphView graph;
    private TextView bestV, avgV, worstV;
    private LinearLayout historyBox;
    private View lastFocus;

    // add-network box
    private boolean addOpen, addFocused;
    private LinearLayout addList;
    private TextView addMsg, addLocation;
    private int savedLocationMode = -1;
    private boolean weTurnedLocationOn;
    private List<ScanResult> scan = new ArrayList<>();
    private boolean scanning;

    private boolean testing;

    private int u(float mock) { return Math.round(mock * s); }

    /** Android 10 and later: adding, switching and forgetting Wi-Fi networks goes through Android's own screens. */
    private static boolean modern() { return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q; }

    /** "this TV" or "this phone", for messages. */
    private String here() { return tv ? "this TV" : "this device"; }

    private void applyTheme(WifiTheme t) {
        BG = t.background;
        TEXT = t.text;
        MUTED = t.muted;
        LINE = t.line;
        GREEN = t.good;
        AMBER = t.warn;
        RED = t.bad;
        FOCUS = t.focus;
        buttonIcons = t.buttonIcons;
        focusGrow = t.focusGrow;
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        fExtra = Typeface.createFromAsset(getAssets(), "fonts/Outfit-ExtraLight.ttf");
        fLight = Typeface.createFromAsset(getAssets(), "fonts/Outfit-Light.ttf");
        fReg = Typeface.createFromAsset(getAssets(), "fonts/Outfit-Regular.ttf");
        wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        tv = getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        favs.addAll(prefs.getStringSet("favs", new HashSet<String>()));
        mine.addAll(prefs.getStringSet("mine", new HashSet<String>()));
        applyTheme(WifiTheme.load(this));
        buildUi();
    }

    /** Builds every screen for the current display; again when a phone turns or a window is resized. */
    private void buildUi() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        compact = NetRules.compact(dm.widthPixels, dm.heightPixels, dm.density);
        s = NetRules.scale(compact, dm.widthPixels, dm.heightPixels);
        kv.clear();
        skv.clear();
        tkv.clear();
        addOpen = false;
        restoreLocation();

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        ViewGroup stage;
        if (compact) {
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.addView(buildCompactHeader());
            FrameLayout content = new FrameLayout(this);
            page.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(page, match());
            stage = content;
        } else {
            // The 16:9 mock, centred: the whole screen on a 16:9 TV, letterboxed on anything wider or taller.
            FrameLayout frame = new FrameLayout(this);
            root.addView(frame, new FrameLayout.LayoutParams(u(NetRules.TV_W), u(NetRules.TV_H), Gravity.CENTER));
            stage = frame;
            buildHeader(frame);
        }
        homeL = buildHome();
        statsL = buildStats();
        speedL = buildSpeed();
        stage.addView(homeL, match());
        stage.addView(statsL, match());
        stage.addView(speedL, match());
        if (compact) buildCompactBanner();
        else banner.bringToFront();
        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        overlay.setClickable(true);
        root.addView(overlay, match());
        setContentView(root);
        lastState = -1;
        refresh();
        show(screen);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean nc = NetRules.compact(dm.widthPixels, dm.heightPixels, dm.density);
        float ns = NetRules.scale(nc, dm.widthPixels, dm.heightPixels);
        if (nc != compact || Math.abs(ns - s) > 0.001f) buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION);
        registerReceiver(receiver, f);
        watchNetworks(true);
        handler.post(tick);
        handler.postDelayed(() -> { if (getCurrentFocus() == null && overlay.getVisibility() != View.VISIBLE && screen == HOME) focusFirst(homeL); }, 300);
        // Phones show the network's name only with location access: ask once, on the first visit.
        if (!tv && !hasLocationPermission() && !askedLocation && !prefs.getBoolean("askedLocation", false)) {
            askedLocation = true;
            prefs.edit().putBoolean("askedLocation", true).apply();
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        try { unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) { }
        watchNetworks(false);
        restoreLocation();
    }

    @Override
    public void onBackPressed() {
        if (overlay.getVisibility() == View.VISIBLE) { closeOverlay(); return; }
        if (screen != HOME) { show(HOME); return; }
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (addOpen) startScanning();
        refresh();
        renderNetworks();
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(a)) {
                scanning = false;
                readScan();
                if (addOpen) renderAddList();
            } else if (WifiManager.SUPPLICANT_STATE_CHANGED_ACTION.equals(a)) {
                if (i.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1) == WifiManager.ERROR_AUTHENTICATING) onAuthFailed();
                refresh();
            } else {
                refresh();
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            tickCount++;
            refresh();
            if (addOpen && tickCount % 15 == 0) startScanning();
            handler.postDelayed(this, 1000);
        }
    };

    private final Runnable refreshSoon = this::refresh;

    /** A cable plugged in or pulled shows at once instead of on the next tick. */
    private void watchNetworks(boolean on) {
        if (cm == null) return;
        if (on && netCb == null) {
            netCb = new ConnectivityManager.NetworkCallback() {
                private void soon() { handler.removeCallbacks(refreshSoon); handler.postDelayed(refreshSoon, 150); }
                @Override public void onAvailable(Network n) { soon(); }
                @Override public void onLost(Network n) { soon(); }
                @Override public void onLinkPropertiesChanged(Network n, LinkProperties lp) { soon(); }
            };
            try {
                cm.registerNetworkCallback(new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .build(), netCb);
            } catch (RuntimeException e) {
                netCb = null;
            }
        } else if (!on && netCb != null) {
            try { cm.unregisterNetworkCallback(netCb); } catch (RuntimeException ignored) { }
            netCb = null;
        }
    }

    // ---------------------------------------------------------------- layout helpers

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private FrameLayout.LayoutParams at(float l, float t, float w, float h) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w < 0 ? (int) w : u(w), h < 0 ? (int) h : u(h), Gravity.TOP | Gravity.START);
        p.leftMargin = u(l);
        p.topMargin = u(t);
        return p;
    }

    private LinearLayout.LayoutParams lin(int w, int h, float top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = u(top);
        return p;
    }

    private TextView tx(String t, float px, int color, Typeface f) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * s);
        v.setTextColor(color);
        v.setTypeface(f);
        v.setIncludeFontPadding(false);
        return v;
    }

    private TextView label(String t) {
        TextView v = tx(t.toUpperCase(Locale.ROOT), 22, MUTED, fReg);
        v.setLetterSpacing(0.14f);
        return v;
    }

    private GradientDrawable box(int fill, int stroke, float strokePx, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(u(radius));
        if (strokePx > 0) g.setStroke(Math.max(1, u(strokePx)), stroke);
        return g;
    }

    private GradientDrawable dot(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** Touch screens: a soft ripple under the finger, in the shape of the button. A TV keeps its focus ring only. */
    private void touchFeedback(View v, float radius) {
        if (tv) return;
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x29FFFFFF), null, box(0xFFFFFFFF, 0, 0, radius)));
    }

    /**
     * Pill button: faint fill, a ring in the focus colour and slight growth when focused. The growth happens inside the
     * button's own bounds (PillBackground), so no row or scroll view can clip the focused ring.
     */
    private TextView pill(String label, int color) { return pill(label, color, 0); }

    private TextView pill(String label, int color, int icon) {
        final TextView t = tx(label, 26, color, fReg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(u(icon != 0 && buttonIcons ? 28 : 36), 0, u(36), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setSingleLine(true);
        final GradientDrawable shape = box(0x0FFFFFFF, 0x2EFFFFFF, 1, 36);
        final PillBackground bg = new PillBackground(shape, focusGrow ? u(6) : 0, focusGrow ? u(5) : 0);
        t.setBackground(bg);
        touchFeedback(t, 36);
        if (icon != 0 && buttonIcons) {
            android.graphics.drawable.Drawable d = getDrawable(icon);
            if (d != null) {
                d = d.mutate();
                d.setTint(color);
                d.setBounds(0, 0, u(30), u(30));
                t.setCompoundDrawablesRelative(d, null, null, null);
                t.setCompoundDrawablePadding(u(14));
            }
        }
        t.setOnFocusChangeListener((v, f) -> {
            shape.setColor(f ? 0x2EFFFFFF : 0x0FFFFFFF);
            shape.setStroke(Math.max(1, u(f ? 3 : 1)), f ? FOCUS : 0x2EFFFFFF);
            bg.setGrown(f, true);
        });
        return t;
    }

    private TextView pill(String label) { return pill(label, TEXT); }

    private LinearLayout.LayoutParams pillLp(float marginStart) {
        // 80 tall: the resting pill draws 70 of it, the focused one all 80 (PillBackground).
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(80));
        p.setMarginStart(u(marginStart));
        return p;
    }

    /** A row of buttons: side by side on the TV, wrapping onto more lines in the one-column layout. */
    private ViewGroup buttons(TextView... pills) {
        if (compact) {
            FlowRow f = new FlowRow(this, u(20), u(16));
            for (TextView p : pills) f.addView(p, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(80)));
            return f;
        }
        LinearLayout b = new LinearLayout(this);
        for (int i = 0; i < pills.length; i++) b.addView(pills[i], pillLp(i == 0 ? 0 : 20));
        return b;
    }

    /** Wide row used by lists and menus. */
    private LinearLayout row(String name, String tag, int tagColor, boolean fav, float heightMock) {
        final LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(u(30), 0, u(30), 0);
        r.setFocusable(true);
        r.setClickable(true);
        final GradientDrawable bg = box(0x0DFFFFFF, 0x1AFFFFFF, 1, 22);
        r.setBackground(bg);
        touchFeedback(r, 22);
        r.setOnFocusChangeListener((v, f) -> {
            bg.setColor(f ? 0x29FFFFFF : 0x0DFFFFFF);
            bg.setStroke(Math.max(1, u(f ? 3 : 1)), f ? FOCUS : 0x1AFFFFFF);
        });
        TextView star = tx(fav ? "★" : "", 28, AMBER, fReg);
        r.addView(star, new LinearLayout.LayoutParams(u(46), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView n = tx(name, 32, TEXT, fLight);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!tag.isEmpty()) {
            TextView t = tx(tag, 22, tagColor, fReg);
            t.setLetterSpacing(0.09f);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.setMarginStart(u(16));
            r.addView(t, tp);
        }
        r.setLayoutParams(lin(ViewGroup.LayoutParams.MATCH_PARENT, u(heightMock), 10));
        return r;
    }

    private LinearLayout kvCell(String key, Map<String, TextView> map) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(label(key));
        TextView v = tx("—", 40, TEXT, fLight);
        v.setSingleLine(true);
        c.addView(v, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6));
        map.put(key, v);
        return c;
    }

    private LinearLayout kvGrid(String[] keys, Map<String, TextView> map, int cols, float gapX, float gapY) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < keys.length; i += cols) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < i + cols && j < keys.length; j++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j > i) p.setMarginStart(u(gapX));
                r.addView(kvCell(keys[j], map), p);
            }
            g.addView(r, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, i == 0 ? 0 : gapY));
        }
        return g;
    }

    private View rule(int color) {
        View hr = new View(this);
        hr.setBackgroundColor(color);
        return hr;
    }

    /** The one-column layout's screen: a column that scrolls, with the side margins of the phone design. */
    private ScrollView page(LinearLayout col) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setFillViewport(true);
        col.setPadding(u(40), u(8), u(40), u(56));
        col.setClipChildren(false);
        sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    /** The ring with its centre text, centred in the one-column layout. */
    private LinearLayout.LayoutParams ringLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(u(460), u(460));
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.topMargin = u(16);
        return p;
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    // ---------------------------------------------------------------- header, home

    private void buildHeader(FrameLayout stage) {
        title = tx("WI-FI", 30, MUTED, fLight);
        title.setLetterSpacing(0.2f);
        stage.addView(title, at(96, 80, -2, -2));
        vpnBadge = badge();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(56), Gravity.TOP | Gravity.END);
        p.topMargin = u(76);
        p.rightMargin = u(96);
        stage.addView(vpnBadge, p);
        banner = newBanner();
        FrameLayout.LayoutParams bp = at(860, 150, -1, 64);
        bp.rightMargin = u(96);
        bp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        stage.addView(banner, bp);
    }

    private View buildCompactHeader() {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(u(40), u(40), u(40), u(20));
        title = tx("WI-FI", 28, MUTED, fLight);
        title.setLetterSpacing(0.2f);
        h.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        vpnBadge = badge();
        h.addView(vpnBadge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(56)));
        return h;
    }

    /** The one-column layout's banner floats over the top of the page, under the header, and may wrap. */
    private void buildCompactBanner() {
        banner = newBanner();
        banner.setMinHeight(u(64));
        banner.setPadding(u(28), u(14), u(28), u(14));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        bp.leftMargin = u(24);
        bp.rightMargin = u(24);
        bp.topMargin = u(124);
        root.addView(banner, bp);
    }

    private TextView badge() {
        TextView v = tx("VPN off", 24, MUTED, fReg);
        v.setGravity(Gravity.CENTER);
        v.setPadding(u(24), 0, u(24), 0);
        return v;
    }

    private TextView newBanner() {
        TextView b = tx("", 28, TEXT, fLight);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(u(28), 0, u(28), 0);
        b.setVisibility(View.GONE);
        b.setElevation(u(8));
        return b;
    }

    private FrameLayout ringBox() {
        FrameLayout box = new FrameLayout(this);
        ring = new RingView(this);
        box.addView(ring, match());
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        ringBig = tx("—", 120, TEXT, fExtra);
        ringSmall = tx("", 26, MUTED, fReg);
        ringSmall.setLetterSpacing(0.15f);
        // The ring alone shows the strength: the dBm number and its "dBm · strong" line are no longer on screen (they
        // are still filled in by refresh(), just not added to the layout). The connection status stays in the centre,
        // with the link under it: the Wi-Fi network's name, or Ethernet and its speed.
        LinearLayout st = new LinearLayout(this);
        st.setGravity(Gravity.CENTER_VERTICAL);
        ringDot = new View(this);
        st.addView(ringDot, new LinearLayout.LayoutParams(u(16), u(16)));
        ringStatus = tx("", 34, TEXT, fLight);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginStart(u(14));
        st.addView(ringStatus, sp);
        c.addView(st, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        ringSub = tx("", 26, MUTED, fLight);
        ringSub.setGravity(Gravity.CENTER);
        ringSub.setSingleLine(true);
        ringSub.setEllipsize(TextUtils.TruncateAt.END);
        ringSub.setMaxWidth(u(360));
        ringSub.setVisibility(View.GONE);
        c.addView(ringSub, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14));
        box.addView(c, match());
        return box;
    }

    private ViewGroup buildHome() {
        FrameLayout ringBox = ringBox();
        LinearLayout details = kvGrid(new String[]{"IP address", "Gateway", "DNS", "Speed"}, kv, 2, compact ? 40 : 60, 34);
        netList = new LinearLayout(this);
        netList.setOrientation(LinearLayout.VERTICAL);
        netList.setPadding(u(6), u(2), u(6), u(6));
        TextView add = pill("Add network", TEXT, R.drawable.ic_btn_add);
        add.setOnClickListener(v -> openAdd());
        TextView stats = pill("Statistics", TEXT, R.drawable.ic_btn_stats);
        stats.setOnClickListener(v -> show(STATS));
        TextView speed = pill("Speed test", TEXT, R.drawable.ic_btn_speed);
        speed.setOnClickListener(v -> show(SPEED));
        TextView more = pill("More", TEXT, R.drawable.ic_btn_more);
        more.setOnClickListener(v -> openMore());

        if (compact) {
            LinearLayout col = column();
            col.addView(ringBox, ringLp());
            col.addView(details, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 36));
            col.addView(rule(LINE), lin(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, u(1)), 40));
            col.addView(label("My networks"), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 26));
            col.addView(netList, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0));
            // Two by two, each button half the width: tidy on any phone, whatever the labels' lengths.
            LinearLayout grid = column();
            TextView[][] pairs = {{add, stats}, {speed, more}};
            for (int i = 0; i < pairs.length; i++) {
                LinearLayout r = new LinearLayout(this);
                for (int j = 0; j < 2; j++) {
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, u(80), 1f);
                    if (j > 0) p.setMarginStart(u(16));
                    r.addView(pairs[i][j], p);
                }
                grid.addView(r, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, i == 0 ? 0 : 16));
            }
            col.addView(grid, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 30));
            return page(col);
        }

        FrameLayout l = new FrameLayout(this);
        l.addView(ringBox, at(160, 230, 560, 560));
        LinearLayout col = column();
        col.addView(details);
        col.addView(rule(LINE), lin(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, u(1)), 46));
        col.addView(label("My networks"), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 26));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.addView(netList);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.addView(add, pillLp(0));
        btns.addView(stats, pillLp(20));
        btns.addView(speed, pillLp(20));
        btns.addView(more, pillLp(20));
        btns.setPadding(u(6), 0, 0, 0);
        col.addView(btns, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));
        l.addView(col, at(860, 230, 960, 760));
        return l;
    }

    private void show(int which) {
        screen = which;
        homeL.setVisibility(which == HOME ? View.VISIBLE : View.GONE);
        statsL.setVisibility(which == STATS ? View.VISIBLE : View.GONE);
        speedL.setVisibility(which == SPEED ? View.VISIBLE : View.GONE);
        if (which == HOME) {
            renderNetworks();
            focusFirst(netList.getChildCount() > 0 ? netList : homeL);
        } else if (which == STATS) {
            renderStats();
            View back = statsL.findViewWithTag("back");
            if (back != null) back.requestFocus();
        } else {
            View run = speedL.findViewWithTag("run");
            if (run != null) run.requestFocus();
            renderSpeedHistory();
            if (!testing && !hasResult) runTests();
        }
        if (compact) {
            View page = which == HOME ? homeL : which == STATS ? statsL : speedL;
            if (page instanceof ScrollView) ((ScrollView) page).scrollTo(0, 0);
        }
    }

    private void focusFirst(ViewGroup g) {
        View f = g.getFocusables(View.FOCUS_DOWN).isEmpty() ? null : g.getFocusables(View.FOCUS_DOWN).get(0);
        if (f != null) f.requestFocus();
    }

    // ---------------------------------------------------------------- live status

    private String unquote(String x) {
        if (x == null) return "";
        if (x.length() >= 2 && x.startsWith("\"") && x.endsWith("\"")) return x.substring(1, x.length() - 1);
        return x;
    }

    private String currentSsid(WifiInfo i) {
        if (i == null) return "";
        String x = unquote(i.getSSID());
        return "<unknown ssid>".equals(x) ? "" : x;
    }

    private static String word(int rssi) {
        return rssi >= -55 ? "strong" : rssi >= -67 ? "good" : rssi >= -75 ? "fair" : "weak";
    }

    private static int channel(int f) {
        if (f == 2484) return 14;
        if (f >= 2412 && f <= 2472) return (f - 2407) / 5;
        if (f >= 5000) return (f - 5000) / 5;
        return 0;
    }

    private void setKv(Map<String, TextView> m, String k, String v) {
        TextView t = m.get(k);
        if (t == null) return;
        t.setText(v);
        float px = v.length() > 24 ? 26 : v.length() > 15 ? 32 : 40;   // long values (two DNS servers) shrink instead of being cut
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * s);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    /** "Ethernet · 1 Gbps", or "Ethernet" when the driver does not say. */
    private String ethName() {
        String sp = NetRules.speedText(link.ethSpeed);
        return sp.isEmpty() ? "Ethernet" : "Ethernet · " + sp;
    }

    private void refresh() {
        if (ring == null) return;
        link = Connection.read(this, cm);
        WifiInfo info = wm == null ? null : wm.getConnectionInfo();
        SupplicantState ss = info == null ? SupplicantState.DISCONNECTED : info.getSupplicantState();
        boolean on = wm != null && wm.isWifiEnabled();
        int st;
        if (!on) st = DOWN;
        else if (ss == SupplicantState.COMPLETED) st = UP;
        else if (ss == SupplicantState.ASSOCIATING || ss == SupplicantState.ASSOCIATED || ss == SupplicantState.AUTHENTICATING
                || ss == SupplicantState.FOUR_WAY_HANDSHAKE || ss == SupplicantState.GROUP_HANDSHAKE) st = JOINING;
        else st = DOWN;

        if (pendingSsid != null) {
            String cur = currentSsid(info);
            if (st != UP) pendingSawDown = true;
            if (st == UP && (cur.equals(pendingSsid) || (cur.isEmpty() && pendingSawDown))) {
                banner("Connected to " + pendingSsid, GREEN, 3000);
                failedSsid = null;
                pendingSsid = null;
                renderNetworks();
            } else if (st != UP && System.currentTimeMillis() - pendingSince < 25000) {
                st = JOINING;
            } else if (st != UP) {
                banner("Could not connect to " + pendingSsid, RED, 5000);
                failedSsid = pendingSsid;
                pendingSsid = null;
                renderNetworks();
            }
        }
        wifiState = st;
        boolean wired = link.wired();
        // The screen follows the link in use: a live cable is UP whatever Wi-Fi is doing.
        int shown = wired ? UP : st;
        state = shown;

        // connection bookkeeping for the statistics screen
        if (lastState != -1 && lastState == UP && shown != UP && shown != JOINING) {
            prefs.edit().putInt("drops", prefs.getInt("drops", 0) + 1).putLong("since", 0).apply();
        }
        if (shown == UP && prefs.getLong("since", 0) == 0) prefs.edit().putLong("since", System.currentTimeMillis()).apply();
        if (shown == DOWN && prefs.getLong("since", 0) != 0 && lastState != UP) prefs.edit().putLong("since", 0).apply();
        boolean changed = shown != lastState || wired != lastWired
                || link.ethernetUp != lastEthUp || link.ethernetPresent != lastEthPresent;
        lastState = shown;
        lastWired = wired;
        lastEthUp = link.ethernetUp;
        lastEthPresent = link.ethernetPresent;

        title.setText(wired ? "ETHERNET" : "WI-FI");

        // ring and status
        int color = shown == UP ? GREEN : shown == JOINING ? AMBER : RED;
        int rssi = info == null ? -100 : info.getRssi();
        String sub;
        if (wired) {
            ringBig.setText("—");
            ringSmall.setText("wired");
            ringStatus.setText("Connected");
            ring.set(color, 1f, false);
            sub = ethName();
        } else if (st == UP) {
            ringBig.setText(String.valueOf(rssi));
            ringSmall.setText("dBm · " + word(rssi));
            ringStatus.setText("Connected");
            ring.set(color, Math.max(0.06f, Math.min(1f, (rssi + 100) / 70f)), false);
            sub = currentSsid(info);
        } else if (st == JOINING) {
            ringBig.setText("···");
            ringSmall.setText("joining");
            ringStatus.setText("Connecting…");
            ring.set(color, 0.28f, true);
            sub = pendingSsid == null ? "" : pendingSsid;
        } else {
            ringBig.setText("—");
            ringSmall.setText(on ? "no signal" : "wi-fi off");
            ringStatus.setText(on ? "Not connected" : "Wi-Fi is off");
            ring.set(color, 0f, false);
            sub = link.ethernetPresent ? "No Ethernet cable" : "";
        }
        ringStatus.setTextColor(color);
        ringDot.setBackground(dot(color));
        ringSub.setText(sub);
        ringSub.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
        if (changed) renderNetworks();

        // vpn badge
        boolean vpn = vpnActive();
        vpnBadge.setText(vpn ? "VPN protected" : "VPN off");
        vpnBadge.setTextColor(vpn ? GREEN : MUTED);
        vpnBadge.setBackground(vpn ? box(0x244ADE80, 0x804ADE80, 1, 28) : box(0x0FFFFFFF, 0x1FFFFFFF, 1, 28));

        // details
        if (shown == UP && (wired || info != null)) {
            setKv(kv, "IP address", link.shown.ip);
            setKv(kv, "Gateway", link.shown.gateway);
            setKv(kv, "DNS", link.shown.dns);
            if (wired) {
                String sp = NetRules.speedText(link.ethSpeed);
                setKv(kv, "Speed", sp.isEmpty() ? "Wired" : sp + " · wired");
            } else {
                int f = info.getFrequency();
                setKv(kv, "Speed", (info.getLinkSpeed() > 0 ? info.getLinkSpeed() + " Mbps" : "—") + (f > 0 ? " · " + (f > 4000 ? "5 GHz" : "2.4 GHz") : ""));
            }
        } else {
            for (String k : new String[]{"IP address", "Gateway", "DNS", "Speed"}) setKv(kv, k, "—");
        }
        // The signal graph follows Wi-Fi whenever it is up, also while the cable carries the traffic.
        if (st == UP && info != null && tickCount % 5 == 0) {
            HISTORY.add(new int[]{rssi});
            HISTORY_AT.add(System.currentTimeMillis());
            while (HISTORY.size() > 120) { HISTORY.remove(0); HISTORY_AT.remove(0); }
        }
        if (screen == STATS) renderStats();
    }

    private boolean vpnActive() {
        if (cm == null) return false;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
    }

    private final Runnable hideBanner = new Runnable() {
        @Override public void run() { banner.animate().alpha(0f).setDuration(250).withEndAction(() -> banner.setVisibility(View.GONE)).start(); }
    };

    private void banner(String msg, int color, int hideMs) {
        handler.removeCallbacks(hideBanner);
        banner.setText(msg);
        banner.setTextColor(color);
        banner.setBackground(box(0xF20E1620, color, 1, 16));
        banner.setVisibility(View.VISIBLE);
        banner.setAlpha(0f);
        banner.setTranslationY(-u(12));
        banner.animate().alpha(1f).translationY(0f).setDuration(220).start();
        if (hideMs > 0) handler.postDelayed(hideBanner, hideMs);
    }

    // ---------------------------------------------------------------- my networks

    private static class Net {
        String ssid;
        boolean saved, fav, connected, disabled, hasCfg;
        int netId = -1;
    }

    @SuppressWarnings("deprecation")
    private List<WifiConfiguration> configs() {
        // Android 10 and later hand ordinary apps an empty list; the list then shows the connected network and the
        // ones added here.
        try {
            List<WifiConfiguration> c = wm.getConfiguredNetworks();
            return c == null ? new ArrayList<WifiConfiguration>() : c;
        } catch (SecurityException e) {
            return new ArrayList<>();
        }
    }

    private List<Net> nets() {
        if (wm == null) return new ArrayList<>();   // an Ethernet-only box
        WifiInfo info = wm.getConnectionInfo();
        boolean up = info != null && info.getSupplicantState() == SupplicantState.COMPLETED;
        String cur = up ? currentSsid(info) : "";
        int curId = up && info != null ? info.getNetworkId() : -2;
        Map<String, Net> m = new HashMap<>();
        for (WifiConfiguration c : configs()) {
            String name = unquote(c.SSID);
            if (name.isEmpty()) continue;
            Net n = new Net();
            n.ssid = name; n.saved = true; n.hasCfg = true; n.netId = c.networkId;
            n.disabled = c.status == WifiConfiguration.Status.DISABLED;
            n.connected = up && (c.networkId == curId || name.equals(cur));
            m.put(name, n);
        }
        for (String name : mine) {
            if (m.containsKey(name)) continue;
            Net n = new Net();
            n.ssid = name; n.saved = true;
            n.connected = up && name.equals(cur);
            m.put(name, n);
        }
        if (!cur.isEmpty() && !m.containsKey(cur)) {
            Net n = new Net();
            n.ssid = cur; n.saved = true; n.connected = true;
            m.put(cur, n);
        }
        List<Net> out = new ArrayList<>(m.values());
        for (Net n : out) n.fav = favs.contains(n.ssid);
        Collections.sort(out, (a, b) -> {
            if (a.connected != b.connected) return a.connected ? -1 : 1;
            if (a.fav != b.fav) return a.fav ? -1 : 1;
            return a.ssid.compareToIgnoreCase(b.ssid);
        });
        return out;
    }

    private void renderNetworks() {
        if (netList == null) return;
        int focusIdx = -1;
        for (int i = 0; i < netList.getChildCount(); i++) if (netList.getChildAt(i).hasFocus()) focusIdx = i;
        netList.removeAllViews();
        // Ethernet first: on a TV with a port it is the steadier choice, and its row explains an unplugged cable.
        if (link.ethernetPresent) {
            LinearLayout r = row("Ethernet", link.ethernetUp ? (link.wired() ? "CONNECTED" : "CONNECTED · NOT IN USE") : "NO CABLE",
                    link.ethernetUp ? GREEN : MUTED, false, 84);
            r.setOnClickListener(v -> openEthernet());
            netList.addView(r);
        }
        List<Net> list = nets();
        if (list.isEmpty()) {
            TextView t = tx("No Wi-Fi networks yet. Use Add network.", 28, MUTED, fLight);
            netList.addView(t, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14));
        }
        for (final Net n : list) {
            String tag; int col = MUTED;
            if (n.ssid.equals(pendingSsid)) { tag = "CONNECTING…"; col = AMBER; }
            else if (n.ssid.equals(failedSsid) && !n.connected) { tag = "WRONG PASSWORD"; col = RED; }
            else if (n.connected) { tag = "CONNECTED"; col = GREEN; }
            else if (n.disabled) { tag = "AUTO-CONNECT OFF"; }
            else tag = n.hasCfg ? "SAVED" : "ADDED HERE";
            LinearLayout r = row(n.ssid, tag, col, n.fav, 84);
            r.setOnClickListener(v -> openNetMenu(n));
            netList.addView(r);
        }
        if (focusIdx >= 0 && focusIdx < netList.getChildCount()) netList.getChildAt(focusIdx).requestFocus();
    }

    // ---------------------------------------------------------------- overlays

    private void openOverlay(View card, float widthMock, float topMock) {
        lastFocus = getCurrentFocus();
        overlay.removeAllViews();
        View dim = new View(this);
        dim.setBackgroundColor(0xD1050710);
        overlay.addView(dim, match());
        card.setBackground(box(0xFF0E1620, 0x24FFFFFF, 1, 36));
        if (compact) {
            // Full width less a margin, and scrollable so the keyboard never hides the buttons.
            card.setPadding(u(36), u(36), u(36), u(36));
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            sv.setClipToPadding(false);
            sv.setPadding(u(24), u(56), u(24), u(40));
            sv.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            overlay.addView(sv, match());
        } else {
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(u(widthMock), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            p.topMargin = u(topMock);
            card.setPadding(u(48), u(40), u(48), u(40));
            overlay.addView(card, p);
        }
        overlay.setVisibility(View.VISIBLE);
        overlay.setAlpha(0f);
        overlay.animate().alpha(1f).setDuration(160).start();
    }

    private void closeOverlay() {
        if (addOpen) { addOpen = false; restoreLocation(); }
        overlay.setVisibility(View.GONE);
        overlay.removeAllViews();
        if (lastFocus != null && lastFocus.isAttachedToWindow()) lastFocus.requestFocus();
        else if (screen == HOME) focusFirst(homeL);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    private void cardTitle(LinearLayout c, String title, String sub) {
        c.addView(tx(title, 44, TEXT, fLight));
        if (sub != null && !sub.isEmpty()) {
            TextView t = tx(sub, 24, MUTED, fLight);
            t.setLineSpacing(u(4), 1f);
            c.addView(t, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8));
        }
    }

    private LinearLayout menuRow(String text, String sub, int color) {
        LinearLayout r = row(text, sub == null ? "" : sub, MUTED, false, 84);
        ((TextView) r.getChildAt(1)).setTextColor(color);
        ((ViewGroup.MarginLayoutParams) r.getChildAt(0).getLayoutParams()).width = u(0);
        return r;
    }

    private TextView body(String text) {
        TextView t = tx(text, 28, TEXT, fLight);
        t.setLineSpacing(u(8), 1f);
        return t;
    }

    private void openNetMenu(final Net n) {
        LinearLayout c = card();
        cardTitle(c, n.ssid, (n.connected ? "Connected" : "Saved") + (n.hasCfg || modern() ? "" : " · added here"));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, u(20), 0, 0);
        LinearLayout first;
        if (modern()) {
            // Android decides which network to join; its Wi-Fi panel is where to switch or disconnect.
            first = menuRow(n.connected ? "Disconnect or switch" : "Connect", "Android", TEXT);
            first.setOnClickListener(v -> { closeOverlay(); openWifiPanel(); });
        } else if (n.connected) {
            first = menuRow("Disconnect", null, TEXT);
            first.setOnClickListener(v -> { closeOverlay(); wm.disconnect(); banner("Disconnected", RED, 2500); });
        } else {
            first = menuRow("Connect", null, TEXT);
            first.setOnClickListener(v -> { closeOverlay(); connectSaved(n); });
        }
        col.addView(first);
        LinearLayout pw = menuRow("Change password", null, TEXT);
        pw.setOnClickListener(v -> openPassword(n.ssid, "WPA2"));
        col.addView(pw);
        LinearLayout fav = menuRow(n.fav ? "Remove from favourites" : "Add to favourites", "★", TEXT);
        fav.setOnClickListener(v -> { toggleFav(n.ssid); closeOverlay(); renderNetworks(); });
        col.addView(fav);
        if (n.hasCfg) {
            LinearLayout au = menuRow(n.disabled ? "Allow auto-connecting" : "Stop auto-connecting", null, TEXT);
            au.setOnClickListener(v -> { setAuto(n); closeOverlay(); renderNetworks(); });
            col.addView(au);
        }
        LinearLayout det = menuRow("Network details", null, TEXT);
        det.setOnClickListener(v -> openDetails(n));
        col.addView(det);
        LinearLayout fg = menuRow("Forget this network", null, RED);
        fg.setOnClickListener(v -> openForget(n));
        col.addView(fg);
        c.addView(col);
        openOverlay(c, 760, 80);
        first.requestFocus();
    }

    private void openDetails(Net n) {
        LinearLayout c = card();
        cardTitle(c, n.ssid, "Network details");
        String text = (modern() ? "" : "Saved on " + here() + ": " + (n.hasCfg ? "yes" : "added here only") + "\n"
                + "Auto-connect: " + (n.disabled ? "off" : "on") + "\n")
                + "Favourite: " + (n.fav ? "yes" : "no") + "\n"
                + (n.connected ? "Status: connected\n" : "Status: not connected\n");
        for (ScanResult r : scan) {
            if (n.ssid.equals(r.SSID)) {
                text += "Signal: " + r.level + " dBm (" + word(r.level) + ")\nBand: " + (r.frequency > 4000 ? "5 GHz" : "2.4 GHz")
                        + ", channel " + channel(r.frequency) + "\nSecurity: " + security(r.capabilities) + "\n";
                break;
            }
        }
        c.addView(body(text), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24));
        TextView close = pill("Close");
        close.setOnClickListener(v -> closeOverlay());
        c.addView(close, lin(ViewGroup.LayoutParams.WRAP_CONTENT, u(72), 30));
        openOverlay(c, 760, 160);
        close.requestFocus();
    }

    /**
     * The Ethernet card: what the cable is doing and its addresses. Nothing here can cut the connection; IP settings
     * (DHCP or static, proxy) live in Android's network settings, which an app may not change.
     */
    private void openEthernet() {
        Connection.Addr a = link.eth;
        LinearLayout c = card();
        String sub = !link.ethernetUp ? "No cable, or the router is not answering"
                : link.wired() ? "Connected by cable and in use"
                : "Connected by cable; Android is using Wi-Fi for now";
        cardTitle(c, "Ethernet", sub);
        StringBuilder t = new StringBuilder();
        if (link.ethernetUp) {
            t.append("IP address: ").append(a.ip).append('\n');
            t.append("Gateway: ").append(a.gateway).append('\n');
            t.append("DNS: ").append(a.dns).append('\n');
            if (link.ethDhcp != null) t.append("Address from: ").append(link.ethDhcp ? "the router (DHCP)" : "set by hand (static)").append('\n');
            String sp = NetRules.speedText(link.ethSpeed);
            if (!sp.isEmpty()) t.append("Link speed: ").append(sp).append('\n');
        } else {
            t.append("Plug the cable into the router and into ").append(here()).append(".\nThe light by the port should come on, then the address appears here.\n");
        }
        if (!link.ethIface.isEmpty()) t.append("Port: ").append(link.ethIface).append('\n');
        if (!link.ethMac.isEmpty()) t.append("MAC address: ").append(link.ethMac).append('\n');
        c.addView(body(t.toString().trim()), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24));
        TextView settings = pill("IP settings…");
        settings.setOnClickListener(v -> { closeOverlay(); openNetworkSettings(); });
        TextView close = pill("Close");
        close.setOnClickListener(v -> closeOverlay());
        c.addView(buttons(settings, close), lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 30));
        TextView note = tx("Android's network settings choose DHCP or a fixed address, and the proxy.", 22, MUTED, fLight);
        c.addView(note, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 22));
        openOverlay(c, 800, 140);
        close.requestFocus();
    }

    private void openForget(final Net n) {
        LinearLayout c = card();
        cardTitle(c, "Forget " + n.ssid + "?", modern()
                ? "It leaves this list. Android keeps its own copy of the password: its Wi-Fi settings open so you can remove it there too."
                : "The password is removed from " + here() + ". You will need it again to rejoin.");
        TextView yes = pill("Forget", RED);
        TextView no = pill("Cancel");
        c.addView(buttons(yes, no), lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 40));
        no.setOnClickListener(v -> closeOverlay());
        yes.setOnClickListener(v -> { closeOverlay(); forget(n); });
        openOverlay(c, 800, 240);
        no.requestFocus();
    }

    private void openMore() {
        LinearLayout c = card();
        cardTitle(c, "More", null);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, u(20), 0, 0);
        final boolean on = wm != null && wm.isWifiEnabled();
        LinearLayout wifi = menuRow("Wi-Fi", on ? "ON" : "OFF", on ? GREEN : RED);
        wifi.setOnClickListener(v -> { closeOverlay(); toggleWifi(); });
        col.addView(wifi);
        if (!modern()) {
            // Android 10 and later ignore these from an app; the Wi-Fi panel (the row above) does both.
            LinearLayout rec = menuRow("Reconnect", null, TEXT);
            rec.setOnClickListener(v -> { closeOverlay(); if (wm.reconnect()) banner("Reconnecting…", AMBER, 3000); });
            col.addView(rec);
            final LinearLayout dis = menuRow("Disconnect", null, TEXT);
            dis.setOnClickListener(v -> {
                if (!disconnectArmed) {
                    disconnectArmed = true;
                    ((TextView) dis.getChildAt(1)).setText("Press again to confirm");
                    handler.postDelayed(() -> disconnectArmed = false, 4000);
                    return;
                }
                disconnectArmed = false;
                closeOverlay();
                wm.disconnect();
                banner("Disconnected", RED, 2500);
            });
            col.addView(dis);
        }
        if (link.ethernetPresent) {
            LinearLayout eth = menuRow("Ethernet", link.ethernetUp ? "CONNECTED" : "NO CABLE", link.ethernetUp ? GREEN : MUTED);
            eth.setOnClickListener(v -> openEthernet());
            col.addView(eth);
        }
        LinearLayout ip = menuRow("IP address and proxy…", "Android settings", TEXT);
        ip.setOnClickListener(v -> { closeOverlay(); if (link.wired()) openNetworkSettings(); else openSystemWifi(); });
        col.addView(ip);
        LinearLayout all = menuRow("All Wi-Fi networks…", "Android settings", TEXT);
        all.setOnClickListener(v -> { closeOverlay(); openSystemWifi(); });
        col.addView(all);
        c.addView(col);
        TextView note = tx("Android's own page lists every network and has the advanced options.", 22, MUTED, fLight);
        c.addView(note, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 22));
        openOverlay(c, 760, 110);
        wifi.requestFocus();
    }

    /** Starts the first of these settings screens the device has. */
    private boolean openSettings(String... actions) {
        for (String a : actions) {
            try {
                startActivity(new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (ActivityNotFoundException | SecurityException ignored) { }
        }
        toast("Not available on " + here());
        return false;
    }

    private void openSystemWifi() { openSettings(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS); }

    /**
     * Where Ethernet's IP settings live: Android TV's network page is its Wi-Fi settings page (it lists Ethernet too);
     * on a phone or tablet the "Network and internet" page.
     */
    private void openNetworkSettings() {
        if (tv) openSettings(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS);
        else openSettings(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS);
    }

    /** Android 10 and later: the Wi-Fi panel slides up over the app (on/off, networks, connect); else the full page. */
    private void openWifiPanel() {
        if (modern()) openSettings(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS);
        else openSystemWifi();
    }

    // ---------------------------------------------------------------- password and manual entry

    private EditText field(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0x66F2F5F8);
        e.setTextColor(TEXT);
        e.setTypeface(fLight);
        e.setTextSize(TypedValue.COMPLEX_UNIT_PX, 36 * s);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setInputType(password ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD) : InputType.TYPE_CLASS_TEXT);
        e.setPadding(u(28), 0, u(28), 0);
        final GradientDrawable bg = box(0x0DFFFFFF, 0x2EFFFFFF, 1, 20);
        e.setBackground(bg);
        e.setOnFocusChangeListener((v, f) -> {
            bg.setColor(f ? 0x1AFFFFFF : 0x0DFFFFFF);
            bg.setStroke(Math.max(1, u(f ? 3 : 1)), f ? FOCUS : 0x2EFFFFFF);
        });
        e.setLayoutParams(lin(ViewGroup.LayoutParams.MATCH_PARENT, u(84), 10));
        return e;
    }

    private void openPassword(final String ssid, final String sec) {
        LinearLayout c = card();
        cardTitle(c, "Password for " + ssid, "Enter it exactly as set on your router.");
        c.addView(label("Password"), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 30));
        final EditText pass = field("Password", true);
        c.addView(pass);
        final TextView show = pill("Show password");
        show.setOnClickListener(v -> {
            // Compare the whole variation, not one bit: PASSWORD (0x80) is contained in VISIBLE_PASSWORD (0x90), so a
            // bit test said "visible" in both states and this button never changed anything.
            boolean visible = (pass.getInputType() & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
            pass.setInputType(InputType.TYPE_CLASS_TEXT | (visible ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
            pass.setTypeface(fLight);
            pass.setSelection(pass.length());
            show.setText(visible ? "Show password" : "Hide password");
        });
        c.addView(show, lin(ViewGroup.LayoutParams.WRAP_CONTENT, u(72), 20));
        TextView go = pill("Connect");
        TextView no = pill("Cancel");
        c.addView(buttons(go, no), lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 30));
        no.setOnClickListener(v -> closeOverlay());
        go.setOnClickListener(v -> {
            String p = pass.getText().toString();
            if (p.length() < 8) { toast("A WPA password is 8 to 63 characters."); return; }
            closeOverlay();
            join(ssid, sec, p, false);
        });
        openOverlay(c, 900, 150);
        pass.requestFocus();
    }

    private boolean manualOpenNet, manualHidden;

    private void openManual() {
        manualOpenNet = false;
        manualHidden = false;
        LinearLayout c = card();
        cardTitle(c, "Type a network", "Type the name exactly as it appears on your router.");
        c.addView(label("Network name"), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 26));
        final EditText name = field("Network name", false);
        c.addView(name);
        c.addView(label("Password"), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));
        final EditText pass = field("Password", false);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        pass.setTypeface(fLight);
        c.addView(pass);
        final TextView sec = pill("Security: WPA / WPA2");
        final TextView hid = pill("Hidden network: off");
        sec.setOnClickListener(v -> {
            manualOpenNet = !manualOpenNet;
            sec.setText(manualOpenNet ? "Security: Open" : "Security: WPA / WPA2");
            pass.setVisibility(manualOpenNet ? View.GONE : View.VISIBLE);
        });
        hid.setOnClickListener(v -> { manualHidden = !manualHidden; hid.setText("Hidden network: " + (manualHidden ? "on" : "off")); });
        c.addView(buttons(sec, hid), lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24));
        TextView go = pill("Save and connect");
        TextView no = pill("Cancel");
        c.addView(buttons(go, no), lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 30));
        no.setOnClickListener(v -> closeOverlay());
        go.setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            String p = pass.getText().toString();
            if (n.isEmpty()) { toast("Enter the network name."); return; }
            if (!manualOpenNet && (p.length() < 8 || p.length() > 63)) { toast("A WPA password is 8 to 63 characters."); return; }
            closeOverlay();
            join(n, manualOpenNet ? "Open" : "WPA2", manualOpenNet ? null : p, manualHidden);
        });
        openOverlay(c, 900, 60);
        name.requestFocus();
    }

    // ---------------------------------------------------------------- add network: nearby list

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("deprecation")
    private boolean locationOn() {
        try {
            return Settings.Secure.getInt(getContentResolver(), Settings.Secure.LOCATION_MODE, 0) != Settings.Secure.LOCATION_MODE_OFF;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Switches location on for the scan if the app may write secure settings; remembers the old mode. */
    @SuppressWarnings("deprecation")
    private boolean ensureLocation() {
        if (locationOn()) return true;
        if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false;
        try {
            savedLocationMode = Settings.Secure.getInt(getContentResolver(), Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF);
            Settings.Secure.putInt(getContentResolver(), Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_HIGH_ACCURACY);
            weTurnedLocationOn = true;
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private void restoreLocation() {
        if (!weTurnedLocationOn) return;
        weTurnedLocationOn = false;
        try {
            Settings.Secure.putInt(getContentResolver(), Settings.Secure.LOCATION_MODE, savedLocationMode < 0 ? Settings.Secure.LOCATION_MODE_OFF : savedLocationMode);
        } catch (SecurityException ignored) { }
    }

    private void openAdd() {
        if (wm == null) { toast("This device has no Wi-Fi."); return; }
        LinearLayout c = card();
        cardTitle(c, "Add a network", "Choose a network around you.");
        addMsg = tx("", 26, MUTED, fLight);
        addMsg.setLineSpacing(u(6), 1f);
        c.addView(addMsg, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 18));
        addLocation = pill("Location settings");
        addLocation.setVisibility(View.GONE);
        addLocation.setOnClickListener(v -> openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        c.addView(addLocation, lin(ViewGroup.LayoutParams.WRAP_CONTENT, u(72), 16));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setNestedScrollingEnabled(true);
        addList = new LinearLayout(this);
        addList.setOrientation(LinearLayout.VERTICAL);
        addList.setPadding(u(6), u(2), u(6), u(6));
        sv.addView(addList);
        c.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(compact ? 600 : 440)));
        TextView rescan = pill("Rescan");
        rescan.setOnClickListener(v -> startScanning());
        TextView typed = pill("Type a name…");
        typed.setOnClickListener(v -> { addOpen = false; restoreLocation(); openManual(); });
        TextView cancel = pill("Cancel");
        cancel.setOnClickListener(v -> closeOverlay());
        c.addView(buttons(rescan, typed, cancel), lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24));
        addOpen = true;
        addFocused = false;
        openOverlay(c, 1000, 50);
        rescan.requestFocus();
        startScanning();
        renderAddList();
    }

    @SuppressWarnings("deprecation")
    private void startScanning() {
        if (!hasLocationPermission()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC);
            renderAddList();
            return;
        }
        if (!ensureLocation()) { renderAddList(); return; }
        scanning = true;
        boolean ok = false;
        try { ok = wm.startScan(); } catch (SecurityException ignored) { }
        // Phones allow four scans in two minutes: a refused scan still shows the last results.
        if (!ok) scanning = false;
        readScan();
        renderAddList();
    }

    private void readScan() {
        List<ScanResult> r = null;
        try {
            if (hasLocationPermission() && locationOn()) r = wm.getScanResults();
        } catch (SecurityException ignored) { }
        scan = r == null ? new ArrayList<ScanResult>() : r;
    }

    private static String security(String caps) {
        if (caps == null) return "Open";
        String c = caps.toUpperCase(Locale.ROOT);
        if (c.contains("SAE") && !c.contains("PSK")) return "WPA3";
        if (c.contains("OWE")) return "Open";
        if (c.contains("WPA2") || c.contains("RSN")) return "WPA2";
        if (c.contains("WPA")) return "WPA";
        if (c.contains("WEP")) return "WEP";
        return "Open";
    }

    private void renderAddList() {
        if (addList == null || !addOpen) return;
        int focusIdx = -1;
        for (int i = 0; i < addList.getChildCount(); i++) if (addList.getChildAt(i).hasFocus()) focusIdx = i;
        addList.removeAllViews();
        addLocation.setVisibility(View.GONE);
        if (!hasLocationPermission()) {
            addMsg.setText("Allow location access in the box that appears so Android can list nearby networks. Nothing is sent anywhere.");
            return;
        }
        if (!locationOn()) {
            addMsg.setText("Android only lists nearby networks while location is on. Turn location on in Android settings, or choose Type a name.");
            addLocation.setVisibility(View.VISIBLE);
            return;
        }
        // strongest access point per name, hide blank names
        Map<String, ScanResult> best = new HashMap<>();
        for (ScanResult r : scan) {
            if (r.SSID == null || r.SSID.isEmpty()) continue;
            ScanResult o = best.get(r.SSID);
            if (o == null || o.level < r.level) best.put(r.SSID, r);
        }
        List<ScanResult> list = new ArrayList<>(best.values());
        Collections.sort(list, (a, b2) -> {
            int la = WifiManager.calculateSignalLevel(a.level, 5), lb = WifiManager.calculateSignalLevel(b2.level, 5);
            if (la != lb) return lb - la;
            return a.SSID.compareToIgnoreCase(b2.SSID);
        });
        addMsg.setText(scanning ? "Scanning…" : list.isEmpty() ? "No networks found. Choose Rescan." : list.size() + " networks found");
        final Set<String> known = new HashSet<>();
        for (Net n : nets()) known.add(n.ssid);
        for (final ScanResult r : list) {
            final String sec = security(r.capabilities);
            String tag = sec + " · " + bars(WifiManager.calculateSignalLevel(r.level, 5));
            LinearLayout row = row(r.SSID, known.contains(r.SSID) ? "SAVED" : tag, known.contains(r.SSID) ? MUTED : TEXT, false, 84);
            row.setOnClickListener(v -> chooseScanned(r.SSID, sec, known.contains(r.SSID)));
            addList.addView(row);
        }
        if (focusIdx >= 0 && focusIdx < addList.getChildCount()) addList.getChildAt(focusIdx).requestFocus();
        else if (addList.getChildCount() > 0 && !addFocused) { addFocused = true; addList.getChildAt(0).requestFocus(); }
    }

    private static String bars(int level) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) b.append(i < level ? '▮' : '▯');
        return b.toString();
    }

    private void chooseScanned(String ssid, String sec, boolean saved) {
        addOpen = false;
        restoreLocation();
        if (saved) {
            closeOverlay();
            Net n = new Net();
            n.ssid = ssid; n.netId = configuredId(ssid); n.hasCfg = n.netId >= 0; n.saved = true;
            connectSaved(n);
        } else if ("Open".equals(sec)) {
            closeOverlay();
            join(ssid, "Open", null, false);
        } else if ("WPA3".equals(sec) && !modern()) {
            closeOverlay();
            toast("This network is WPA3 only, which Android 9 cannot join. Set the router to WPA2 or WPA2/WPA3 mixed.");
        } else {
            openPassword(ssid, sec);
        }
    }

    // ---------------------------------------------------------------- connecting

    @SuppressWarnings("deprecation")
    private int configuredId(String ssid) {
        for (WifiConfiguration c : configs()) if (("\"" + ssid + "\"").equals(c.SSID)) return c.networkId;
        return -1;
    }

    @SuppressWarnings("deprecation")
    private void connectSaved(Net n) {
        if (modern()) { openWifiPanel(); return; }
        int id = n.netId >= 0 ? n.netId : configuredId(n.ssid);
        if (id < 0) { openPassword(n.ssid, "WPA2"); return; }
        startPending(n.ssid, false);
        wm.disconnect();
        wm.enableNetwork(id, true);
        wm.reconnect();
    }

    private void startPending(String ssid, boolean created) {
        pendingSsid = ssid;
        pendingSince = System.currentTimeMillis();
        pendingCreated = created;
        pendingSawDown = false;
        failedSsid = null;
        banner("Connecting to " + ssid + "…", AMBER, 0);
        renderNetworks();
    }

    private void remember(String ssid) {
        mine.add(ssid);
        prefs.edit().putStringSet("mine", new HashSet<>(mine)).apply();
    }

    @SuppressWarnings("deprecation")
    private void join(String ssid, String sec, String pass, boolean hidden) {
        if (modern()) { joinModern(ssid, sec, pass, hidden); return; }
        WifiConfiguration c = new WifiConfiguration();
        c.SSID = "\"" + ssid + "\"";
        c.hiddenSSID = hidden;
        if (pass == null) {
            c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        } else if ("WEP".equals(sec)) {
            c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
            c.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.WEP40);
            c.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.WEP104);
            c.wepKeys[0] = "\"" + pass + "\"";
            c.wepTxKeyIndex = 0;
        } else {
            c.preSharedKey = "\"" + pass + "\"";
        }
        int existing = configuredId(ssid);
        int id;
        if (existing >= 0) { c.networkId = existing; id = wm.updateNetwork(c); } else id = wm.addNetwork(c);
        if (id < 0) { toast("Android would not save this network."); return; }
        wm.saveConfiguration();
        remember(ssid);
        startPending(ssid, existing < 0);
        wm.disconnect();
        wm.enableNetwork(id, true);
        wm.reconnect();
    }

    /**
     * Android 10 and later. Android 11+: its own "Save this network?" dialog, which saves it like one added in
     * Settings (onActivityResult reports back). Android 10: a network suggestion, which Android joins when it sees fit.
     */
    @TargetApi(Build.VERSION_CODES.Q)
    private void joinModern(String ssid, String sec, String pass, boolean hidden) {
        if ("WEP".equals(sec)) {
            toast("Android no longer lets apps add WEP networks. Add it in Android's Wi-Fi settings.");
            openSystemWifi();
            return;
        }
        WifiNetworkSuggestion.Builder b = new WifiNetworkSuggestion.Builder().setSsid(ssid);
        if (pass != null) {
            if ("WPA3".equals(sec)) b.setWpa3Passphrase(pass); else b.setWpa2Passphrase(pass);
        }
        if (hidden) b.setIsHiddenSsid(true);
        ArrayList<WifiNetworkSuggestion> list = new ArrayList<>();
        try {
            list.add(b.build());
        } catch (IllegalArgumentException e) {
            toast("Android would not accept this network: " + e.getMessage());
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                pendingAdd = ssid;
                startActivityForResult(new Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
                        .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, list), REQ_ADD);
                return;
            } catch (ActivityNotFoundException ignored) {
                pendingAdd = null;
            }
        }
        int r = wm.addNetworkSuggestions(list);
        if (r == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS || r == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE) {
            remember(ssid);
            banner("Passed to Android: it joins " + ssid + " when it is in range. Allow it if a notification asks.", GREEN, 6000);
            renderNetworks();
        } else {
            toast("Android would not save this network.");
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_ADD || pendingAdd == null) return;
        String ssid = pendingAdd;
        pendingAdd = null;
        boolean ok = false;
        if (result == RESULT_OK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            List<Integer> codes = data == null ? null : data.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST);
            ok = codes == null || codes.isEmpty() || codes.get(0) == Settings.ADD_WIFI_RESULT_SUCCESS
                    || codes.get(0) == Settings.ADD_WIFI_RESULT_ALREADY_EXISTS;
        }
        if (ok) {
            remember(ssid);
            banner("Saved " + ssid + ". Android joins it when it is in range.", GREEN, 5000);
        } else {
            banner(ssid + " was not saved", MUTED, 3500);
        }
        renderNetworks();
    }

    @SuppressWarnings("deprecation")
    private void onAuthFailed() {
        if (pendingSsid == null || modern()) return;
        String x = pendingSsid;
        int id = configuredId(x);
        if (pendingCreated && id >= 0) { wm.removeNetwork(id); wm.saveConfiguration(); }
        pendingSsid = null;
        failedSsid = x;
        banner("Wrong password for " + x, RED, 6000);
        renderNetworks();
    }

    private void toggleFav(String ssid) {
        if (!favs.remove(ssid)) favs.add(ssid);
        prefs.edit().putStringSet("favs", new HashSet<>(favs)).apply();
    }

    @SuppressWarnings("deprecation")
    private void setAuto(Net n) {
        int id = n.netId >= 0 ? n.netId : configuredId(n.ssid);
        if (id < 0) return;
        if (n.disabled) wm.enableNetwork(id, false); else wm.disableNetwork(id);
        wm.saveConfiguration();
    }

    @SuppressWarnings("deprecation")
    private void forget(Net n) {
        if (modern()) {
            forgetSuggestion(n.ssid);
            dropLocal(n.ssid);
            banner("Removed " + n.ssid + " from this list", AMBER, 3500);
            renderNetworks();
            openSystemWifi();
            return;
        }
        int id = n.netId >= 0 ? n.netId : configuredId(n.ssid);
        boolean ok = id >= 0 && wm.removeNetwork(id);
        if (ok) wm.saveConfiguration();
        dropLocal(n.ssid);
        banner(ok || id < 0 ? "Forgot " + n.ssid : "Android would not remove it. Use All Wi-Fi networks in More.", ok || id < 0 ? AMBER : RED, 3500);
        renderNetworks();
        if (screen == HOME) focusFirst(netList.getChildCount() > 0 ? netList : homeL);
    }

    private void dropLocal(String ssid) {
        mine.remove(ssid);
        favs.remove(ssid);
        prefs.edit().putStringSet("mine", new HashSet<>(mine)).putStringSet("favs", new HashSet<>(favs)).apply();
        if (ssid.equals(failedSsid)) failedSsid = null;
    }

    /** Android 10: withdraws a suggestion made here (Android 11+ saved it as an ordinary network instead). */
    @TargetApi(Build.VERSION_CODES.Q)
    private void forgetSuggestion(String ssid) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                List<WifiNetworkSuggestion> mineHere = wm.getNetworkSuggestions();
                List<WifiNetworkSuggestion> drop = new ArrayList<>();
                for (WifiNetworkSuggestion w : mineHere) if (ssid.equals(unquote(w.getSsid()))) drop.add(w);
                if (!drop.isEmpty()) wm.removeNetworkSuggestions(drop);
            } catch (RuntimeException ignored) { }
            return;
        }
        try {
            List<WifiNetworkSuggestion> drop = new ArrayList<>();
            drop.add(new WifiNetworkSuggestion.Builder().setSsid(ssid).build());
            wm.removeNetworkSuggestions(drop);
        } catch (RuntimeException ignored) { }
    }

    @SuppressWarnings("deprecation")
    private void toggleWifi() {
        if (modern() || wm == null) { openWifiPanel(); return; }
        boolean want = !wm.isWifiEnabled();
        boolean ok = false;
        try { ok = wm.setWifiEnabled(want); } catch (SecurityException ignored) { }
        if (!ok) { toast("Android would not switch Wi-Fi here. Opening its Wi-Fi settings."); openSystemWifi(); }
        else banner(want ? "Turning Wi-Fi on…" : "Turning Wi-Fi off…", AMBER, 2500);
    }

    // ---------------------------------------------------------------- statistics

    private ViewGroup buildStats() {
        LinearLayout left = column();
        left.addView(label("Signal · last 10 minutes"));
        graph = new GraphView(this);
        left.addView(graph, lin(ViewGroup.LayoutParams.MATCH_PARENT, u(280), 20));
        LinearLayout chips = new LinearLayout(this);
        bestV = chip(chips, "Best", 0);
        avgV = chip(chips, "Average", compact ? 14 : 20);
        worstV = chip(chips, "Weakest", compact ? 14 : 20);
        left.addView(chips, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));
        TextView hint = tx("Closer to 0 is stronger. Above -67 dBm is good for video.", 22, MUTED, fLight);
        left.addView(hint, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));
        LinearLayout readings = kvGrid(new String[]{"Connected for", "Dropouts", "Received", "Sent", "Link speed", "Channel", "Last speed test", "Router delay"}, tkv, 2, compact ? 40 : 50, 34);
        TextView note = tx("Data counts since " + here() + " started. Signal is recorded while " + here() + " is on and this app is open.", 22, MUTED, fLight);
        note.setLineSpacing(u(6), 1f);
        TextView back = pill("Back");
        back.setTag("back");
        back.setOnClickListener(v -> show(HOME));

        if (compact) {
            LinearLayout col = column();
            col.addView(left, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16));
            col.addView(rule(LINE), lin(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, u(1)), 36));
            col.addView(readings, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 36));
            col.addView(note, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 30));
            col.addView(back, lin(ViewGroup.LayoutParams.WRAP_CONTENT, u(80), 30));
            return page(col);
        }
        FrameLayout l = new FrameLayout(this);
        l.addView(left, at(96, 200, 900, 640));
        l.addView(readings, at(1120, 200, 700, 520));
        l.addView(note, at(1120, 790, 700, -2));
        l.addView(back, at(96, 900, -2, 72));
        return l;
    }

    private TextView chip(LinearLayout parent, String key, float margin) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(u(compact ? 18 : 24), u(20), u(compact ? 18 : 24), u(20));
        c.setBackground(box(0x0DFFFFFF, 0x1AFFFFFF, 1, 20));
        c.addView(label(key));
        TextView v = tx("—", compact ? 36 : 44, TEXT, fExtra);
        v.setSingleLine(true);
        c.addView(v, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMarginStart(u(margin));
        parent.addView(c, p);
        return v;
    }

    private static String duration(long ms) {
        long m = ms / 60000;
        if (m < 1) return "under 1 min";
        if (m < 60) return m + " min";
        return (m / 60) + " h " + (m % 60) + " min";
    }

    private static String bytes(long b) {
        if (b < 0) return "—";
        if (b >= 1L << 30) return String.format(Locale.ROOT, "%.1f GB", b / (double) (1L << 30));
        return (b >> 20) + " MB";
    }

    private void renderStats() {
        long cutoff = System.currentTimeMillis() - 10 * 60 * 1000L;
        List<Integer> v = new ArrayList<>();
        for (int i = 0; i < HISTORY.size(); i++) if (HISTORY_AT.get(i) >= cutoff) v.add(HISTORY.get(i)[0]);
        boolean wired = link.wired();
        // On the cable with Wi-Fi idle there is no radio signal to chart: say so rather than "Collecting signal…".
        graph.empty = wired && wifiState != UP ? "Wired: no radio signal to chart" : "Collecting signal…";
        graph.set(wired && wifiState != UP ? new ArrayList<Integer>() : v);
        if (v.isEmpty() || (wired && wifiState != UP)) { bestV.setText("—"); avgV.setText("—"); worstV.setText("—"); }
        else {
            int best = -200, worst = 0, sum = 0;
            for (int x : v) { best = Math.max(best, x); worst = Math.min(worst, x); sum += x; }
            bestV.setText(best + " dBm");
            avgV.setText(Math.round(sum / (float) v.size()) + " dBm");
            worstV.setText(worst + " dBm");
        }
        long since = prefs.getLong("since", 0);
        setKv(tkv, "Connected for", state == UP && since > 0 ? duration(System.currentTimeMillis() - since) : "—");
        setKv(tkv, "Dropouts", String.valueOf(prefs.getInt("drops", 0)));
        setKv(tkv, "Received", bytes(TrafficStats.getTotalRxBytes()));
        setKv(tkv, "Sent", bytes(TrafficStats.getTotalTxBytes()));
        if (wired) {
            String sp = NetRules.speedText(link.ethSpeed);
            setKv(tkv, "Link speed", sp.isEmpty() ? "—" : sp);
            setKv(tkv, "Channel", "Wired");
        } else {
            WifiInfo info = wm == null ? null : wm.getConnectionInfo();
            boolean up = state == UP && info != null;
            setKv(tkv, "Link speed", up && info.getLinkSpeed() > 0 ? info.getLinkSpeed() + " Mbps" : "—");
            setKv(tkv, "Channel", up && info.getFrequency() > 0 ? channel(info.getFrequency()) + " · " + (info.getFrequency() > 4000 ? "5 GHz" : "2.4 GHz") : "—");
        }
        setKv(tkv, "Last speed test", prefs.getFloat("lastMbps", -1) >= 0 ? Math.round(prefs.getFloat("lastMbps", 0)) + " Mbps" : "—");
        setKv(tkv, "Router delay", prefs.getInt("lastRouter", -1) >= 0 ? prefs.getInt("lastRouter", 0) + " ms" : "—");
    }

    // ---------------------------------------------------------------- speed test

    private boolean hasResult;

    private ViewGroup buildSpeed() {
        FrameLayout ringBox = new FrameLayout(this);
        speedRing = new RingView(this);
        ringBox.addView(speedRing, match());
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        speedBig = tx("—", 130, TEXT, fExtra);
        speedSmall = tx("MBPS DOWNLOAD", 26, MUTED, fReg);
        speedSmall.setLetterSpacing(0.15f);
        speedStatus = tx("", 30, GREEN, fLight);
        c.addView(speedBig, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        c.addView(speedSmall, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8));
        c.addView(speedStatus, lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 22));
        ringBox.addView(c, match());
        LinearLayout col = column();
        col.addView(kvGrid(new String[]{"Router", "DNS lookup", "Internet", "Public IP"}, skv, 2, compact ? 40 : 60, 34));
        col.addView(rule(LINE), lin(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, u(1)), 46));
        col.addView(label("Previous tests"), lin(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 26));
        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(historyBox, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10));
        TextView run = pill("Run again");
        run.setTag("run");
        run.setOnClickListener(v -> runTests());
        TextView back = pill("Back");
        back.setOnClickListener(v -> show(HOME));
        col.addView(buttons(run, back), lin(compact ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 40));

        if (compact) {
            LinearLayout page = column();
            page.addView(ringBox, ringLp());
            page.addView(col, lin(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 36));
            return page(page);
        }
        FrameLayout l = new FrameLayout(this);
        l.addView(ringBox, at(160, 230, 560, 560));
        l.addView(col, at(860, 230, 960, 760));
        return l;
    }

    private void renderSpeedHistory() {
        historyBox.removeAllViews();
        String raw = prefs.getString("tests", "");
        if (raw.isEmpty()) {
            historyBox.addView(tx("No earlier tests.", 28, MUTED, fLight));
            return;
        }
        for (String line : raw.split("\n")) {
            String[] p = line.split("\\|");
            if (p.length < 3) continue;
            LinearLayout r = new LinearLayout(this);
            r.setPadding(0, u(14), 0, u(14));
            TextView a = tx(new SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new Date(Long.parseLong(p[0]))), 28, MUTED, fLight);
            TextView bb = tx(p[1] + " Mbps · " + p[2] + " ms", 28, TEXT, fLight);
            bb.setGravity(Gravity.END);
            r.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(bb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            historyBox.addView(r);
            historyBox.addView(rule(0x14FFFFFF), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, u(1))));
        }
    }

    private void runTests() {
        if (testing) return;
        if (state != UP) { toast("Connect to a network first."); return; }
        testing = true;
        hasResult = false;
        speedStatus.setText("Testing…");
        speedStatus.setTextColor(AMBER);
        speedBig.setText("—");
        speedRing.set(AMBER, 0.05f, false);
        for (String k : new String[]{"Router", "DNS lookup", "Internet", "Public IP"}) setKv(skv, k, "…");
        final String gw = link.shown.gateway;
        new Thread(() -> {
            int router = -1, dnsMs = -1, net = -1;
            String pub = "unavailable";
            try {
                if (!gw.equals("—")) {
                    long t = System.nanoTime();
                    if (InetAddress.getByName(gw).isReachable(1500)) router = (int) ((System.nanoTime() - t) / 1000000);
                }
            } catch (Exception ignored) { }
            try { long t = System.nanoTime(); InetAddress.getByName("www.google.com"); dnsMs = (int) ((System.nanoTime() - t) / 1000000); } catch (Exception ignored) { }
            try {
                long t = System.nanoTime();
                Socket so = new Socket();
                so.connect(new InetSocketAddress("1.1.1.1", 443), 2500);
                so.close();
                net = (int) ((System.nanoTime() - t) / 1000000);
            } catch (Exception ignored) { }
            try {
                HttpURLConnection pc = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
                pc.setConnectTimeout(3000);
                pc.setReadTimeout(3000);
                InputStream pin = pc.getInputStream();
                byte[] pb = new byte[64];
                int pn = pin.read(pb);
                pin.close();
                pub = new String(pb, 0, Math.max(pn, 0)).trim();
            } catch (Exception ignored) { }
            final int fr = router, fd = dnsMs, fn = net;
            final String fp = pub;
            runOnUiThread(() -> {
                setKv(skv, "Router", fr >= 0 ? fr + " ms" : "no reply");
                setKv(skv, "DNS lookup", fd >= 0 ? fd + " ms" : "failed");
                setKv(skv, "Internet", fn >= 0 ? fn + " ms" : "failed");
                setKv(skv, "Public IP", fp);
            });
            double mbps = 0;
            try {
                HttpURLConnection con = (HttpURLConnection) new URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection();
                con.setConnectTimeout(4000);
                con.setReadTimeout(4000);
                InputStream in = con.getInputStream();
                byte[] buf = new byte[65536];
                long bytes = 0, start = System.nanoTime(), lastUi = start;
                int n;
                while ((n = in.read(buf)) > 0) {
                    bytes += n;
                    long now = System.nanoTime();
                    double secs = (now - start) / 1e9;
                    if (now - lastUi > 250_000_000L) {
                        lastUi = now;
                        final double live = bytes * 8 / Math.max(secs, 0.1) / 1e6;
                        final float frac = (float) Math.min(1.0, secs / 6.0);
                        runOnUiThread(() -> { speedBig.setText(String.valueOf(Math.round(live))); speedRing.set(AMBER, Math.max(0.05f, frac), false); });
                    }
                    if (secs > 6) break;
                }
                double secs = (System.nanoTime() - start) / 1e9;
                mbps = bytes * 8 / Math.max(secs, 0.1) / 1e6;
                in.close();
                con.disconnect();
            } catch (Exception ignored) { mbps = -1; }
            final double fm = mbps;
            final int frr = router, fnn = net;
            runOnUiThread(() -> {
                testing = false;
                hasResult = true;
                if (fm < 0) {
                    speedBig.setText("—");
                    speedStatus.setText("Test failed");
                    speedStatus.setTextColor(RED);
                    speedRing.set(RED, 0f, false);
                } else {
                    speedBig.setText(String.valueOf(Math.round(fm)));
                    speedStatus.setText("Done");
                    speedStatus.setTextColor(GREEN);
                    speedRing.set(GREEN, Math.min(1f, (float) (fm / 150.0)), false);
                    String old = prefs.getString("tests", "");
                    String line = System.currentTimeMillis() + "|" + Math.round(fm) + "|" + (fnn >= 0 ? fnn : 0);
                    String[] olds = old.isEmpty() ? new String[0] : old.split("\n");
                    StringBuilder sb = new StringBuilder(line);
                    for (int i = 0; i < Math.min(2, olds.length); i++) sb.append('\n').append(olds[i]);
                    prefs.edit().putString("tests", sb.toString()).putFloat("lastMbps", (float) fm).putInt("lastRouter", frr).apply();
                    renderSpeedHistory();
                }
            });
        }).start();
    }

    // ---------------------------------------------------------------- custom views

    /** Ring with a coloured arc; can sweep round while connecting. */
    private class RingView extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float fraction;
        private float rotation;
        private int color = RED;
        private boolean sweeping;
        private ValueAnimator spin;
        private ValueAnimator grow;

        RingView(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            track.setColor(0x14FFFFFF);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
        }

        void set(int c, float frac, boolean sweep) {
            if (c != color) { color = c; invalidate(); }
            if (Math.abs(frac - fraction) > 0.005f) {
                if (grow != null) grow.cancel();
                grow = ValueAnimator.ofFloat(fraction, frac);
                grow.setDuration(400);
                grow.addUpdateListener(a -> { fraction = (Float) a.getAnimatedValue(); invalidate(); });
                grow.start();
            }
            if (sweep != sweeping) {
                sweeping = sweep;
                if (spin != null) spin.cancel();
                if (sweep) {
                    spin = ValueAnimator.ofFloat(0f, 360f);
                    spin.setDuration(1400);
                    spin.setInterpolator(new LinearInterpolator());
                    spin.setRepeatCount(ValueAnimator.INFINITE);
                    spin.addUpdateListener(a -> { rotation = (Float) a.getAnimatedValue(); invalidate(); });
                    spin.start();
                } else { rotation = 0; invalidate(); }
            }
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (spin != null) spin.cancel();
        }

        @Override protected void onDraw(Canvas c) {
            float w = Math.min(getWidth(), getHeight()), sw = w * 14f / 560f;
            float dx = (getWidth() - w) / 2f, dy = (getHeight() - w) / 2f;
            track.setStrokeWidth(sw);
            arc.setStrokeWidth(sw);
            arc.setColor(color);
            RectF r = new RectF(dx + sw, dy + sw, dx + w - sw, dy + w - sw);
            c.drawArc(r, 0, 360, false, track);
            if (fraction > 0) c.drawArc(r, -90 + rotation, 360f * fraction, false, arc);
        }
    }

    /** Signal graph with a soft fill under the line. */
    private class GraphView extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private List<Integer> data = new ArrayList<>();
        String empty = "Collecting signal…";

        GraphView(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setColor(GREEN);
            line.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL);
            grid.setColor(0x12FFFFFF);
            txt.setColor(MUTED);
            txt.setTypeface(fLight);
        }

        void set(List<Integer> d) { data = new ArrayList<>(d); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            line.setStrokeWidth(Math.max(2f, 3f * s));
            txt.setTextSize(24f * s);
            for (int i = 1; i <= 3; i++) c.drawLine(0, h * i / 4f, w, h * i / 4f, grid);
            if (data.size() < 2) {
                c.drawText(empty, 0, h / 2, txt);
                return;
            }
            fill.setShader(new LinearGradient(0, 0, 0, h, 0x484ADE80, 0x004ADE80, Shader.TileMode.CLAMP));
            Path p = new Path(), a = new Path();
            for (int i = 0; i < data.size(); i++) {
                float x = w * i / (float) (data.size() - 1);
                float t = (Math.max(-95, Math.min(-35, data.get(i))) + 95) / 60f;
                float y = h - 6 - t * (h - 12);
                if (i == 0) { p.moveTo(x, y); a.moveTo(x, h); a.lineTo(x, y); } else { p.lineTo(x, y); a.lineTo(x, y); }
            }
            a.lineTo(w, h);
            a.close();
            c.drawPath(a, fill);
            c.drawPath(p, line);
        }
    }
}
