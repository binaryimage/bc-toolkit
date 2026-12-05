package com.binaryimage.lazarus;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** The take's waveform (dB scale) with two white trim handles and a red playhead. */
final class WaveView extends View {
    interface Listener {
        void onTrim(boolean done);
    }

    private float[] peaks;
    float in = 0f, out = 1f;
    float playhead = -1f;
    private int drag = 0;          // 0 none, 1 in, 2 out
    private Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    WaveView(Context c) {
        super(c);
        setBackground(Ui.box(c, Ui.CARD, Ui.LINE, 12));
    }

    void setListener(Listener l) { listener = l; }

    void setPeaks(float[] pk) { peaks = pk; invalidate(); }

    void setTrim(float a, float b) {
        in = Math.max(0f, Math.min(a, 1f));
        out = Math.max(in, Math.min(b, 1f));
        invalidate();
        if (listener != null) listener.onTrim(true);
    }

    private float pad() { return Ui.dp(getContext(), 14); }

    private float xOf(float frac) { return pad() + frac * (getWidth() - 2 * pad()); }

    private float fracOf(float x) { return Math.max(0f, Math.min(1f, (x - pad()) / (getWidth() - 2 * pad()))); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float top = Ui.dp(getContext(), 8), bottom = h - Ui.dp(getContext(), 8), mid = (top + bottom) / 2, half = (bottom - top) / 2;
        float left = pad(), span = w - 2 * pad();
        float xi = xOf(in), xo = xOf(out);
        p.setStyle(Paint.Style.FILL);
        // cut-off ends get a darker wash
        p.setColor(0xFF050505);
        c.drawRect(Ui.dp(getContext(), 1), top, xi, bottom, p);
        c.drawRect(xo, top, w - Ui.dp(getContext(), 1), bottom, p);
        p.setColor(Ui.LINE);
        p.setStrokeWidth(1);
        c.drawLine(left, mid, left + span, mid, p);
        if (peaks != null && peaks.length > 0) {
            float step = Math.max(1f, Ui.dp(getContext(), 2.5f));
            p.setStrokeWidth(Math.max(1f, step * 0.6f));
            for (float x = 0; x < span; x += step) {
                int a = (int) (x / span * peaks.length), b = (int) Math.min(peaks.length, Math.ceil((x + step) / span * peaks.length));
                float m = 0;
                for (int i = a; i < Math.max(b, a + 1) && i < peaks.length; i++) if (peaks[i] > m) m = peaks[i];
                float hh = Math.max(1f, Ui.dbFrac(m) * half);
                float fx = left + x;
                boolean inside = fx >= xi && fx <= xo;
                p.setColor(m >= 0.999f ? Ui.REC : inside ? Ui.FG : Ui.FAINT);
                c.drawLine(fx, mid - hh, fx, mid + hh, p);
            }
        } else {
            p.setColor(Ui.DIM);
            p.setTextSize(Ui.dp(getContext(), 13));
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText("drawing waveform…", w / 2f, mid + Ui.dp(getContext(), 4), p);
        }
        // handles
        float tabW = Ui.dp(getContext(), 14), tabH = Ui.dp(getContext(), 26);
        for (int k = 0; k < 2; k++) {
            float x = k == 0 ? xi : xo;
            p.setColor(Ui.FG);
            p.setStrokeWidth(Ui.dp(getContext(), 2));
            c.drawLine(x, top, x, bottom, p);
            rect.set(k == 0 ? x - tabW : x, top, k == 0 ? x : x + tabW, top + tabH);
            c.drawRoundRect(rect, Ui.dp(getContext(), 3), Ui.dp(getContext(), 3), p);
            rect.set(k == 0 ? x - tabW : x, bottom - tabH, k == 0 ? x : x + tabW, bottom);
            c.drawRoundRect(rect, Ui.dp(getContext(), 3), Ui.dp(getContext(), 3), p);
        }
        if (playhead >= 0) {
            p.setColor(Ui.REC);
            p.setStrokeWidth(Ui.dp(getContext(), 2));
            float x = xOf(playhead);
            c.drawLine(x, top, x, bottom, p);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float f = fracOf(e.getX());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // grab whichever handle is closer, so a tap anywhere moves the nearest end there
                drag = Math.abs(e.getX() - xOf(in)) <= Math.abs(e.getX() - xOf(out)) ? 1 : 2;
                move(f);
                return true;
            case MotionEvent.ACTION_MOVE:
                move(f);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                drag = 0;
                getParent().requestDisallowInterceptTouchEvent(false);
                if (listener != null) listener.onTrim(true);
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void move(float f) {
        float gap = 0.004f;
        if (drag == 1) in = Math.min(f, out - gap);
        else if (drag == 2) out = Math.max(f, in + gap);
        in = Math.max(0f, in);
        out = Math.min(1f, out);
        invalidate();
        if (listener != null) listener.onTrim(false);
    }
}
