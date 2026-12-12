package com.gathin.tvhome;

import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;

/** What the festive tile drawables share: a square of {@code box} dp, an overall alpha, and a colour filter for every paint they own. */
abstract class BoxDrawable extends Drawable {
    final float density;
    private final float box;
    int alpha = 255;
    /** The drawable's paints, set once by the subclass; setColorFilter reaches every one. */
    Paint[] paints = new Paint[0];

    BoxDrawable(float density, float box) {
        this.density = density;
        this.box = box;
    }

    @Override
    public int getIntrinsicWidth() {
        return Math.round(box * density);
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.round(box * density);
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alpha == alpha) return;
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        for (Paint p : paints) p.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
