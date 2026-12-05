package com.binaryimage.lazarus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Scrolling waveform of what the mic is hearing right now, newest on the right. */
final class LiveView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    LiveView(Context c) {
        super(c);
        setContentDescription("Live waveform");
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float mid = h / 2f, half = h / 2f - Ui.dp(getContext(), 2);
        p.setColor(Ui.LINE);
        p.setStrokeWidth(1);
        c.drawLine(0, mid, w, mid, p);
        int n = Recorder.ringCount;
        if (n == 0) {
            p.setColor(Ui.FAINT);
            p.setTextSize(Ui.dp(getContext(), 12));
            p.setTextAlign(Paint.Align.CENTER);
            p.setLetterSpacing(0.2f);
            c.drawText(Recorder.running ? "LISTENING…" : "READY", w / 2f, mid - Ui.dp(getContext(), 8), p);
            return;
        }
        float step = Ui.dp(getContext(), 3);
        int bars = (int) (w / step);
        p.setStrokeWidth(step * 0.6f);
        int len = Recorder.ring.length;
        for (int i = 0; i < bars; i++) {
            int idx = n - bars + i;
            if (idx < 0 || idx < n - len) continue;
            float a = Recorder.ring[idx % len];
            float hh = Math.max(1f, Ui.dbFrac(a) * half);
            p.setColor(a >= 0.999f ? Ui.REC : Recorder.running ? Ui.FG : Ui.DIM);
            float x = i * step + step / 2;
            c.drawLine(x, mid - hh, x, mid + hh, p);
        }
    }
}
