package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/**
 * status_motion: the top bar's status shown as moving icons, cheap enough for a 1 GB TV. Each is a 22dp compound
 * drawable that redraws only itself, and only while {@link #start} has it running (Home in front).
 * <ul>
 * <li>{@link SignalBars}: four bars, as many lit as the Wi-Fi signal level; every few seconds a light runs up the
 * lit bars, and a new level fills in bar by bar.</li>
 * <li>{@link PulseDot}: a dot with a ring that grows and fades every two seconds while the VPN is up; a still,
 * hollow dot while it is down.</li>
 * </ul>
 * Both follow the TextView's compound tint (focus turns the ink dark on the white fill), so they read like the
 * other pill icons.
 */
final class StatusIcons {
    private StatusIcons() { }

    /** Base: tint handling, a size and one looping animator. */
    abstract static class Animated extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float density;
        private ColorStateList tint = ColorStateList.valueOf(0xFFFFFFFF);
        private ValueAnimator anim;
        /** 0..1 over one loop of the animator. */
        float t;

        Animated(float density) {
            this.density = density;
        }

        abstract long periodMs();

        /** Whether there is anything to animate right now (a dropped VPN stands still). */
        abstract boolean moving();

        /** Whether moving from loop position prev to now changes what is drawn; a frame that would look the same is skipped. */
        boolean changes(float prev, float now) {
            return true;
        }

        void start() {
            if (anim != null || !moving()) return;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(periodMs());
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                float prev = t;
                t = (float) a.getAnimatedValue();
                if (changes(prev, t)) invalidateSelf();
            });
            anim.start();
        }

        void stop() {
            if (anim != null) anim.cancel();
            anim = null;
            t = 0f;
            invalidateSelf();
        }

        boolean running() {
            return anim != null;
        }

        int ink() {
            return tint.getColorForState(getState(), tint.getDefaultColor());
        }

        @Override public int getIntrinsicWidth() { return Math.round(22 * density); }
        @Override public int getIntrinsicHeight() { return Math.round(22 * density); }
        @Override public void setTintList(ColorStateList list) {
            tint = list != null ? list : ColorStateList.valueOf(0xFFFFFFFF);
            invalidateSelf();
        }
        @Override public boolean isStateful() { return tint.isStateful(); }
        @Override protected boolean onStateChange(int[] state) {
            invalidateSelf();
            return true;
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Wi-Fi signal: 1 to 4 lit bars, 0 for offline (all dim). */
    static final class SignalBars extends Animated {
        private int level = 4;
        /** When a new level came in: it fills in bar by bar over FILL_MS. */
        private long changedAt;
        private static final long FILL_MS = 700;
        private final RectF bar = new RectF();

        SignalBars(float density) {
            super(density);
        }

        void setSignal(int level) {
            level = Math.max(0, Math.min(4, level));
            if (level == this.level) return;
            this.level = level;
            changedAt = android.os.SystemClock.uptimeMillis();
            invalidateSelf();
        }

        @Override long periodMs() { return 6000; }
        @Override boolean moving() { return true; }

        /** The running light only moves in the first sixth of the loop (plus the frame that ends it, and while a new level fills in). */
        @Override boolean changes(float prev, float now) {
            return now < SWEEP || prev < SWEEP;
        }

        private static final float SWEEP = 1f / 6f;

        @Override
        public void draw(Canvas c) {
            int color = ink();
            float w = getBounds().width(), h = getBounds().height();
            float left = getBounds().left, bottom = getBounds().bottom - 3 * density;
            float barW = 3.2f * density, gap = 1.8f * density;
            float total = 4 * barW + 3 * gap;
            float x0 = left + (w - total) / 2f;
            float maxH = h - 6 * density;
            long since = android.os.SystemClock.uptimeMillis() - changedAt;
            float fill = since >= FILL_MS ? 1f : since / (float) FILL_MS;
            if (fill < 1f) invalidateSelf();   // keep drawing until the new level has filled in
            for (int i = 0; i < 4; i++) {
                float bh = maxH * (i + 1) / 4f;
                bar.set(x0 + i * (barW + gap), bottom - bh, x0 + i * (barW + gap) + barW, bottom);
                boolean lit = i < level && (fill >= 1f || i < Math.ceil(fill * level));
                float a = lit ? 1f : 0.28f;
                // The running light: one quick sweep up the lit bars in the first sixth of each loop.
                if (lit && running() && t < SWEEP) {
                    float sweep = t * 6f * (level + 1);
                    float dist = Math.abs(sweep - (i + 0.5f));
                    a = dist < 1f ? 0.45f + 0.55f * dist : 1f;
                }
                paint.setColor(color);
                paint.setAlpha(Math.round(255 * a));
                c.drawRoundRect(bar, barW / 2f, barW / 2f, paint);
            }
        }
    }

    /** VPN state: a pulsing dot while up, a hollow still dot while down. */
    static final class PulseDot extends Animated {
        private boolean up;

        PulseDot(float density) {
            super(density);
        }

        void setUp(boolean up) {
            if (up == this.up) return;
            this.up = up;
            if (!up) stop();
            invalidateSelf();
        }

        @Override long periodMs() { return 2000; }
        @Override boolean moving() { return up; }

        /** icon_only_vpn: a shield in place of the dot. */
        private boolean shield;
        private final android.graphics.Path shieldPath = new android.graphics.Path(), checkPath = new android.graphics.Path();
        private final android.graphics.Matrix scale = new android.graphics.Matrix();
        private final android.graphics.Path work = new android.graphics.Path();

        void setShield(boolean shield) {
            this.shield = shield;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas c) {
            float cx = getBounds().exactCenterX(), cy = getBounds().exactCenterY();
            if (shield) {
                drawShield(c);
                return;
            }
            float r = 4.5f * density;
            paint.setColor(ink());
            if (!up) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f * density);
                c.drawCircle(cx, cy, r, paint);
                paint.setStyle(Paint.Style.FILL);
                return;
            }
            if (running()) {
                // The ring: grows from the dot to the icon's edge while it fades out.
                float ringR = r + (getBounds().width() / 2f - r - density) * t;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f * density);
                paint.setAlpha(Math.round(200 * (1f - t)));
                c.drawCircle(cx, cy, ringR, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(255);
            }
            c.drawCircle(cx, cy, r, paint);
        }

        /** The shield and its check mark in a 24-unit box, as in a vector icon. */
        private static void buildShield(android.graphics.Path shield, android.graphics.Path check) {
            shield.reset();
            shield.moveTo(12f, 2.6f);
            shield.lineTo(19.4f, 5.4f);
            shield.lineTo(19.4f, 11f);
            shield.cubicTo(19.4f, 15.7f, 16.3f, 19.6f, 12f, 21.4f);
            shield.cubicTo(7.7f, 19.6f, 4.6f, 15.7f, 4.6f, 11f);
            shield.lineTo(4.6f, 5.4f);
            shield.close();
            check.reset();
            check.moveTo(8.6f, 12.1f);
            check.lineTo(11.1f, 14.6f);
            check.lineTo(15.6f, 9.6f);
        }

        /**
         * Up: a solid shield with a check mark cut in the opposite tone, and a shield outline that grows out of it and
         * fades every two seconds. Down: a dim outline with a slash through it, standing still.
         */
        private void drawShield(Canvas c) {
            if (shieldPath.isEmpty()) buildShield(shieldPath, checkPath);
            android.graphics.Rect b = getBounds();
            float unit = b.width() / 24f;
            int ink = ink();
            paint.setColor(ink);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (up && running()) {
                // The pulse: the outline scaled up around the icon's centre while it fades.
                float grow = 1f + 0.45f * t;
                work.set(shieldPath);
                scale.reset();
                scale.setScale(unit, unit);
                scale.postScale(grow, grow, 12f * unit, 12f * unit);
                scale.postTranslate(b.left, b.top);
                work.transform(scale);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.4f * density);
                paint.setAlpha(Math.round(170 * (1f - t)));
                c.drawPath(work, paint);
            }
            scale.reset();
            scale.setScale(unit, unit);
            scale.postTranslate(b.left, b.top);
            work.set(shieldPath);
            work.transform(scale);
            if (up) {
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(255);
                c.drawPath(work, paint);
                // The check in the opposite tone, so it reads on both the resting and the focused pill.
                double lum = (0.2126 * android.graphics.Color.red(ink) + 0.7152 * android.graphics.Color.green(ink)
                        + 0.0722 * android.graphics.Color.blue(ink)) / 255.0;
                paint.setColor(lum > 0.5 ? 0xFF0B140E : 0xFFFFFFFF);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.9f * density);
                work.set(checkPath);
                work.transform(scale);
                c.drawPath(work, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.5f * density);
                paint.setAlpha(150);
                c.drawPath(work, paint);
                paint.setAlpha(190);
                c.drawLine(b.left + 4.2f * unit, b.top + 3.6f * unit, b.left + 19.8f * unit, b.top + 20.4f * unit, paint);
            }
            paint.setAlpha(255);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
