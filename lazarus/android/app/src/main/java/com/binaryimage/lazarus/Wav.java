package com.binaryimage.lazarus;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/** Reads and writes plain WAV files (8/16/24/32-bit PCM and 32-bit float). */
final class Wav {
    int format, channels, rate, bits;
    long dataOff, dataLen;

    int bpf() { return channels * bits / 8; }

    long frames() { return bpf() == 0 ? 0 : dataLen / bpf(); }

    long ms() { return rate == 0 ? 0 : frames() * 1000 / rate; }

    static int le16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }

    static int le32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
    }

    static void put32(byte[] b, int o, long v) {
        b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); b[o + 2] = (byte) (v >> 16); b[o + 3] = (byte) (v >> 24);
    }

    static void put16(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); }

    static Wav read(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long len = r.length();
            if (len < 12) throw new IOException("not a wav");
            byte[] h = new byte[12];
            r.readFully(h);
            if (!"RIFF".equals(new String(h, 0, 4, StandardCharsets.US_ASCII))
                    || !"WAVE".equals(new String(h, 8, 4, StandardCharsets.US_ASCII))) throw new IOException("not a wav");
            Wav w = new Wav();
            boolean fmt = false;
            long p = 12;
            byte[] ck = new byte[8];
            while (p + 8 <= len) {
                r.seek(p);
                r.readFully(ck);
                String id = new String(ck, 0, 4, StandardCharsets.US_ASCII);
                long size = le32(ck, 4) & 0xffffffffL;
                if (id.equals("fmt ")) {
                    byte[] fb = new byte[16];
                    r.readFully(fb);
                    w.format = le16(fb, 0);
                    w.channels = le16(fb, 2);
                    w.rate = le32(fb, 4);
                    w.bits = le16(fb, 14);
                    if (w.format == 0xFFFE && size >= 26) {
                        byte[] ext = new byte[10];
                        r.readFully(ext);
                        w.format = le16(ext, 8);
                    }
                    fmt = true;
                } else if (id.equals("data")) {
                    w.dataOff = p + 8;
                    long rest = len - w.dataOff;
                    // a header that never got its final size (app killed mid-take) still plays: use the rest of the file
                    w.dataLen = (size == 0 || size == 0xffffffffL || size > rest) ? rest : size;
                    break;
                }
                p += 8 + size + (size & 1);
            }
            if (!fmt || w.dataOff == 0 || w.channels <= 0 || w.bits <= 0) throw new IOException("bad wav");
            w.dataLen -= w.dataLen % w.bpf();
            return w;
        }
    }

    /** Reads up to n frames starting at frame into out (interleaved floats). Returns frames read. */
    int readFloats(RandomAccessFile r, long frame, float[] out, int n, byte[] scratch) throws IOException {
        int bpf = bpf();
        long avail = frames() - frame;
        int k = (int) Math.min(n, avail);
        if (k <= 0) return 0;
        r.seek(dataOff + frame * bpf);
        r.readFully(scratch, 0, k * bpf);
        int samples = k * channels, bps = bits / 8;
        for (int i = 0; i < samples; i++) {
            int o = i * bps;
            float v;
            if (format == 3 && bits == 32) v = Float.intBitsToFloat(le32(scratch, o));
            else if (bits == 16) v = (short) le16(scratch, o) / 32768f;
            else if (bits == 24) v = ((scratch[o] & 0xff) | ((scratch[o + 1] & 0xff) << 8) | (scratch[o + 2] << 16)) / 8388608f;
            else if (bits == 32) v = le32(scratch, o) / 2147483648f;
            else if (bits == 8) v = ((scratch[o] & 0xff) - 128) / 128f;
            else v = 0f;
            out[i] = v;
        }
        return k;
    }

    /** Loudest sample per slice, for drawing the waveform. */
    static float[] peaks(File f, int buckets) throws IOException {
        Wav w = read(f);
        float[] pk = new float[buckets];
        long total = w.frames();
        if (total == 0) return pk;
        int chunk = 8192, ch = w.channels;
        float[] buf = new float[chunk * ch];
        byte[] s = new byte[chunk * w.bpf()];
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long pos = 0;
            while (pos < total) {
                int n = w.readFloats(r, pos, buf, chunk, s);
                if (n <= 0) break;
                for (int i = 0; i < n; i++) {
                    int b = (int) ((pos + i) * buckets / total);
                    float m = 0;
                    for (int c = 0; c < ch; c++) {
                        float a = Math.abs(buf[i * ch + c]);
                        if (a > m) m = a;
                    }
                    if (m > pk[b]) pk[b] = m;
                }
                pos += n;
            }
        }
        return pk;
    }

    static byte[] header(int rate, int ch, int bits, int format, long dataLen) {
        byte[] h = new byte[44];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, h, 0, 4);
        put32(h, 4, 36 + dataLen);
        System.arraycopy("WAVEfmt ".getBytes(StandardCharsets.US_ASCII), 0, h, 8, 8);
        put32(h, 16, 16);
        put16(h, 20, format);
        put16(h, 22, ch);
        put32(h, 24, rate);
        put32(h, 28, (long) rate * ch * bits / 8);
        put16(h, 32, ch * bits / 8);
        put16(h, 34, bits);
        System.arraycopy("data".getBytes(StandardCharsets.US_ASCII), 0, h, 36, 4);
        put32(h, 40, dataLen);
        return h;
    }

    /** Fixes the two size fields of a 44-byte header, leaving the write position where it was. */
    static void patchSizes(RandomAccessFile r, long dataLen) throws IOException {
        long pos = r.getFilePointer();
        byte[] b = new byte[4];
        put32(b, 0, 36 + dataLen);
        r.seek(4);
        r.write(b);
        put32(b, 0, dataLen);
        r.seek(40);
        r.write(b);
        r.seek(pos);
    }

    /** Copies frames [f0, f1) of src into a new file dst, same format. This is how the trim is applied. */
    static void copyRegion(File src, Wav w, long f0, long f1, File dst) throws IOException {
        long bytes = (f1 - f0) * w.bpf();
        try (RandomAccessFile in = new RandomAccessFile(src, "r"); RandomAccessFile out = new RandomAccessFile(dst, "rw")) {
            out.setLength(0);
            out.write(header(w.rate, w.channels, w.bits, w.format == 3 ? 3 : 1, bytes));
            in.seek(w.dataOff + f0 * w.bpf());
            byte[] buf = new byte[1 << 20];
            long left = bytes;
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n <= 0) break;
                out.write(buf, 0, n);
                left -= n;
            }
        }
    }

    /** Loudest sample in [f0, f1). same[0] comes back true when a stereo file's two sides are identical. */
    static float regionPeak(File f, Wav w, long f0, long f1, boolean[] same) throws IOException {
        int chunk = 8192, ch = w.channels;
        float[] buf = new float[chunk * ch];
        byte[] sc = new byte[chunk * w.bpf()];
        float pk = 0;
        boolean eq = ch == 2;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long pos = f0;
            while (pos < f1) {
                int n = w.readFloats(r, pos, buf, (int) Math.min(chunk, f1 - pos), sc);
                if (n <= 0) break;
                for (int i = 0; i < n * ch; i++) {
                    float a = Math.abs(buf[i]);
                    if (a > pk) pk = a;
                }
                if (eq) for (int i = 0; i < n; i++) if (buf[i * 2] != buf[i * 2 + 1]) { eq = false; break; }
                pos += n;
            }
        }
        if (same != null && same.length > 0) same[0] = eq;
        return pk;
    }

    /** Writes [f0, f1) of src as 24-bit PCM, times gain, folded to mono if asked. Used for trim + boost. */
    static void render(File src, Wav w, long f0, long f1, File dst, float gain, boolean mono) throws IOException {
        int ch = w.channels, outCh = mono ? 1 : ch, chunk = 8192;
        float[] buf = new float[chunk * ch];
        byte[] sc = new byte[chunk * w.bpf()];
        byte[] out = new byte[chunk * outCh * 3];
        try (RandomAccessFile in = new RandomAccessFile(src, "r"); RandomAccessFile o = new RandomAccessFile(dst, "rw")) {
            o.setLength(0);
            o.write(header(w.rate, outCh, 24, 1, (f1 - f0) * outCh * 3));
            long pos = f0;
            while (pos < f1) {
                int n = w.readFloats(in, pos, buf, (int) Math.min(chunk, f1 - pos), sc);
                if (n <= 0) break;
                int k = 0;
                for (int i = 0; i < n; i++) {
                    for (int c = 0; c < outCh; c++) {
                        float x;
                        if (mono) { x = 0; for (int q = 0; q < ch; q++) x += buf[i * ch + q]; x /= ch; }
                        else x = buf[i * ch + c];
                        x *= gain;
                        if (x > 1f) x = 1f; else if (x < -1f) x = -1f;
                        int v = Math.round(x * 8388607f);
                        out[k++] = (byte) v; out[k++] = (byte) (v >> 8); out[k++] = (byte) (v >> 16);
                    }
                }
                o.write(out, 0, k);
                pos += n;
            }
        }
    }
}
