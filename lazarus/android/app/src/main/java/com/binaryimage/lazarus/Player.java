package com.binaryimage.lazarus;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.RandomAccessFile;

/** Plays a WAV (or just the trimmed part of one) on its own thread. */
final class Player {
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stop;
    private volatile Thread thread;
    private volatile AudioTrack track;
    private volatile long start;
    private volatile long span;
    /** Repeat the region until stopped. Can be flipped while it plays. */
    volatile boolean loop;
    volatile File file;

    boolean playing() {
        Thread t = thread;
        return t != null && t.isAlive();
    }

    /** Frame being heard right now. */
    long position() {
        AudioTrack a = track;
        if (a == null) return start;
        try {
            long h = a.getPlaybackHeadPosition() & 0xffffffffL;
            long sp = span;
            return start + (sp > 0 ? h % sp : h);
        } catch (Exception e) { return start; }
    }

    /** f1 <= 0 means to the end. onDone runs on the main thread when it finishes on its own. */
    void play(File f, long f0, long f1, Runnable onDone) {
        stop();
        stop = false;
        file = f;
        start = f0;
        span = 0;
        Thread t = new Thread(() -> {
            boolean natural = run(f, f0, f1);
            main.post(() -> {
                if (file == f) file = null;
                if (natural && onDone != null) onDone.run();
            });
        }, "lazarus-play");
        thread = t;
        t.start();
    }

    void stop() {
        stop = true;
        AudioTrack a = track;
        if (a != null) try { a.pause(); a.flush(); } catch (Exception ignored) {}
        Thread t = thread;
        if (t != null) try { t.join(800); } catch (InterruptedException ignored) {}
        thread = null;
        file = null;
    }

    private boolean run(File f, long f0, long f1) {
        AudioTrack a = null;
        try {
            Wav w = Wav.read(f);
            long end = f1 <= 0 || f1 > w.frames() ? w.frames() : f1;
            int ch = Math.min(2, w.channels);
            int mask = ch == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
            int min = AudioTrack.getMinBufferSize(w.rate, mask, AudioFormat.ENCODING_PCM_FLOAT);
            a = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(w.rate).setChannelMask(mask).build())
                    .setBufferSizeInBytes(Math.max(min, w.rate * ch * 4 / 5))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            track = a;
            a.play();
            int chunk = 4096;
            float[] buf = new float[chunk * w.channels];
            float[] two = new float[chunk * ch];
            byte[] s = new byte[chunk * w.bpf()];
            long pos = f0, written = 0;
            span = end - f0;
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
                while (!stop) {
                    if (pos >= end) {
                        if (!loop || end <= f0) break;
                        pos = f0;   // straight back to the in-point: no gap, so you hear the real seam
                    }
                    int n = w.readFloats(r, pos, buf, (int) Math.min(chunk, end - pos), s);
                    if (n <= 0) break;
                    float[] src = buf;
                    if (w.channels != ch) {   // more than stereo: just the first two
                        for (int i = 0; i < n; i++) { two[i * 2] = buf[i * w.channels]; two[i * 2 + 1] = buf[i * w.channels + 1]; }
                        src = two;
                    }
                    a.write(src, 0, n * ch, AudioTrack.WRITE_BLOCKING);
                    pos += n;
                    written += n;
                }
            }
            long total = written;
            long deadline = System.currentTimeMillis() + 2000;
            while (!stop && (a.getPlaybackHeadPosition() & 0xffffffffL) < total && System.currentTimeMillis() < deadline) {
                Thread.sleep(15);
            }
            return !stop;
        } catch (Exception e) {
            return !stop;
        } finally {
            track = null;
            if (a != null) try { a.pause(); a.flush(); a.release(); } catch (Exception ignored) {}
        }
    }
}
