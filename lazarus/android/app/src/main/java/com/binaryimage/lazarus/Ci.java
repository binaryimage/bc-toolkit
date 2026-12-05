package com.binaryimage.lazarus;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;

/** Only used by the build machine's emulator test: a few fake takes so every screen has something on it. */
final class Ci {
    private Ci() {}

    static void seed(Context c) {
        File d = Takes.dir(c);
        long now = System.currentTimeMillis();
        make(new File(d, "warehouse forklift [metal, loud].wav"), 2, 6000, 0, now - 3 * 3600_000L);
        make(new File(d, "rain gutter [water, drip, outside].wav"), 2, 9000, 1, now - 26 * 3600_000L);
        make(new File(d, "Take 3.wav"), 1, 3000, 2, now - 50 * 3600_000L);
    }

    private static void make(File f, int ch, int ms, int kind, long date) {
        if (f.exists()) return;
        int rate = 48000, n = rate * ms / 1000;
        byte[] b = new byte[n * ch * 3];
        Random r = new Random(kind * 7 + 1);
        int o = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate, v;
            if (kind == 0) {          // engine rumble with clanks, one clipped
                v = 0.25 * Math.sin(2 * Math.PI * 38 * t) * (0.6 + 0.4 * Math.sin(t * 3)) + 0.05 * (r.nextDouble() - 0.5);
                double k = (t % 1.3) / 1.3;
                if (k < 0.08) v += (r.nextDouble() - 0.5) * 1.6 * (1 - k / 0.08);
            } else if (kind == 1) {   // drips
                double k = (t % 0.47);
                v = 0.6 * Math.exp(-k * 40) * Math.sin(2 * Math.PI * (900 + 300 * Math.sin(t)) * k) + 0.01 * (r.nextDouble() - 0.5);
            } else {                  // quiet room tone
                v = 0.02 * (r.nextDouble() - 0.5) + 0.01 * Math.sin(2 * Math.PI * 60 * t);
            }
            for (int c = 0; c < ch; c++) {
                double x = Math.max(-1, Math.min(1, v * (c == 0 ? 1 : 0.85)));
                int s = (int) Math.round(x * 8388607);
                b[o++] = (byte) s; b[o++] = (byte) (s >> 8); b[o++] = (byte) (s >> 16);
            }
        }
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(Wav.header(rate, ch, 24, 1, b.length));
            out.write(b);
        } catch (Exception ignored) {
        }
        //noinspection ResultOfMethodCallIgnored
        f.setLastModified(date);
    }
}
