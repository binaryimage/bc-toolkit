package com.binaryimage.lazarus;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** L/R peak meters on a -60..0 dB scale with peak hold and CLIP lights that stay lit until tapped. */
final class Meter extends View {
    private float dl, dr, hl, hr;
    private long hlT, hrT;
    private boolean cl, cr;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private static final int AMBER = 0xFFFFB020;
    private static final int[] TICKS = {-48, -36, -24, -12, -6, -3, 0};

    Meter(Context c) { super(c); }

    void push(float l, float r, boolean clipL, boolean clipR) {
        long now = System.currentTimeMillis();
        dl = Math.max(l, dl * 0.86f);
        dr = Math.max(r, dr * 0.86f);
        if (l >= hl || now - hlT > 1500) { hl = l; hlT = now; }
        if (r >= hr || now - hrT > 1500) { hr = r; hrT = now; }
        cl |= clipL;
        cr |= clipR;
        invalidate();
    }

    void resetClip() {
        cl = cr = false;
        Recorder.clipL = Recorder.clipR = false;
        invalidate();
    }

    boolean active() { return dl > 0.0011f || dr > 0.0011f || hl > 0.0011f || hr > 0.0011f; }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) resetClip();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        Context x = getContext();
        float w = getWidth(), h = getHeight();
        float lab = Ui.dp(x, 14), clipW = Ui.dp(x, 44), gap = Ui.dp(x, 4), scaleH = Ui.dp(x, 13);
        float left = lab, right = w - clipW - gap;
        float barH = (h - scaleH - gap) / 2;
        p.setTextSize(Ui.dp(x, 10));
        for (int ch = 0; ch < 2; ch++) {
            float top = ch * (barH + gap), level = ch == 0 ? dl : dr, hold = ch == 0 ? hl : hr;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.DIM);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(ch == 0 ? "L" : "R", 0, top + barH / 2 + Ui.dp(x, 4), p);
            p.setColor(0xFF161616);
            rect.set(left, top, right, top + barH);
            c.drawRect(rect, p);
            float f = Ui.dbFrac(level), span = right - left;
            float x6 = left + span * (54f / 60f), x1 = left + span * (59f / 60f), xe = left + span * f;
            p.setColor(Ui.FG);
            c.drawRect(left, top, Math.min(xe, x6), top + barH, p);
            if (xe > x6) { p.setColor(AMBER); c.drawRect(x6, top, Math.min(xe, x1), top + barH, p); }
            if (xe > x1) { p.setColor(Ui.REC); c.drawRect(x1, top, xe, top + barH, p); }
            float hx = left + span * Ui.dbFrac(hold);
            if (hold > 0.0011f) {
                p.setColor(hold >= 0.999f ? Ui.REC : Ui.FG);
                c.drawRect(hx - Ui.dp(x, 1), top, hx + Ui.dp(x, 1), top + barH, p);
            }
            // clip light
            boolean clip = ch == 0 ? cl : cr;
            rect.set(w - clipW, top, w, top + barH);
            if (clip) {
                p.setColor(Ui.REC);
                c.drawRoundRect(rect, Ui.dp(x, 3), Ui.dp(x, 3), p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(x, 1));
                p.setColor(Ui.FAINT);
                c.drawRoundRect(rect, Ui.dp(x, 3), Ui.dp(x, 3), p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(clip ? Ui.FG : Ui.FAINT);
            p.setTextAlign(Paint.Align.CENTER);
            p.setFakeBoldText(true);
            c.drawText("CLIP", w - clipW / 2, top + barH / 2 + Ui.dp(x, 3.5f), p);
            p.setFakeBoldText(false);
        }
        p.setColor(Ui.FAINT);
        p.setTextAlign(Paint.Align.CENTER);
        float sy = h - Ui.dp(x, 2);
        for (int t : TICKS) {
            float tx = left + (right - left) * ((t + 60f) / 60f);
            p.setTextAlign(t == 0 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            c.drawText(String.valueOf(t), tx, sy, p);
        }
    }
}
