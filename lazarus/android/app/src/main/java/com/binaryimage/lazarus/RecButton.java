package com.binaryimage.lazarus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** The big button: red circle when ready, pulsing red square while recording. */
final class RecButton extends View {
    private boolean recording;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    RecButton(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Record button");
        setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.OvalShape())));
    }

    void setRecording(boolean on) {
        if (on != recording) {
            recording = on;
            setContentDescription(on ? "Stop recording button" : "Record button");
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, rad = Math.min(cx, cy);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(getContext(), 3));
        p.setColor(Ui.FG);
        c.drawCircle(cx, cy, rad - Ui.dp(getContext(), 2), p);
        p.setStyle(Paint.Style.FILL);
        if (recording) {
            double t = (System.currentTimeMillis() % 1200) / 1200.0;
            int alpha = (int) (180 + 75 * Math.cos(t * 2 * Math.PI));
            p.setColor((alpha << 24) | (Ui.REC & 0xFFFFFF));
            float s = rad * 0.42f;
            r.set(cx - s, cy - s, cx + s, cy + s);
            c.drawRoundRect(r, Ui.dp(getContext(), 6), Ui.dp(getContext(), 6), p);
        } else {
            p.setColor(Ui.REC);
            c.drawCircle(cx, cy, rad * 0.74f, p);
        }
    }
}
