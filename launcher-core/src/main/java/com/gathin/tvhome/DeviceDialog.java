package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * hdmi_status: the options dialog behind the gear button under an HDMI tile. Four tabs:
 * Info (what the TV reports over HDMI-CEC), Look (name, icon and colour), Picture and sound (shortcuts that open Sony's
 * own screens on this input) and Control (open on start, and HDMI Control for an Android stick). Built from views in code,
 * so it adds no layout files; left and right move between the tabs and the page, back closes it.
 */
final class DeviceDialog {
    interface Host {
        /** The person's choices changed: Home builds its tiles again. */
        void onLooksChanged();

    }

    private static final int INK = 0xFFE5E7EB, MUTED = 0xFF9AA3B2, FAINT = 0xFF7C8696, GREEN = 0xFF4ADE80;

    private final Activity act;
    private final String inputId;
    private final HdmiStatus status;
    private final Host host;
    private final float d;
    private final Dialog dialog;
    private final LinearLayout page;
    private final List<TextView> tabs = new ArrayList<>();
    private final FrameLayout pageHolder;
    private int current = -1;
    /** The title block's name and glyph, refreshed when the Look tab changes them. */
    private TextView headName;
    private ImageView headIcon;
    /** The tile as the configuration and the device make it, before the person's own choices. */
    private final InputTiles.Spec base;

    DeviceDialog(Activity act, String inputId, HdmiStatus status, InputTiles.Spec base, Host host) {
        this.act = act;
        this.inputId = inputId;
        this.status = status;
        this.base = base;
        this.host = host;
        this.d = act.getResources().getDisplayMetrics().density;
        dialog = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }

        FrameLayout root = new FrameLayout(act);
        int sw = act.getResources().getDisplayMetrics().widthPixels, sh = act.getResources().getDisplayMetrics().heightPixels;
        int mw = Math.min((int) (810 * d), sw - (int) (40 * d)), mh = Math.min((int) (392 * d), sh - (int) (40 * d));
        LinearLayout modal = new LinearLayout(act);
        modal.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF7161A22);
        bg.setCornerRadius(22 * d);
        bg.setStroke(Math.max(1, (int) d), 0x24FFFFFF);
        modal.setBackground(bg);
        modal.setClipToOutline(true);
        root.addView(modal, new FrameLayout.LayoutParams(mw, mh, Gravity.CENTER));

        // Left: who this is, and the tabs.
        LinearLayout side = new LinearLayout(act);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackgroundColor(0x09FFFFFF);
        side.setPadding(px(17), px(22), px(17), px(16));
        modal.addView(side, new LinearLayout.LayoutParams(px(215), ViewGroup.LayoutParams.MATCH_PARENT));
        side.addView(header());
        String[] names = {"Info", "Look", "Control"};
        int[] icons = {R.drawable.ic_tab_info, R.drawable.ic_tab_look, R.drawable.ic_tab_control};
        for (int i = 0; i < names.length; i++) side.addView(tab(i, names[i], icons[i]));
        TextView hint = text("Back closes\nUp / Down changes tab", 9.5f, FAINT, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
        hp.topMargin = px(12);
        side.addView(hint, hp);

        // Right: the page.
        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        pageHolder = new FrameLayout(act);
        page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(px(28), px(22), px(28), px(22));
        pageHolder.addView(page, new FrameLayout.LayoutParams(-1, -2));
        scroll.addView(pageHolder, new ViewGroup.LayoutParams(-1, -2));
        modal.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1f));

        dialog.setContentView(root);
        dialog.setOnShowListener(x -> tabs.get(0).requestFocus());
    }

    void show() {
        dialog.show();
    }

    // ------------------------------------------------------------------------------------------ chrome

    private int px(float dp) {
        return Math.round(dp * d);
    }

    private TextView text(String s, float sp, int colour, boolean bold) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(UiFont.get(act, bold ? R.string.font_bold : R.string.font_medium));
        return t;
    }

    private View header() {
        LinearLayout h = new LinearLayout(act);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(0, 0, 0, px(10));
        headIcon = new ImageView(act);
        headIcon.setPadding(px(10), px(10), px(10), px(10));
        h.addView(headIcon, new LinearLayout.LayoutParams(px(56), px(56)));
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = px(11);
        h.addView(col, cp);
        headName = text(base.label, 16, 0xFFFFFFFF, true);
        headName.setMaxLines(2);
        headName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(headName);
        String power = status.power == HdmiStatus.ON ? "On" : status.power == HdmiStatus.STANDBY ? "Standby" : "No HDMI control";
        int pc = status.power == HdmiStatus.ON ? GREEN : status.power == HdmiStatus.STANDBY ? 0xFFFFB454 : MUTED;
        col.addView(text(power + (status.cable ? " · cable connected" : " · nothing detected"), 10, pc, false));
        refreshHeader();
        return h;
    }

    private void refreshHeader() {
        InputTiles.Spec s = look();
        headName.setText(s.label);
        headIcon.setImageResource(InputTiles.glyphRes(s.glyph));
        int line = InputTiles.glow(s.fill);
        headIcon.setImageTintList(ColorStateList.valueOf(line));
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(13 * d);
        ring.setStroke(Math.max(2, px(2)), line);
        headIcon.setBackground(ring);
    }

    /** What Home shows for this input now: the device's catalog look with the person's choices on it. */
    private InputTiles.Spec look() {
        return DeviceLooks.apply(act, base);
    }

    private TextView tab(int index, String label, int icon) {
        TextView t = text(label, 14, 0xFFC9CED8, false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawablePadding(px(9));
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        t.setCompoundDrawableTintList(ColorStateList.valueOf(0xFFC9CED8));
        t.setPadding(px(13), 0, px(10), 0);
        t.setFocusable(true);
        t.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(38));
        lp.topMargin = px(6);
        t.setLayoutParams(lp);
        t.setOnFocusChangeListener((v, focused) -> {
            if (focused) select(index);
        });
        t.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                View first = firstFocusable(page);
                if (first != null) first.requestFocus();
                return true;
            }
            return false;
        });
        t.setOnClickListener(v -> {
            View first = firstFocusable(page);
            if (first != null) first.requestFocus();
        });
        tabs.add(t);
        return t;
    }

    /** True while a page is being built: removing the focused view makes Android move focus, which must not rebuild. */
    private boolean building;

    private void select(int index) {
        if (index == current || building) return;
        building = true;
        try {
            show(index);
        } finally {
            building = false;
        }
    }

    /** Builds the Look page again after a choice, and puts focus back on the item that was chosen. */
    private void rebuildLook(Object tag) {
        current = -1;
        select(1);
        View target = findTagged(page, tag);
        if (target == null) target = firstFocusable(page);
        if (target != null) target.requestFocus();
    }

    private static View findTagged(ViewGroup g, Object tag) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (tag.equals(c.getTag())) return c;
            if (c instanceof ViewGroup) {
                View f = findTagged((ViewGroup) c, tag);
                if (f != null) return f;
            }
        }
        return null;
    }

    private void show(int index) {
        current = index;
        for (int i = 0; i < tabs.size(); i++) {
            TextView t = tabs.get(i);
            boolean on = i == index;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(12 * d);
            bg.setColor(on ? 0xFFE8EAEE : 0x00000000);
            t.setBackground(bg);
            int ink = on ? 0xFF0B0F14 : 0xFFC9CED8;
            t.setTextColor(ink);
            t.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
            t.setTypeface(UiFont.get(act, on ? R.string.font_bold : R.string.font_medium));
        }
        page.removeAllViews();
        switch (index) {
            case 0: buildInfo(); break;
            case 1: buildLook(); break;
            default: buildControl(); break;
        }
    }

    private static View firstFocusable(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.isFocusable() && c.getVisibility() == View.VISIBLE) return c;
            if (c instanceof ViewGroup) {
                View f = firstFocusable((ViewGroup) c);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static boolean inside(View ancestor, View v) {
        for (View p = v; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p == ancestor) return true;
        }
        return false;
    }

    /** Left from the page goes back to its tab, unless there is something to the left inside the page. */
    private void wire(View v) {
        View.OnKeyListener prior = null;
        v.setOnKeyListener((view, code, ev) -> {
            // A text field swallows Up and Down; move focus on ourselves so the remote can leave it.
            if (view instanceof EditText && (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP)) {
                if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                    View n = view.focusSearch(code == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : View.FOCUS_UP);
                    if (n != null && inside(page, n)) n.requestFocus();
                    else if (code == KeyEvent.KEYCODE_DPAD_UP && current >= 0) tabs.get(current).requestFocus();
                }
                return true;
            }
            if (ev.getAction() != KeyEvent.ACTION_DOWN || code != KeyEvent.KEYCODE_DPAD_LEFT) return false;
            if (view instanceof EditText && ((EditText) view).getSelectionStart() > 0) return false;
            View n = view.focusSearch(View.FOCUS_LEFT);
            if (n == null || !inside(page, n)) {
                if (current >= 0) tabs.get(current).requestFocus();
                return true;
            }
            return false;
        });
    }

    private void heading(String s) {
        TextView t = text(s, 10, FAINT, false);
        t.setLetterSpacing(0.2f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = px(page.getChildCount() == 0 ? 0 : 12);
        lp.bottomMargin = px(5);
        page.addView(t, lp);
    }

    private void note(String s) {
        TextView t = text(s, 10, MUTED, false);
        t.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(9);
        page.addView(t, lp);
    }

    // ------------------------------------------------------------------------------------------ Info

    private void kv(String k, String v, String sub, boolean alt) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(12), px(7), px(12), px(7));
        if (alt) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(0x0AFFFFFF);
            g.setCornerRadius(10 * d);
            row.setBackground(g);
        }
        TextView kt = text(k, 11, MUTED, false);
        row.addView(kt, new LinearLayout.LayoutParams(px(170), -2));
        row.addView(text(v, 13, INK, false), new LinearLayout.LayoutParams(0, -2, 1f));
        if (sub != null && !sub.isEmpty()) row.addView(text(sub, 9.5f, FAINT, false));
        page.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void buildInfo() {
        heading("THIS DEVICE, AS THE TV SEES IT");
        int port = HdmiStatus.portOf(inputId);
        boolean cec = status.hasDevice();
        boolean alt = true;
        kv("Name on the TV (CEC)", cec && !status.name.isEmpty() ? status.name : "—", cec ? "what the device calls itself" : "no HDMI control", alt);
        kv("Shown on Home as", look().label, "", !alt);
        kv("Port", port > 0 ? "HDMI " + port : "—", port > 0 ? "physical address " + port + ".0.0.0" : "", alt);
        kv("Device type", cec ? typeName(status.type) : "—", cec ? "CEC logical address " + status.logical : "", !alt);
        // 0xFFFFFF is the CEC value for "no vendor registered", and 0 for "not sent": neither names a maker.
        boolean named = cec && status.vendor > 0 && status.vendor != 0xFFFFFF;
        String maker = named ? DeviceCatalog.makerOf(status.vendor) : null;
        kv("Maker", !cec ? "—" : maker != null ? maker : named ? "Not in the catalog" : "Not reported",
                named ? String.format(Locale.US, "CEC vendor ID 0x%06X", status.vendor) : cec ? "the device sent no maker ID" : "", alt);
        kv("Power", status.power == HdmiStatus.ON ? "On" : status.power == HdmiStatus.STANDBY ? "Standby" : "Unknown",
                status.power == HdmiStatus.UNKNOWN ? "needs HDMI control on the device" : "updates the instant it changes", !alt);
        kv("Cable", status.cable ? "Connected" : "Nothing detected", "", alt);
        String id = inputId.substring(inputId.lastIndexOf('/') + 1);
        kv("TV input", id, inputId.contains("/") ? inputId.substring(0, inputId.indexOf('/')) : "", !alt);
        note("Read from the TV over HDMI-CEC. Nothing here is guessed: it is what the TV itself reports."
                + (cec ? "" : "\nThis device does not answer over HDMI-CEC. Turn on HDMI control (CEC) on the device to see more."));
    }

    private static String typeName(int type) {
        switch (type) {
            case DeviceCatalog.TV: return "TV";
            case DeviceCatalog.RECORDER: return "Recording device";
            case DeviceCatalog.TUNER: return "Set-top box (tuner)";
            case DeviceCatalog.PLAYBACK: return "Playback device";
            case DeviceCatalog.AUDIO: return "Audio system";
            default: return "Unknown";
        }
    }

    // ------------------------------------------------------------------------------------------ rows

    private GradientDrawable fill(int colour, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(radiusDp * d);
        return g;
    }

    private StateListDrawable focusBg(float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, fill(0xFFE8EAEE, radiusDp));
        s.addState(new int[0], fill(0x0DFFFFFF, radiusDp));
        return s;
    }

    /** A focusable row: a title and a sub line, and something on the right. */
    private LinearLayout actionRow(int icon, String title, String sub, View right, Runnable onClick) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(13), px(8), px(13), px(8));
        row.setBackground(focusBg(11));
        row.setFocusable(true);
        row.setClickable(true);
        final ImageView iv = icon != 0 ? new ImageView(act) : null;
        if (iv != null) {
            iv.setImageResource(icon);
            iv.setImageTintList(ColorStateList.valueOf(INK));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(22), px(22));
            ip.rightMargin = px(11);
            row.addView(iv, ip);
        }
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        final TextView t = text(title, 13.5f, INK, true);
        col.addView(t);
        final TextView s = (sub != null && !sub.isEmpty()) ? text(sub, 9.5f, MUTED, false) : null;
        if (s != null) col.addView(s);
        // Children do not inherit the row's focus state when it is set in code, so colour them as focus moves.
        row.setOnFocusChangeListener((v, focused) -> {
            t.setTextColor(focused ? 0xFF0B0F14 : INK);
            if (s != null) s.setTextColor(focused ? 0xFF4B5563 : MUTED);
            if (iv != null) iv.setImageTintList(ColorStateList.valueOf(focused ? 0xFF0B0F14 : INK));
        });
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        if (right != null) {
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.leftMargin = px(10);
            row.addView(right, rp);
        }
        row.setOnClickListener(v -> onClick.run());
        wire(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(4);
        page.addView(row, lp);
        return row;
    }

    private TextView badge(String s) {
        TextView b = text(s, 8, MUTED, true);
        b.setLetterSpacing(0.12f);
        b.setPadding(px(6), px(2), px(6), px(2));
        b.setBackground(fill(0x14FFFFFF, 6));
        return b;
    }

    /** A small on/off switch. */
    private static final class Switch extends View {
        private boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Switch(Context c, boolean on) {
            super(c);
            this.on = on;
            setDuplicateParentStateEnabled(true);
        }

        void set(boolean v) {
            on = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            p.setColor(on ? 0xFF4ADE80 : 0xFF3A404C);
            c.drawRoundRect(0, 0, w, h, r, r, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(on ? w - r : r, r, r - h * 0.1f, p);
        }
    }

    private View toggleRow(String title, String sub, String scope, boolean initial, java.util.function.Predicate<Boolean> change) {
        return toggleRow(title, sub, scope, initial, null, change);
    }

    /** {@code confirmOff}: when not null, switching off first asks this question. */
    private View toggleRow(String title, String sub, String scope, boolean initial, String confirmOff,
                           java.util.function.Predicate<Boolean> change) {
        Switch sw = new Switch(act, initial);
        LinearLayout right = new LinearLayout(act);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        right.addView(badge(scope));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(px(40), px(22));
        sp.leftMargin = px(10);
        right.addView(sw, sp);
        final boolean[] state = {initial};
        final View[] self = {null};
        final Runnable flip = () -> {
            boolean next = !state[0];
            if (change.test(next)) {
                state[0] = next;
                sw.set(next);
            }
        };
        self[0] = actionRow(0, title, sub, right, () -> {
            if (confirmOff != null && state[0]) confirmAfter(self[0], confirmOff, "Turn off", flip);
            else flip.run();
        });
        return self[0];
    }

    /** Makes {@code below} what Down from {@code above} reaches, and Up from {@code below} reaches {@code above}. */
    private static void link(View above, View below) {
        if (above.getId() == View.NO_ID) above.setId(View.generateViewId());
        if (below.getId() == View.NO_ID) below.setId(View.generateViewId());
        above.setNextFocusDownId(below.getId());
        below.setNextFocusUpId(above.getId());
    }

    // ------------------------------------------------------------------------------------------ confirm / cancel

    /** A small outlined button; filled while focused. */
    private TextView pillButton(String label, int colour) {
        final TextView t = text(label, 12, colour, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(16), 0, px(16), 0);
        GradientDrawable rest = fill(0x00000000, 17);
        rest.setStroke(px(1.5f), 0x66FFFFFF);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, fill(0xFFE8EAEE, 17));
        bg.addState(new int[0], rest);
        t.setBackground(bg);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnFocusChangeListener((v, f) -> t.setTextColor(f ? 0xFF0B0F14 : colour));
        return t;
    }

    /**
     * Asks "are you sure" right under a row: the question with Confirm and Cancel buttons, Cancel focused first so a
     * stray OK does nothing. Either choice removes the question and puts focus back on the row.
     */
    private void confirmAfter(View row, String question, String confirmLabel, Runnable onConfirm) {
        if (row == null || row.getParent() != page) return;
        final int at = page.indexOfChild(row) + 1;
        final LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(13), px(8), px(13), px(8));
        bar.setBackground(fill(0x14FFB454, 11));
        TextView q = text(question, 12, 0xFFFFD9A0, false);
        bar.addView(q, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView ok = pillButton(confirmLabel, 0xFFFF8A8A);
        final TextView no = pillButton("Cancel", INK);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, px(34));
        bp.leftMargin = px(8);
        bar.addView(ok, bp);
        bar.addView(no, bp);
        for (View v : new View[]{ok, no}) {
            if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
            v.setNextFocusDownId(v.getId());
            wire(v);
        }
        if (row.getId() == View.NO_ID) row.setId(View.generateViewId());
        ok.setNextFocusUpId(row.getId());
        no.setNextFocusUpId(row.getId());
        final Runnable close = () -> {
            page.removeView(bar);
            row.requestFocus();
        };
        ok.setOnClickListener(v -> {
            page.removeView(bar);
            onConfirm.run();
            if (row.isAttachedToWindow()) row.requestFocus();
        });
        no.setOnClickListener(v -> close.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(4);
        page.addView(bar, at, lp);
        no.requestFocus();
    }

    // ------------------------------------------------------------------------------------------ Look

    private void buildLook() {
        heading("NAME");
        EditText name = new EditText(act);
        name.setText(DeviceLooks.name(act, inputId).isEmpty() ? look().label : DeviceLooks.name(act, inputId));
        name.setTextSize(15);
        name.setTextColor(0xFFFFFFFF);
        name.setTypeface(UiFont.get(act, R.string.font_medium));
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setPadding(px(14), px(9), px(14), px(9));
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(11 * d);
        box.setColor(0x00000000);
        box.setStroke(px(1.5f), 0x59FFFFFF);
        GradientDrawable boxOn = new GradientDrawable();
        boxOn.setCornerRadius(11 * d);
        boxOn.setColor(0x14FFFFFF);
        boxOn.setStroke(px(2), 0xFFFFFFFF);
        StateListDrawable nb = new StateListDrawable();
        nb.addState(new int[]{android.R.attr.state_focused}, boxOn);
        nb.addState(new int[0], box);
        name.setBackground(nb);
        // Save and Cancel appear while the typed name differs from the saved one: nothing is saved by moving away.
        final String[] saved = {name.getText().toString().trim()};
        final Runnable[] relink = {null};
        final LinearLayout nameActions = new LinearLayout(act);
        nameActions.setOrientation(LinearLayout.HORIZONTAL);
        nameActions.setVisibility(View.GONE);
        final TextView saveBtn = pillButton("Save name", GREEN);
        final TextView cancelBtn = pillButton("Cancel", INK);
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(-2, px(34));
        sbp.rightMargin = px(8);
        nameActions.addView(saveBtn, sbp);
        nameActions.addView(cancelBtn, new LinearLayout.LayoutParams(-2, px(34)));
        final Runnable doSave = () -> {
            String typed = name.getText().toString().trim();
            if (typed.equals(base.label) || typed.isEmpty()) {
                DeviceLooks.setName(act, inputId, "");
                DeviceLooks.restoreTvLabel(act, inputId);
                name.setText(base.label);
            } else {
                DeviceLooks.setName(act, inputId, typed);
                if (DeviceLooks.renameOnTv(act, inputId) && !DeviceLooks.renameTvLabel(act, inputId, typed)) {
                    Toast.makeText(act, "The TV would not take the name", Toast.LENGTH_SHORT).show();
                }
            }
            saved[0] = name.getText().toString().trim();
            refreshHeader();
            host.onLooksChanged();
            nameActions.setVisibility(View.GONE);
            if (relink[0] != null) relink[0].run();
        };
        name.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int s0, int c0, int a0) { }
            @Override public void onTextChanged(CharSequence c, int s0, int b0, int c0) { }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                boolean dirty = !e.toString().trim().equals(saved[0]);
                nameActions.setVisibility(dirty ? View.VISIBLE : View.GONE);
                if (relink[0] != null) relink[0].run();
            }
        });
        name.setOnEditorActionListener((v, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                if (!name.getText().toString().trim().equals(saved[0])) doSave.run();
                return false;
            }
            return false;
        });
        saveBtn.setOnClickListener(v -> {
            doSave.run();
            name.requestFocus();
        });
        cancelBtn.setOnClickListener(v -> {
            name.setText(saved[0]);
            name.setSelection(name.getText().length());
            nameActions.setVisibility(View.GONE);
            if (relink[0] != null) relink[0].run();
            name.requestFocus();
        });
        wire(name);
        wire(saveBtn);
        wire(cancelBtn);
        page.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams nap = new LinearLayout.LayoutParams(-2, -2);
        nap.topMargin = px(7);
        page.addView(nameActions, nap);

        final View renameRow = toggleRow("Also rename on the TV", "Shows in Sony's Inputs menu too", "THIS INPUT", DeviceLooks.renameOnTv(act, inputId), on -> {
            DeviceLooks.setRenameOnTv(act, inputId, on);
            String custom = DeviceLooks.name(act, inputId);
            if (on && !custom.isEmpty()) DeviceLooks.renameTvLabel(act, inputId, custom);
            else DeviceLooks.restoreTvLabel(act, inputId);
            return true;
        });

        heading("ICON");
        LinearLayout icons = new LinearLayout(act);
        icons.setOrientation(LinearLayout.HORIZONTAL);
        final List<View> iconViews = new ArrayList<>();
        final List<View> colourViews = new ArrayList<>();
        String chosenGlyph = look().glyph;
        for (String g : DeviceLooks.GLYPHS) {
            ImageView iv = new ImageView(act);
            iv.setImageResource(InputTiles.glyphRes(g));
            iv.setTag(g);
            iv.setPadding(px(9), px(9), px(9), px(9));
            iv.setImageTintList(ColorStateList.valueOf(INK));
            iv.setFocusable(true);
            iv.setClickable(true);
            boolean selected = g.equals(chosenGlyph);
            StateListDrawable bgs = new StateListDrawable();
            GradientDrawable f = fill(0x1FFFFFFF, 11);
            f.setStroke(px(2), 0xFFFFFFFF);
            bgs.addState(new int[]{android.R.attr.state_focused}, f);
            GradientDrawable r = fill(selected ? 0x1AFFFFFF : 0x00000000, 11);
            r.setStroke(px(selected ? 2 : 1), selected ? 0xFFFFFFFF : 0x2EFFFFFF);
            bgs.addState(new int[0], r);
            iv.setBackground(bgs);
            iv.setOnClickListener(v -> {
                DeviceLooks.setGlyph(act, inputId, g);
                refreshHeader();
                host.onLooksChanged();
                rebuildLook(g);
            });
            wire(iv);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(42), px(42));
            lp.rightMargin = px(8);
            icons.addView(iv, lp);
            iconViews.add(iv);
        }
        page.addView(icons, new LinearLayout.LayoutParams(-2, -2));

        heading("COLOUR");
        LinearLayout colours = new LinearLayout(act);
        colours.setOrientation(LinearLayout.HORIZONTAL);
        colours.setGravity(Gravity.CENTER_VERTICAL);
        int chosen = DeviceLooks.colour(act, inputId);
        for (int c : DeviceLooks.COLOURS) {
            View sw = new View(act);
            sw.setTag(Integer.valueOf(c));
            sw.setFocusable(true);
            sw.setClickable(true);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(c);
            if (c == chosen) dot.setStroke(px(3), 0xFFFFFFFF);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(c);
            ring.setStroke(px(3), 0xFFFFFFFF);
            StateListDrawable sl = new StateListDrawable();
            sl.addState(new int[]{android.R.attr.state_focused}, ring);
            sl.addState(new int[0], dot);
            sw.setBackground(sl);
            sw.setOnClickListener(v -> {
                DeviceLooks.setColour(act, inputId, c);
                refreshHeader();
                host.onLooksChanged();
                rebuildLook(Integer.valueOf(c));
            });
            wire(sw);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(30), px(30));
            lp.rightMargin = px(10);
            colours.addView(sw, lp);
            colourViews.add(sw);
        }
        TextView auto = text("Auto (brand)", 11, INK, false);
        auto.setTag("auto");
        auto.setPadding(px(12), px(6), px(12), px(6));
        auto.setBackground(focusBg(15));
        auto.setFocusable(true);
        auto.setClickable(true);
        auto.setOnFocusChangeListener((v, focused) -> auto.setTextColor(focused ? 0xFF0B0F14 : INK));
        auto.setOnClickListener(v -> {
            DeviceLooks.setColour(act, inputId, 0);
            DeviceLooks.setGlyph(act, inputId, null);
            refreshHeader();
            host.onLooksChanged();
            rebuildLook("auto");
        });
        wire(auto);
        colours.addView(auto);
        colourViews.add(auto);
        page.addView(colours, new LinearLayout.LayoutParams(-2, -2));

        final View[] resetRow = {null};
        LinearLayout reset = actionRow(0, "Reset to what the device reports", "Name, icon and colour", null, () ->
                confirmAfter(resetRow[0], "Reset the name, icon and colour?", "Reset", () -> {
                    DeviceLooks.reset(act, inputId);
                    refreshHeader();
                    host.onLooksChanged();
                    rebuildLook("reset");
                }));
        resetRow[0] = reset;
        reset.setTag("reset");
        ((LinearLayout.LayoutParams) reset.getLayoutParams()).topMargin = px(14);
        // Explicit focus links: the name box, the rename switch, the icons, the colours, then the reset row.
        relink[0] = () -> {
            boolean dirty = nameActions.getVisibility() == View.VISIBLE;
            for (View v : new View[]{name, saveBtn, cancelBtn, renameRow}) if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
            name.setNextFocusDownId(dirty ? saveBtn.getId() : renameRow.getId());
            saveBtn.setNextFocusUpId(name.getId());
            cancelBtn.setNextFocusUpId(name.getId());
            saveBtn.setNextFocusDownId(renameRow.getId());
            cancelBtn.setNextFocusDownId(renameRow.getId());
            renameRow.setNextFocusUpId(dirty ? saveBtn.getId() : name.getId());
        };
        relink[0].run();
        int sel = Math.max(0, java.util.Arrays.asList(DeviceLooks.GLYPHS).indexOf(look().glyph));
        link(renameRow, iconViews.get(Math.min(sel, iconViews.size() - 1)));
        for (int i = 0; i < iconViews.size(); i++) {
            View iconView = iconViews.get(i);
            if (iconView.getId() == View.NO_ID) iconView.setId(View.generateViewId());
            View colourBelow = colourViews.get(Math.min(i, colourViews.size() - 1));
            if (colourBelow.getId() == View.NO_ID) colourBelow.setId(View.generateViewId());
            iconView.setNextFocusDownId(colourBelow.getId());
            iconView.setNextFocusUpId(renameRow.getId());
        }
        for (int i = 0; i < colourViews.size(); i++) {
            View colourView = colourViews.get(i);
            View iconAbove = iconViews.get(Math.min(i, iconViews.size() - 1));
            colourView.setNextFocusUpId(iconAbove.getId());
            if (reset.getId() == View.NO_ID) reset.setId(View.generateViewId());
            colourView.setNextFocusDownId(reset.getId());
        }
        reset.setNextFocusUpId(colourViews.get(0).getId());
        note("Name, icon and colour default to what the device reports. Choose your own and they stay, even if the device is swapped.");
    }

    // ------------------------------------------------------------------------------------------ Control

    private void buildControl() {
        heading("THIS INPUT");
        toggleRow("Open this input when the TV turns on", "Instead of Home", "THIS INPUT",
                inputId.equals(DeviceLooks.bootInput(act)), on -> {
                    DeviceLooks.setBootInput(act, inputId, on);
                    return true;
                });
        // The TV remote can only drive an Android stick, and only while the stick answers over CEC: nothing to
        // offer for a console or a set-top box. Soundbar control is not offered at all: Home keeps it on.
        if (status.hasDevice() && DeviceCatalog.isAndroidStick(status.name, status.vendor, status.type)) {
            heading("TV REMOTE");
            globalToggle("HDMI Control", "Use the TV remote to control this Android stick", DeviceLooks.HDMI_CONTROL,
                    "Turn off HDMI Control? The TV remote stops controlling your devices.");
            note("This is the TV's own HDMI Control setting. It applies to every HDMI input.");
        }
    }

    private void globalToggle(String title, String sub, String key, String confirmOff) {
        toggleRow(title, sub, "ALL INPUTS", DeviceLooks.globalOn(act, key), confirmOff, on -> {
            boolean ok = DeviceLooks.setGlobal(act, key, on);
            if (!ok) Toast.makeText(act, "The TV would not change it", Toast.LENGTH_SHORT).show();
            return ok;
        });
    }
}
