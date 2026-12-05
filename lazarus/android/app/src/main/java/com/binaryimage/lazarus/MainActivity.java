package com.binaryimage.lazarus;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends Activity {
    static final String PHONE_LINK = "com.microsoft.appmanager";
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Player player = new Player();
    private LiveView live;
    private Meter meter;
    private RecButton rec;
    private TextView timer, size, status, count, selCount, monoB, stereoB;
    private boolean stereo;
    private EditText search;
    private LinearLayout list, header, selBar;
    private final List<Takes.Take> takes = new ArrayList<>();
    private final Set<File> selected = new LinkedHashSet<>();
    private final Map<File, TextView> playBtns = new HashMap<>();
    private final Map<File, View> moreBtns = new HashMap<>();
    private boolean selectMode, ticking;
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("MMM d, h:mm a", Locale.US);
    private final Runnable tick = this::tick;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getBooleanExtra("ci_seed", false)) Ci.seed(this);
        setContentView(build());
        refresh();
        ci(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        setStereo(stereo);
        rec.setRecording(Recorder.running);
        schedule();
    }

    @Override protected void onPause() {
        super.onPause();
        player.stop();
        updatePlayIcons();
    }

    // ---------------------------------------------------------------- layout

    private View build() {
        Context c = this;
        int p = Ui.dp(c, 16);
        LinearLayout root = Ui.col(c);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(p, Ui.dp(c, 14), p, 0);
        root.setFitsSystemWindows(true);

        LinearLayout top = Ui.row(c);
        TextView title = Ui.text(c, "LAZARUS", 22, Ui.FG);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.3f);
        title.setSingleLine(true);
        top.addView(title, Ui.lp(WRAP, WRAP));
        status = Ui.text(c, "", 11, Ui.DIM);
        status.setGravity(Gravity.END);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(status, Ui.margins(Ui.lp(0, WRAP, 1), c, 12, 0, 0, 0));
        root.addView(top);

        LinearLayout card = Ui.col(c);
        card.setBackground(Ui.box(c, Ui.CARD, Ui.LINE, 16));
        card.setPadding(p, p, p, p);
        live = new LiveView(c);
        card.addView(live, Ui.lp(MATCH, Ui.dp(c, 84)));
        meter = new Meter(c);
        meter.setContentDescription("Level meter, tap to reset clip lights");
        card.addView(meter, Ui.margins(Ui.lp(MATCH, Ui.dp(c, 48)), c, 0, 12, 0, 0));
        LinearLayout r = Ui.row(c);
        LinearLayout tcol = Ui.col(c);
        timer = Ui.text(c, "0:00.0", 40, Ui.FG);
        timer.setTypeface(Typeface.MONOSPACE);
        timer.setContentDescription("Recording time");
        size = Ui.text(c, "48 kHz · 24-bit WAV", 12, Ui.DIM);
        tcol.addView(timer);
        tcol.addView(size);
        stereo = getSharedPreferences("lazarus", MODE_PRIVATE).getBoolean("stereo", false);
        LinearLayout ms = Ui.row(c);
        monoB = Ui.button(c, "Mono");
        monoB.setMinHeight(Ui.dp(c, 36));
        monoB.setContentDescription("Mono button");
        monoB.setOnClickListener(v -> setStereo(false));
        stereoB = Ui.button(c, "Stereo");
        stereoB.setMinHeight(Ui.dp(c, 36));
        stereoB.setContentDescription("Stereo button");
        stereoB.setOnClickListener(v -> setStereo(true));
        ms.addView(monoB, Ui.lp(WRAP, WRAP));
        ms.addView(stereoB, Ui.margins(Ui.lp(WRAP, WRAP), c, 8, 0, 0, 0));
        tcol.addView(ms, Ui.margins(Ui.lp(WRAP, WRAP), c, 0, 10, 0, 0));
        r.addView(tcol, Ui.lp(0, WRAP, 1));
        rec = new RecButton(c);
        rec.setOnClickListener(v -> toggleRec());
        r.addView(rec, Ui.lp(Ui.dp(c, 92), Ui.dp(c, 92)));
        card.addView(r, Ui.margins(Ui.lp(MATCH, WRAP), c, 0, 12, 0, 0));
        root.addView(card, Ui.margins(Ui.lp(MATCH, WRAP), c, 0, 12, 0, 0));

        header = Ui.row(c);
        count = Ui.label(c, "TAKES");
        header.addView(count, Ui.lp(WRAP, WRAP));
        search = Ui.field(c, "Search names + tags");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
        search.setContentDescription("Search field");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) { rebuildList(); }
        });
        header.addView(search, Ui.margins(Ui.lp(0, WRAP, 1), c, 14, 0, 0, 0));

        selBar = Ui.row(c);
        selBar.setVisibility(View.GONE);
        selCount = Ui.text(c, "", 15, Ui.FG);
        selCount.setTypeface(Typeface.DEFAULT_BOLD);
        selBar.addView(selCount, Ui.lp(0, WRAP, 1));
        TextView sSend = Ui.solid(c, "Send to PC");
        sSend.setContentDescription("Send selected to PC button");
        sSend.setOnClickListener(v -> send(new ArrayList<>(selected), true));
        selBar.addView(sSend, Ui.lp(WRAP, WRAP));
        TextView sDel = Ui.button(c, "Delete");
        sDel.setContentDescription("Delete selected button");
        sDel.setOnClickListener(v -> confirmDelete(new ArrayList<>(selected)));
        selBar.addView(sDel, Ui.margins(Ui.lp(WRAP, WRAP), c, 8, 0, 0, 0));
        TextView sX = Ui.button(c, "✕");
        sX.setContentDescription("Cancel selection");
        sX.setOnClickListener(v -> endSelect());
        selBar.addView(sX, Ui.margins(Ui.lp(Ui.dp(c, 48), WRAP), c, 8, 0, 0, 0));

        FrameLayout hdr = new FrameLayout(c);
        hdr.addView(header, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER_VERTICAL));
        hdr.addView(selBar, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER_VERTICAL));
        root.addView(hdr, Ui.margins(Ui.lp(MATCH, Ui.dp(c, 52)), c, 0, 14, 0, 4));

        ScrollView sv = new ScrollView(c);
        list = Ui.col(c);
        list.setPadding(0, 0, 0, Ui.dp(c, 24));
        sv.addView(list);
        root.addView(sv, Ui.lp(MATCH, 0, 1));
        return root;
    }

    private void setStereo(boolean on) {
        if (Recorder.running) { toast("Stop recording first"); return; }
        stereo = on;
        getSharedPreferences("lazarus", MODE_PRIVATE).edit().putBoolean("stereo", on).apply();
        Ui.setSolid(this, monoB, !on, Ui.FG);
        Ui.setSolid(this, stereoB, on, Ui.FG);
        updateStatus();
    }

    private void updateStatus() {
        if (Recorder.running) status.setText(Recorder.source.toUpperCase(Locale.US));
        else if (stereo) status.setText("STEREO · VIDEO MICS");
        else status.setText(Recorder.rawSupported(this) ? "MONO · RAW MIC" : "MONO · CLEAN MIC (NO RAW HERE)");
    }

    // ---------------------------------------------------------------- list

    private void refresh() {
        takes.clear();
        takes.addAll(Takes.all(this));
        selected.removeIf(f -> !f.exists());
        rebuildList();
    }

    private List<Takes.Take> visible() {
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.US);
        if (q.isEmpty()) return takes;
        List<Takes.Take> out = new ArrayList<>();
        for (Takes.Take t : takes) {
            boolean hit = t.name.toLowerCase(Locale.US).contains(q);
            for (String tag : t.tags) hit |= tag.toLowerCase(Locale.US).contains(q);
            if (hit) out.add(t);
        }
        return out;
    }

    private void rebuildList() {
        list.removeAllViews();
        playBtns.clear();
        moreBtns.clear();
        List<Takes.Take> vis = visible();
        count.setText("TAKES " + takes.size());
        if (takes.isEmpty()) {
            TextView e = Ui.text(this, "Nothing yet. Hit the red button and go dig something up.", 14, Ui.DIM);
            e.setPadding(0, Ui.dp(this, 24), 0, 0);
            list.addView(e);
        } else if (vis.isEmpty()) {
            TextView e = Ui.text(this, "No takes match that.", 14, Ui.DIM);
            e.setPadding(0, Ui.dp(this, 24), 0, 0);
            list.addView(e);
        }
        for (Takes.Take t : vis) {
            list.addView(row(t));
            list.addView(Ui.divider(this));
        }
        updatePlayIcons();
        updateSelBar();
    }

    private View row(Takes.Take t) {
        Context c = this;
        LinearLayout r = Ui.row(c);
        r.setPadding(Ui.dp(c, 4), Ui.dp(c, 10), 0, Ui.dp(c, 10));
        boolean sel = selected.contains(t.file);
        r.setBackground(Ui.ripple(c, Ui.box(c, sel ? 0xFF1E1E1E : Ui.BG, sel ? Ui.FG : 0, 8)));

        TextView play = Ui.text(c, "▶", 16, Ui.FG);
        play.setGravity(Gravity.CENTER);
        play.setBackground(Ui.ripple(c, Ui.box(c, Ui.BG, Ui.FAINT, 22)));
        play.setContentDescription("Play " + t.name);
        play.setOnClickListener(v -> { if (selectMode) toggleSel(t); else togglePlay(t); });
        playBtns.put(t.file, play);
        r.addView(play, Ui.lp(Ui.dp(c, 44), Ui.dp(c, 44)));

        LinearLayout mid = Ui.col(c);
        TextView nm = Ui.text(c, t.name, 16, Ui.FG);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(nm);
        if (!t.tags.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String s : t.tags) sb.append(sb.length() == 0 ? "" : "  ").append('#').append(s);
            TextView tg = Ui.text(c, sb, 12, Ui.DIM);
            tg.setSingleLine(true);
            tg.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(tg);
        }
        TextView meta = Ui.text(c, Ui.tenths(t.ms) + "  ·  " + (t.channels == 2 ? "stereo" : "mono") + "  ·  "
                + dateFmt.format(new Date(t.date)), 12, Ui.FAINT);
        mid.addView(meta);
        r.addView(mid, Ui.margins(Ui.lp(0, WRAP, 1), c, 12, 0, 8, 0));

        TextView send = Ui.button(c, "PC");
        send.setContentDescription("Send " + t.name + " to PC");
        send.setOnClickListener(v -> { java.util.List<File> one = new ArrayList<>(); one.add(t.file); send(one, true); });
        r.addView(send, Ui.lp(Ui.dp(c, 56), WRAP));

        TextView more = Ui.text(c, "⋮", 24, Ui.FG);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("More for " + t.name);
        more.setBackground(Ui.ripple(c, Ui.box(c, 0, 0, 22)));
        more.setOnClickListener(v -> menu(v, t));
        moreBtns.put(t.file, more);
        r.addView(more, Ui.lp(Ui.dp(c, 40), Ui.dp(c, 48)));

        r.setOnClickListener(v -> { if (selectMode) toggleSel(t); else togglePlay(t); });
        r.setOnLongClickListener(v -> { startSelect(t); return true; });
        return r;
    }

    private void menu(View anchor, Takes.Take t) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 6, 0, "Rename");
        pm.getMenu().add(0, 1, 0, "Edit / trim");
        pm.getMenu().add(0, 2, 1, "Send to PC");
        pm.getMenu().add(0, 3, 2, "Share to another app");
        pm.getMenu().add(0, 4, 3, "Select");
        pm.getMenu().add(0, 5, 4, "Delete");
        pm.setOnMenuItemClickListener(it -> {
            List<File> one = new ArrayList<>();
            one.add(t.file);
            switch (it.getItemId()) {
                case 6: rename(t); break;
                case 1: openEditor(t.file, false, false); break;
                case 2: send(one, true); break;
                case 3: send(one, false); break;
                case 4: startSelect(t); break;
                case 5: confirmDelete(one); break;
            }
            return true;
        });
        pm.show();
    }

    private void rename(Takes.Take t) {
        EditText f = Ui.field(this, "Name");
        f.setSingleLine(true);
        f.setText(t.name);
        f.setSelectAllOnFocus(true);
        f.setContentDescription("Rename field");
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        box.addView(f);
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Rename take")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Rename", (dd, w) -> {
                    String n = f.getText().toString().trim();
                    if (n.isEmpty() || n.equals(t.name)) return;
                    File dst = Takes.unique(t.file.getParentFile(), n, t.tags, t.file);
                    long date = t.file.lastModified();
                    if (t.file.renameTo(dst)) {
                        //noinspection ResultOfMethodCallIgnored
                        dst.setLastModified(date);
                        if (player.playing()) player.stop();
                    } else toast("Couldn't rename it");
                    refresh();
                })
                .create();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        f.requestFocus();
    }

    // ---------------------------------------------------------------- select

    private void startSelect(Takes.Take t) {
        selectMode = true;
        selected.add(t.file);
        rebuildList();
    }

    private void toggleSel(Takes.Take t) {
        if (!selected.remove(t.file)) selected.add(t.file);
        if (selected.isEmpty()) selectMode = false;
        rebuildList();
    }

    private void endSelect() {
        selectMode = false;
        selected.clear();
        rebuildList();
    }

    private void updateSelBar() {
        header.setVisibility(selectMode ? View.GONE : View.VISIBLE);
        selBar.setVisibility(selectMode ? View.VISIBLE : View.GONE);
        selCount.setText(selected.size() + " selected");
    }

    @Override public void onBackPressed() {
        if (selectMode) endSelect();
        else super.onBackPressed();
    }

    // ---------------------------------------------------------------- play

    private void togglePlay(Takes.Take t) {
        if (Recorder.running) return;
        if (t.file.equals(player.file) && player.playing()) {
            player.stop();
        } else {
            player.play(t.file, 0, -1, this::updatePlayIcons);
            schedule();
        }
        updatePlayIcons();
    }

    private void updatePlayIcons() {
        File f = player.playing() ? player.file : null;
        for (Map.Entry<File, TextView> e : playBtns.entrySet()) {
            boolean on = e.getKey().equals(f);
            e.getValue().setText(on ? "■" : "▶");
            e.getValue().setTextColor(on ? Ui.REC : Ui.FG);
        }
    }

    // ---------------------------------------------------------------- record

    private void toggleRec() {
        if (Recorder.running) {
            Recorder.stop();
            tick();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
            return;
        }
        player.stop();
        updatePlayIcons();
        meter.resetClip();
        File f = Takes.newTakeFile(this);
        String err = Recorder.start(this, f, stereo);
        if (err != null) {
            toast(err);
            return;
        }
        try {
            startForegroundService(new Intent(this, RecService.class));
        } catch (Exception ignored) {
            // still records while the screen is on
        }
        updateStatus();
        rec.setRecording(true);
        schedule();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 1 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) toggleRec();
        else if (code == 1) toast("Lazarus can't record without the mic permission");
    }

    private void schedule() {
        if (!ticking) {
            ticking = true;
            h.postDelayed(tick, 33);
        }
    }

    private void tick() {
        ticking = false;
        boolean on = Recorder.running;
        if (on) {
            long fr = Recorder.frames;
            timer.setText(Ui.tenths(fr * 1000 / Recorder.RATE));
            size.setText(Ui.mb(44 + fr * Recorder.channels * 3) + "  ·  48 kHz · 24-bit");
            meter.push(Recorder.takePeakL(), Recorder.takePeakR(), Recorder.clipL, Recorder.clipR);
        } else {
            meter.push(0, 0, false, false);
        }
        live.invalidate();
        rec.setRecording(on);
        if (!on && Recorder.pendingEdit != null) takeEnded();
        if (!player.playing()) updatePlayIcons();
        if (on || player.playing() || meter.active()) schedule();
    }

    private void takeEnded() {
        File f = Recorder.pendingEdit;
        Recorder.pendingEdit = null;
        stopService(new Intent(this, RecService.class));
        if (Recorder.error != null) toast(Recorder.error);
        long minBytes = 44 + (long) Recorder.channels * 3 * Recorder.RATE / 5;   // under 0.2 s is a misfire
        if (f != null && f.exists() && f.length() > minBytes) {
            refresh();
            openEditor(f, true, false);
        } else if (f != null) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            toast("Too short, tossed it");
            refresh();
        }
    }

    private void openEditor(File f, boolean isNew, boolean ciTrim) {
        startActivity(new Intent(this, EditActivity.class).putExtra("file", f.getAbsolutePath())
                .putExtra("new", isNew).putExtra("ci_trim", ciTrim).putExtra("ci_loop", ciTrim && getIntent().getBooleanExtra("ci_loop", false)));
    }

    // ---------------------------------------------------------------- share + delete

    private void send(List<File> files, boolean toPc) {
        if (files.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) uris.add(TakeProvider.uriFor(f));
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        i.setType("audio/wav");
        ClipData cd = ClipData.newRawUri("", uris.get(0));
        for (int k = 1; k < uris.size(); k++) cd.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(cd);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (toPc) {
            Intent pc = new Intent(i).setPackage(PHONE_LINK);
            if (!getPackageManager().queryIntentActivities(pc, 0).isEmpty()) {
                try {
                    startActivity(pc);
                    return;
                } catch (Exception ignored) {
                }
            }
            toast("Phone Link not found, pick where to send it");
        }
        startActivity(Intent.createChooser(i, files.size() == 1 ? "Send WAV" : "Send " + files.size() + " WAVs"));
    }

    private void confirmDelete(List<File> files) {
        if (files.isEmpty()) return;
        String what = files.size() == 1 ? "\"" + Takes.info(files.get(0)).name + "\"" : files.size() + " takes";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Delete " + what + "?")
                .setMessage("This can't be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    player.stop();
                    for (File f : files) //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    selectMode = false;
                    selected.clear();
                    refresh();
                })
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- build-machine test hooks

    private void ci(Intent in) {
        if (takes.isEmpty()) return;
        Takes.Take first = takes.get(0);
        if (in.getBooleanExtra("ci_menu", false)) h.postDelayed(() -> {
            View a = moreBtns.get(first.file);
            if (a != null) menu(a, first);
        }, 900);
        if (in.getBooleanExtra("ci_select", false)) {
            startSelect(first);
            if (takes.size() > 1) toggleSel(takes.get(1));
        }
        String q = in.getStringExtra("ci_search");
        if (q != null) search.setText(q);
        if (in.getBooleanExtra("ci_edit", false)) openEditor(first.file, false, true);
        if (in.getBooleanExtra("ci_rename", false)) h.postDelayed(() -> rename(first), 600);
        if (in.getBooleanExtra("ci_delete", false)) {
            List<File> one = new ArrayList<>();
            one.add(first.file);
            h.postDelayed(() -> confirmDelete(one), 600);
        }
    }
}
