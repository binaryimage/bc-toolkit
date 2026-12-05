package com.binaryimage.lazarus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** After every take (or from a take's menu): trim the ends, name it, tag it. No effects, that's Ableton's job. */
public final class EditActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Player player = new Player();
    private File file;
    private Wav wav;
    private boolean isNew, busy;
    private WaveView wave;
    private TextView inT, outT, lenT, play, save, loopB;
    private boolean looping;
    private EditText name, tags;
    private LinearLayout chips;
    private final Runnable tick = this::tick;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String path = getIntent().getStringExtra("file");
        isNew = getIntent().getBooleanExtra("new", false);
        file = path == null ? null : new File(path);
        try {
            if (file == null) throw new IOException("no file");
            wav = Wav.read(file);
        } catch (IOException e) {
            Toast.makeText(this, "Couldn't open that take", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setContentView(build());
        updateTimes();
        File f = file;
        new Thread(() -> {
            float[] pk;
            try { pk = Wav.peaks(f, 1600); } catch (IOException e) { pk = new float[1]; }
            float[] fp = pk;
            h.post(() -> {
                wave.setPeaks(fp);
                if (getIntent().getBooleanExtra("ci_trim", false)) wave.setTrim(0.12f, 0.8f);
                if (getIntent().getBooleanExtra("ci_loop", false)) toggleLoop();
            });
        }, "lazarus-peaks").start();
    }

    private View build() {
        Context c = this;
        Takes.Take t = Takes.info(file);
        int p = Ui.dp(c, 16);
        ScrollView sv = new ScrollView(c);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Ui.BG);
        sv.setFitsSystemWindows(true);
        LinearLayout root = Ui.col(c);
        root.setPadding(p, Ui.dp(c, 14), p, p);
        sv.addView(root);

        LinearLayout top = Ui.row(c);
        TextView title = Ui.text(c, isNew ? "NEW TAKE" : "EDIT TAKE", 20, Ui.FG);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.25f);
        top.addView(title, Ui.lp(0, WRAP, 1));
        TextView fmt = Ui.text(c, (wav.channels == 2 ? "STEREO" : "MONO") + " · " + wav.bits + "-BIT · " + (wav.rate / 1000) + " KHZ", 11, Ui.DIM);
        top.addView(fmt);
        root.addView(top);

        wave = new WaveView(c);
        wave.setContentDescription("Waveform with trim handles");
        wave.setListener(done -> {
            updateTimes();
            // let go of a handle while it's playing: pick up the new in/out right away
            if (done && player.playing()) startPlay();
        });
        root.addView(wave, Ui.margins(Ui.lp(MATCH, Ui.dp(c, 200)), c, 0, 14, 0, 0));

        LinearLayout times = Ui.row(c);
        inT = Ui.text(c, "", 13, Ui.FG);
        inT.setTypeface(Typeface.MONOSPACE);
        lenT = Ui.text(c, "", 13, Ui.DIM);
        lenT.setGravity(Gravity.CENTER);
        lenT.setTypeface(Typeface.MONOSPACE);
        outT = Ui.text(c, "", 13, Ui.FG);
        outT.setGravity(Gravity.END);
        outT.setTypeface(Typeface.MONOSPACE);
        times.addView(inT, Ui.lp(0, WRAP, 1));
        times.addView(lenT, Ui.lp(0, WRAP, 1));
        times.addView(outT, Ui.lp(0, WRAP, 1));
        root.addView(times, Ui.margins(Ui.lp(MATCH, WRAP), c, 0, 8, 0, 0));
        TextView hint = Ui.text(c, "Drag the white handles to cut off the dead air. LOOP repeats what's between them.", 12, Ui.FAINT);
        root.addView(hint, Ui.margins(Ui.lp(MATCH, WRAP), c, 0, 4, 0, 0));

        LinearLayout btns = Ui.row(c);
        play = Ui.solid(c, "▶  Play");
        play.setContentDescription("Play button");
        play.setOnClickListener(v -> togglePlay());
        btns.addView(play, Ui.lp(0, WRAP, 1));
        loopB = Ui.button(c, "Loop");
        loopB.setContentDescription("Loop off");
        loopB.setOnClickListener(v -> toggleLoop());
        btns.addView(loopB, Ui.margins(Ui.lp(0, WRAP, 1), c, 10, 0, 0, 0));
        TextView reset = Ui.button(c, "Reset");
        reset.setContentDescription("Reset trim button");
        reset.setOnClickListener(v -> wave.setTrim(0f, 1f));
        btns.addView(reset, Ui.margins(Ui.lp(0, WRAP, 1), c, 10, 0, 0, 0));
        root.addView(btns, Ui.margins(Ui.lp(MATCH, WRAP), c, 0, 14, 0, 0));

        root.addView(Ui.label(c, "NAME"), Ui.margins(Ui.lp(WRAP, WRAP), c, 0, 22, 0, 6));
        name = Ui.field(c, t.name);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setContentDescription("Name field");
        if (!isNew) name.setText(t.name);
        root.addView(name, Ui.lp(MATCH, WRAP));

        root.addView(Ui.label(c, "TAGS"), Ui.margins(Ui.lp(WRAP, WRAP), c, 0, 16, 0, 6));
        tags = Ui.field(c, "metal, loud, outside");
        tags.setSingleLine(true);
        tags.setContentDescription("Tags field");
        tags.setText(String.join(", ", t.tags));
        root.addView(tags, Ui.lp(MATCH, WRAP));

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        chips = Ui.row(c);
        hs.addView(chips);
        for (String s : Takes.recentTags(c, 14)) {
            TextView chip = Ui.button(c, "#" + s);
            chip.setAllCaps(false);
            chip.setMinHeight(Ui.dp(c, 36));
            chip.setTextSize(13);
            chip.setContentDescription("Tag " + s);
            chip.setOnClickListener(v -> toggleTag(s));
            chips.addView(chip, Ui.margins(Ui.lp(WRAP, WRAP), c, 0, 0, 8, 0));
        }
        root.addView(hs, Ui.margins(Ui.lp(MATCH, WRAP), c, 0, 10, 0, 0));

        View spacer = new View(c);
        root.addView(spacer, Ui.lp(MATCH, Ui.dp(c, 24), 1));

        LinearLayout bottom = Ui.row(c);
        TextView del = Ui.button(c, isNew ? "Discard" : "Delete");
        del.setTextColor(Ui.WARN);
        del.setContentDescription(isNew ? "Discard button" : "Delete button");
        del.setOnClickListener(v -> confirmDelete());
        bottom.addView(del, Ui.lp(0, WRAP, 1));
        save = Ui.solid(c, "Save");
        save.setContentDescription("Save button");
        save.setOnClickListener(v -> save());
        bottom.addView(save, Ui.margins(Ui.lp(0, WRAP, 2), c, 10, 0, 0, 0));
        root.addView(bottom, Ui.lp(MATCH, WRAP));
        return sv;
    }

    private void toggleTag(String s) {
        List<String> cur = Takes.parseTags(tags.getText().toString());
        if (!cur.remove(s)) cur.add(s);
        tags.setText(String.join(", ", cur));
        tags.setSelection(tags.getText().length());
    }

    private long f0() { return (long) (wave.in * wav.frames()); }

    private long f1() { return wave.out >= 1f ? wav.frames() : (long) (wave.out * wav.frames()); }

    private void updateTimes() {
        long a = f0() * 1000 / wav.rate, b = f1() * 1000 / wav.rate;
        inT.setText("IN " + Ui.tenths(a));
        outT.setText("OUT " + Ui.tenths(b));
        lenT.setText(Ui.tenths(b - a));
    }

    private void togglePlay() {
        if (player.playing()) {
            player.stop();
            wave.playhead = -1;
            wave.invalidate();
        } else startPlay();
        updatePlay();
    }

    private void startPlay() {
        h.removeCallbacks(tick);
        player.loop = looping;
        player.play(file, f0(), f1(), () -> { wave.playhead = -1; wave.invalidate(); updatePlay(); });
        h.postDelayed(tick, 30);
        updatePlay();
    }

    private void toggleLoop() {
        looping = !looping;
        player.loop = looping;
        Ui.setSolid(this, loopB, looping, Ui.REC);
        loopB.setContentDescription(looping ? "Loop on" : "Loop off");
        if (looping && !player.playing()) startPlay();
    }

    private void updatePlay() {
        boolean on = player.playing();
        play.setText(on ? "■  Stop" : "▶  Play");
        play.setContentDescription(on ? "Stop button" : "Play button");
    }

    private void tick() {
        if (!player.playing()) { updatePlay(); return; }
        long fr = wav.frames();
        wave.playhead = fr == 0 ? -1 : Math.min(1f, player.position() / (float) fr);
        wave.invalidate();
        updatePlay();
        h.postDelayed(tick, 30);
    }

    private void save() {
        if (busy) return;
        busy = true;
        player.stop();
        save.setText("Saving…");
        String typed = name.getText().toString().trim();
        String nm = typed.isEmpty() ? Takes.info(file).name : typed;
        List<String> tg = Takes.parseTags(tags.getText().toString());
        long a = f0(), b = f1(), total = wav.frames();
        new Thread(() -> {
            String err = null;
            try {
                File dir = file.getParentFile();
                File dst = Takes.unique(dir, nm, tg, file);
                long date = file.lastModified();
                if (a > 0 || b < total) {
                    File tmp = new File(dir, ".trim.tmp");
                    Wav.copyRegion(file, wav, a, b, tmp);
                    if (!file.delete()) throw new IOException("couldn't replace the old file");
                    if (!tmp.renameTo(dst)) throw new IOException("couldn't rename");
                    //noinspection ResultOfMethodCallIgnored
                    dst.setLastModified(date);
                } else if (!dst.equals(file) && !file.renameTo(dst)) {
                    throw new IOException("couldn't rename");
                }
            } catch (IOException e) {
                err = e.getMessage();
            }
            String fe = err;
            h.post(() -> {
                busy = false;
                if (fe != null) {
                    save.setText("Save");
                    Toast.makeText(this, "Save failed: " + fe, Toast.LENGTH_LONG).show();
                } else {
                    setResult(RESULT_OK);
                    finish();
                }
            });
        }, "lazarus-save").start();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(isNew ? "Toss this take?" : "Delete this take?")
                .setMessage("This can't be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton(isNew ? "Discard" : "Delete", (d, w) -> {
                    player.stop();
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                    finish();
                })
                .show();
    }

    /** Back keeps your name, tags and trim, same as Save, so nothing typed gets lost. */
    @Override public void onBackPressed() { save(); }

    @Override protected void onPause() {
        super.onPause();
        if (player.playing()) { player.stop(); wave.playhead = -1; updatePlay(); }
    }
}
