package com.gathin.tvwifi;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.animation.DecelerateInterpolator;

/**
 * A pill button's background that "grows" on focus without the button ever drawing outside its own bounds. At rest the
 * shape is drawn inset by a few pixels; focused, it animates out to the full size. The old way scaled the whole view
 * by 4%, and every row that held buttons clipped that growth, cutting the white focus ring off at the top and bottom.
 */
final class PillBackground extends Drawable {
    private final GradientDrawable shape;
    private final int insetX, insetY;
    /** 0 = at rest (inset), 1 = focused (full size). */
    private float grow;
    private ValueAnimator anim;
    private final Rect inner = new Rect();

    PillBackground(GradientDrawable shape, int insetX, int insetY) {
        this.shape = shape;
        this.insetX = insetX;
        this.insetY = insetY;
    }

    GradientDrawable shape() { return shape; }

    /** Animates to the focused or the resting size; with animate false it jumps there. */
    void setGrown(boolean grown, boolean animate) {
        float target = grown ? 1f : 0f;
        if (anim != null) anim.cancel();
        if (!animate) {
            grow = target;
            invalidateSelf();
            return;
        }
        anim = ValueAnimator.ofFloat(grow, target);
        anim.setDuration(120);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            grow = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        anim.start();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int dx = Math.round(insetX * (1f - grow)), dy = Math.round(insetY * (1f - grow));
        inner.set(b.left + dx, b.top + dy, b.right - dx, b.bottom - dy);
        shape.setBounds(inner);
        shape.draw(canvas);
    }

    @Override public void setAlpha(int alpha) { shape.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { shape.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
