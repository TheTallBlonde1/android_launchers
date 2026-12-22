package com.gathin.tvwifi;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * Buttons side by side that wrap onto the next line when the screen is too narrow (the one-column layout). Children are
 * measured at their own size; gaps are in pixels. Focus order follows the reading order, as LinearLayout's does.
 */
final class FlowRow extends ViewGroup {
    private final int gapX, gapY;

    FlowRow(Context c, int gapX, int gapY) {
        super(c);
        this.gapX = gapX;
        this.gapY = gapY;
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int max = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
        boolean bounded = MeasureSpec.getMode(wSpec) != MeasureSpec.UNSPECIFIED;
        int x = 0, y = 0, lineH = 0, widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams lp = v.getLayoutParams();
            int cw = lp.width >= 0 ? MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY)
                    : bounded ? MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int ch = lp.height >= 0 ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            v.measure(cw, ch);
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            if (x > 0 && bounded && x + gapX + w > max) { y += lineH + gapY; x = 0; lineH = 0; }
            x += (x > 0 ? gapX : 0) + w;
            lineH = Math.max(lineH, h);
            widest = Math.max(widest, x);
        }
        int width = bounded && MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(wSpec) : widest + getPaddingLeft() + getPaddingRight();
        setMeasuredDimension(width, resolveSize(y + lineH + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int max = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            if (x > 0 && x + gapX + w > max) { y += lineH + gapY; x = 0; lineH = 0; }
            if (x > 0) x += gapX;
            int left = getPaddingLeft() + (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? max - x - w : x);
            v.layout(left, getPaddingTop() + y, left + w, getPaddingTop() + y + h);
            x += w;
            lineH = Math.max(lineH, h);
        }
    }
}
