package org.franklinfumc.classroomtv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Slow, quiet snowfall drawn over the winter background. Flakes are soft white dots of a few sizes;
 * the bigger ones fall a little faster and sway more, which reads as depth. Kept sparse and slow so
 * it never competes with the text. Runs only while the view is on screen and visible.
 */
final class Snow extends View {
    private static final int FLAKES = 70;
    private final float[] x = new float[FLAKES], y = new float[FLAKES], r = new float[FLAKES],
            speed = new float[FLAKES], sway = new float[FLAKES], phase = new float[FLAKES];
    private final int[] alpha = new int[FLAKES];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private long last;
    private boolean running, seeded;

    Snow(Context c) {
        super(c);
        paint.setColor(0xFFFFFFFF);
    }

    /** Starts or stops the snowfall. */
    void setFalling(boolean on) {
        if (on == running) return;
        running = on;
        setVisibility(on ? VISIBLE : GONE);
        last = 0;
        if (on) postInvalidateOnAnimation();
    }

    private void seed(int i, boolean anywhere) {
        int w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
        float depth = rnd.nextFloat(); // 0 = far, 1 = near
        r[i] = h * (0.0018f + 0.0042f * depth);
        speed[i] = h * (0.012f + 0.028f * depth); // screen heights per second: about 25-70 s to fall
        sway[i] = h * (0.004f + 0.012f * depth);
        phase[i] = rnd.nextFloat() * 6.283f;
        alpha[i] = (int) (90 + 110 * depth);
        x[i] = rnd.nextFloat() * w;
        y[i] = anywhere ? rnd.nextFloat() * h : -r[i] * 2;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        for (int i = 0; i < FLAKES; i++) seed(i, true);
        seeded = true;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!running || !seeded) return;
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1000f);
        last = now;
        float t = now / 1000f;
        int h = getHeight();
        for (int i = 0; i < FLAKES; i++) {
            y[i] += speed[i] * dt;
            if (y[i] > h + r[i] * 2) seed(i, false);
            float dx = (float) Math.sin(t * 0.35f + phase[i]) * sway[i];
            paint.setAlpha(alpha[i]);
            c.drawCircle(x[i] + dx, y[i], r[i], paint);
        }
        if (isShown()) postInvalidateOnAnimation();
    }

    @Override
    protected void onVisibilityChanged(View v, int visibility) {
        super.onVisibilityChanged(v, visibility);
        last = 0;
        if (running && isShown()) postInvalidateOnAnimation();
    }
}
