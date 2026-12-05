package com.binaryimage.lazarus;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * The mic engine. Asks for Android's UNPROCESSED source first (no noise suppression, no auto gain,
 * no echo cancel), in mono (the phone's raw mic is one mic; its "stereo" was just a copy), and streams 48 kHz 24-bit WAV straight to disk.
 * The header gets its sizes fixed every second, so a killed app still leaves a playable file.
 */
final class Recorder {
    static final int RATE = 48000;

    static volatile boolean running;
    static volatile long frames;
    static volatile float peakL, peakR;
    static volatile boolean clipL, clipR;
    static volatile int channels = 1;
    static volatile String source = "";
    static volatile String error;
    static volatile File file;
    /** Set when a take ends (button, notification or error): the screen opens it in the editor. */
    static volatile File pendingEdit;

    /** One loudness value per ~21 ms block, for the scrolling live waveform. */
    static final float[] ring = new float[4096];
    static volatile int ringCount;

    private static AudioRecord ar;
    private static Thread thread;

    private Recorder() {}

    static boolean rawSupported(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        return am != null && "true".equals(am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
    }

    static float takePeakL() { float v = peakL; peakL = 0; return v; }

    static float takePeakR() { float v = peakR; peakR = 0; return v; }

    /** Returns null when recording started, or a reason it couldn't. */
    static synchronized String start(Context c, File out, boolean stereo) {
        if (running) return null;
        boolean raw = rawSupported(c);
        int un = MediaRecorder.AudioSource.UNPROCESSED, vr = MediaRecorder.AudioSource.VOICE_RECOGNITION,
                mic = MediaRecorder.AudioSource.MIC, cam = MediaRecorder.AudioSource.CAMCORDER;
        int[][] mono = raw ? new int[][]{{un, 1}, {vr, 1}, {mic, 1}} : new int[][]{{vr, 1}, {mic, 1}};
        // stereo: the video mics sit at opposite ends of the phone, so it's real width
        int[][] tries = stereo
                ? new int[][]{{cam, 2}, {un, 2}, {vr, 2}, {mic, 2}, mono[0], mono[mono.length - 1]}
                : mono;
        AudioRecord got = null;
        String name = "";
        for (int[] t : tries) {
            int mask = t[1] == 2 ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;
            try {
                int min = AudioRecord.getMinBufferSize(RATE, mask, AudioFormat.ENCODING_PCM_FLOAT);
                if (min <= 0) continue;
                AudioRecord r = new AudioRecord(t[0], RATE, mask, AudioFormat.ENCODING_PCM_FLOAT, Math.max(min * 4, RATE * t[1] * 4 / 2));
                if (r.getState() != AudioRecord.STATE_INITIALIZED) { r.release(); continue; }
                r.startRecording();
                if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { r.release(); continue; }
                got = r;
                name = (t[0] == un ? "raw mic" : t[0] == vr ? "clean mic" : t[0] == cam ? "video mics" : "standard mic") + " · " + (t[1] == 2 ? "stereo" : "mono");
                break;
            } catch (SecurityException e) {
                return "Lazarus needs mic permission";
            } catch (Exception ignored) {
            }
        }
        if (got == null) return "Couldn't open the mic (is another app using it?)";
        killEffects(got.getAudioSessionId());
        int ch = got.getChannelCount();
        RandomAccessFile raf;
        try {
            raf = new RandomAccessFile(out, "rw");
            raf.setLength(0);
            raf.write(Wav.header(RATE, ch, 24, 1, 0));
        } catch (IOException e) {
            got.stop();
            got.release();
            return "Couldn't write the file";
        }
        ar = got;
        channels = ch;
        source = name;
        file = out;
        frames = 0;
        ringCount = 0;
        peakL = peakR = 0;
        clipL = clipR = false;
        error = null;
        pendingEdit = null;
        running = true;
        final AudioRecord r = got;
        thread = new Thread(() -> loop(r, raf, ch), "lazarus-rec");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
        return null;
    }

    static synchronized void stop() {
        running = false;
        Thread t = thread;
        if (t != null) {
            try { t.join(3000); } catch (InterruptedException ignored) {}
        }
        thread = null;
        ar = null;
    }

    private static void killEffects(int session) {
        try { if (AutomaticGainControl.isAvailable()) { AutomaticGainControl a = AutomaticGainControl.create(session); if (a != null) a.setEnabled(false); } } catch (Exception ignored) {}
        try { if (NoiseSuppressor.isAvailable()) { NoiseSuppressor n = NoiseSuppressor.create(session); if (n != null) n.setEnabled(false); } } catch (Exception ignored) {}
        try { if (AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler e = AcousticEchoCanceler.create(session); if (e != null) e.setEnabled(false); } } catch (Exception ignored) {}
    }

    private static void loop(AudioRecord r, RandomAccessFile raf, int ch) {
        int block = 1024;
        float[] buf = new float[block * ch];
        byte[] out = new byte[block * ch * 3];
        long data = 0, lastPatch = System.currentTimeMillis();
        try {
            while (running) {
                int n = r.read(buf, 0, buf.length, AudioRecord.READ_BLOCKING);
                if (n < 0) { error = "Mic stopped (error " + n + ")"; break; }
                if (n == 0) continue;
                n -= n % ch;
                float pl = 0, pr = 0;
                int o = 0;
                for (int i = 0; i < n; i++) {
                    float x = buf[i];
                    if (x > 1f) x = 1f; else if (x < -1f) x = -1f;
                    float a = Math.abs(x);
                    if (i % ch == 0) { if (a > pl) pl = a; } else if (a > pr) pr = a;
                    int v = Math.round(x * 8388607f);
                    out[o++] = (byte) v;
                    out[o++] = (byte) (v >> 8);
                    out[o++] = (byte) (v >> 16);
                }
                if (ch == 1) pr = pl;
                raf.write(out, 0, o);
                data += o;
                frames += n / ch;
                if (pl > peakL) peakL = pl;
                if (pr > peakR) peakR = pr;
                if (pl >= 0.999f) clipL = true;
                if (pr >= 0.999f) clipR = true;
                ring[ringCount % ring.length] = Math.max(pl, pr);
                ringCount++;
                long now = System.currentTimeMillis();
                if (now - lastPatch > 1000) { Wav.patchSizes(raf, data); lastPatch = now; }
            }
        } catch (IOException e) {
            error = "Write failed: " + e.getMessage();
        } finally {
            try { r.stop(); } catch (Exception ignored) {}
            r.release();
            try { Wav.patchSizes(raf, data); raf.close(); } catch (IOException ignored) {}
            pendingEdit = file;
            running = false;
        }
    }
}
