package com.binaryimage.lazarus;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takes live as plain WAVs named "name [tag, tag].wav", so the name and tags ride along
 * to the PC and Ableton's browser search finds them.
 */
final class Takes {
    static final class Take {
        File file;
        String name;
        final List<String> tags = new ArrayList<>();
        long date, ms;
        int channels, rate, bits;
    }

    private static final Pattern P = Pattern.compile("^(.*?)(?: \\[([^\\]]*)\\])?\\.wav$", Pattern.CASE_INSENSITIVE);

    private Takes() {}

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "takes");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static Take info(File f) {
        Take t = new Take();
        t.file = f;
        Matcher m = P.matcher(f.getName());
        if (m.matches()) {
            t.name = m.group(1);
            if (m.group(2) != null) for (String s : m.group(2).split(",")) {
                s = s.trim();
                if (!s.isEmpty()) t.tags.add(s);
            }
        } else t.name = f.getName();
        t.date = f.lastModified();
        try {
            Wav w = Wav.read(f);
            t.ms = w.ms();
            t.channels = w.channels;
            t.rate = w.rate;
            t.bits = w.bits;
        } catch (IOException ignored) {
        }
        return t;
    }

    static List<Take> all(Context c) {
        File[] fs = dir(c).listFiles((d, n) -> n.toLowerCase().endsWith(".wav"));
        List<Take> out = new ArrayList<>();
        if (fs == null) return out;
        for (File f : fs) out.add(info(f));
        out.sort((a, b) -> Long.compare(b.date, a.date));
        return out;
    }

    static String clean(String s) {
        return s.replaceAll("[\\\\/:*?\"<>|\\[\\]\\r\\n\\t]", " ").replaceAll("\\s+", " ").trim();
    }

    static List<String> parseTags(String s) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String t : s.split(",")) {
            t = clean(t);
            if (!t.isEmpty()) set.add(t.toLowerCase());
        }
        return new ArrayList<>(set);
    }

    static String fileName(String name, List<String> tags) {
        String n = clean(name);
        if (n.isEmpty()) n = "Untitled";
        if (n.length() > 80) n = n.substring(0, 80).trim();
        StringBuilder sb = new StringBuilder(n);
        if (!tags.isEmpty()) sb.append(" [").append(String.join(", ", tags)).append("]");
        return sb.append(".wav").toString();
    }

    /** A free file name; self counts as free so saving without a rename keeps the same file. */
    static File unique(File dir, String name, List<String> tags, File self) {
        File f = new File(dir, fileName(name, tags));
        if (!f.exists() || f.equals(self)) return f;
        for (int i = 2; i < 10000; i++) {
            f = new File(dir, fileName(name + " " + i, tags));
            if (!f.exists() || f.equals(self)) return f;
        }
        return f;
    }

    /** "Take 12.wav", counting up forever so names never come back around. */
    static File newTakeFile(Context c) {
        SharedPreferences p = c.getSharedPreferences("lazarus", Context.MODE_PRIVATE);
        int n = p.getInt("take", 1);
        File d = dir(c), f;
        while ((f = new File(d, "Take " + n + ".wav")).exists()) n++;
        p.edit().putInt("take", n + 1).apply();
        return f;
    }

    /** Most used tags first, for the quick-tag chips. */
    static List<String> recentTags(Context c, int max) {
        Map<String, Integer> count = new HashMap<>();
        for (Take t : all(c)) for (String s : t.tags) count.merge(s, 1, Integer::sum);
        List<String> out = new ArrayList<>(count.keySet());
        out.sort((a, b) -> count.get(b) - count.get(a));
        if (out.size() < max) for (String s : Arrays.asList("outside", "metal", "water", "machine", "voice", "drone", "hit", "noise"))
            if (out.size() < max && !out.contains(s)) out.add(s);
        return out.subList(0, Math.min(max, out.size()));
    }
}
