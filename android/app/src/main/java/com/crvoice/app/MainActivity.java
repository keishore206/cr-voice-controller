package com.crvoice.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Locale;

/** Setup + control screen. */
public final class MainActivity extends Activity implements ControlService.Ui {
    static final int REQ_CAPTURE = 7, REQ_PERM = 8;
    static final int BG = 0xff04050d, TEXT = 0xffeef1ff, DIM = 0xff8a93c9, CYAN = 0xff3fe3ff, VIOLET = 0xffb45cff,
            GREEN = 0xff22e6a0, AMBER = 0xffffc83d, RED = 0xffff5470, BLUE = 0xff5b7cff;
    private float dp;
    private TextView accBtn, micBtn, startBtn, statusTv, handTv, logTv;
    private final ArrayDeque<String> log = new ArrayDeque<>();
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("crvoice", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * dp);
        col.setPadding(pad, (int) (28 * dp), pad, pad);
        sv.addView(col);
        setContentView(sv);

        TextView title = text("CR Voice", 30, TEXT, true);
        title.setShadowLayer(18 * dp, 0, 0, VIOLET);
        col.addView(title);
        col.addView(text("Voice → Action · offline speech · the card moves when you speak", 14, DIM, false));
        statusTv = text("", 15, GREEN, true);
        statusTv.setPadding(0, (int) (12 * dp), 0, (int) (6 * dp));
        col.addView(statusTv);

        col.addView(section("1  ·  Card control + glowing border"));
        accBtn = button("", CYAN);
        accBtn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(accBtn);
        TextView hint = text("Settings → Accessibility → Installed apps → CR Voice controller → ON.\n"
                + "Android 13+: if it is greyed out (\"restricted setting\"), open App info for CR Voice → ⋮ → "
                + "\"Allow restricted settings\", then try again.", 12.5f, DIM, false);
        col.addView(hint);
        TextView appInfo = button("Open App info", BLUE);
        appInfo.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        col.addView(appInfo);

        col.addView(section("2  ·  Microphone"));
        micBtn = button("", CYAN);
        micBtn.setOnClickListener(v -> askPerms());
        col.addView(micBtn);

        col.addView(section("3  ·  Start"));
        startBtn = button("", GREEN);
        startBtn.setOnClickListener(v -> toggle());
        col.addView(startBtn);
        col.addView(text("START asks to record the screen (choose \"Entire screen\"): the app reads which cards are in "
                + "your hand and your elixir. Nothing is saved or sent anywhere. Then it opens Clash Royale.", 12.5f, DIM, false));

        col.addView(section("Options"));
        col.addView(toggleRow("Drag the card to the spot (off: tap card, then tap spot)", "drag"));
        col.addView(toggleRow("Wait for elixir before playing", "wait"));
        TextView test = button("Test the glow", VIOLET);
        test.setOnClickListener(v -> testGlow());
        col.addView(test);

        col.addView(section("Hand"));
        handTv = text("—", 15, TEXT, false);
        col.addView(handTv);

        col.addView(section("Type a command (backup)"));
        EditText et = new EditText(this);
        et.setHint("giant right bridge then musketeer behind the king");
        et.setHintTextColor(0xff4b5388);
        et.setTextColor(TEXT);
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_SEND);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setBackground(box(0xff0c0f2b, BLUE, 14));
        et.setPadding(pad, pad / 2, pad, pad / 2);
        et.setOnEditorActionListener((v, id, ev) -> {
            String s = et.getText().toString().trim();
            et.setText("");
            ControlService cs = ControlService.inst;
            if (s.isEmpty()) return true;
            if (cs == null) onLog("press START first");
            else {
                startGame();
                new Thread(() -> { SystemClock.sleep(1500); cs.submit(s, SystemClock.uptimeMillis()); }).start();
            }
            return true;
        });
        col.addView(et);

        col.addView(section("Learn your deck (when you change cards)"));
        col.addView(text("Start a Training Camp battle, type the 4 cards in your hand (left → right), press LEARN, "
                + "then switch to the game within 4 seconds.", 12.5f, DIM, false));
        LinearLayout row = new LinearLayout(this);
        EditText[] names = new EditText[4];
        for (int i = 0; i < 4; i++) {
            names[i] = new EditText(this);
            names[i].setHint("card " + (i + 1));
            names[i].setHintTextColor(0xff4b5388);
            names[i].setTextColor(TEXT);
            names[i].setTextSize(13);
            names[i].setSingleLine(true);
            row.addView(names[i], new LinearLayout.LayoutParams(0, -2, 1));
        }
        col.addView(row);
        TextView learn = button("LEARN (4 s)", AMBER);
        learn.setOnClickListener(v -> {
            ControlService cs = ControlService.inst;
            if (cs == null) { onLog("press START first"); return; }
            String[] n = new String[4];
            for (int i = 0; i < 4; i++) n[i] = names[i].getText().toString();
            onLog("switch to the game now…");
            startGame();
            new Thread(() -> {
                SystemClock.sleep(4000);
                String r = cs.learn(n);
                ControlService.uiLog(r);
            }).start();
        });
        col.addView(learn);

        col.addView(section("Log"));
        logTv = text("", 12, DIM, false);
        logTv.setTypeface(Typeface.MONOSPACE);
        col.addView(logTv);

        TextView foot = text("Use it in Training Camp or friendly battles only, never in ranked play. "
                + "Fan project, not affiliated with or endorsed by Supercell.", 11.5f, 0xff4b5388, false);
        foot.setPadding(0, (int) (18 * dp), 0, 0);
        col.addView(foot);
    }

    @Override protected void onResume() {
        super.onResume();
        ControlService.ui = this;
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        if (ControlService.ui == this) ControlService.ui = null;
    }

    // ---------- actions ----------
    private boolean accOn() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(getPackageName() + "/");
    }

    private boolean micOn() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    private void askPerms() {
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, REQ_PERM);
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERM);
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { refresh(); }

    private void toggle() {
        if (ControlService.inst != null) {
            startService(new Intent(this, ControlService.class).setAction(ControlService.ACTION_STOP));
            startBtn.postDelayed(this::refresh, 400);
            return;
        }
        if (!micOn()) { askPerms(); return; }
        if (!accOn()) onLog("tip: turn on step 1 so the app can move the cards and show the glow");
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CAPTURE) return;
        if (res != RESULT_OK || data == null) { onLog("screen capture was not allowed - the app needs it to see your hand"); return; }
        ControlService.start(this, res, data);
        startBtn.postDelayed(() -> { refresh(); startGame(); }, 900);
    }

    private void startGame() {
        Intent i = getPackageManager().getLaunchIntentForPackage(CrAccessibility.GAME);
        if (i != null) startActivity(i);
        else onLog("Clash Royale is not installed");
    }

    private void testGlow() {
        CrAccessibility a = CrAccessibility.get();
        if (a == null) { onLog("turn on step 1 first"); return; }
        a.pill("🎤 musketeer behind the king…", GlowView.LISTEN, 1500);
        a.level(0.8f, true);
        startBtn.postDelayed(() -> a.level(0, false), 1300);
        startBtn.postDelayed(() -> {
            int[] s = a.screenSize();
            a.flash(GlowView.DONE);
            a.ring(s[0] / 2f, s[1] * 0.62f);
            a.pill("✓ MUSKETEER → BEHIND KING · 412 ms", GlowView.DONE, 2000);
        }, 1600);
    }

    // ---------- ControlService.Ui ----------
    @Override public void onLog(String line) {
        log.addFirst(line);
        while (log.size() > 40) log.removeLast();
        if (logTv != null) logTv.setText(String.join("\n", log));
        refresh();
    }

    @Override public void onState(String[] hand, float el, boolean running) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) b.append(i + 1).append(": ").append(hand[i] == null ? "?" : hand[i]).append(i < 3 ? "   " : "");
        handTv.setText(String.format(Locale.US, "%s\nelixir %.1f", b, el));
        if (!running) refresh();
    }

    private void refresh() {
        if (accBtn == null) return;
        boolean acc = accOn(), mic = micOn(), run = ControlService.inst != null;
        accBtn.setText(acc ? "✓  Accessibility is ON" : "Turn on Accessibility  →");
        accBtn.setBackground(box(0xff101436, acc ? GREEN : CYAN, 16));
        micBtn.setText(mic ? "✓  Microphone allowed" : "Allow microphone");
        micBtn.setBackground(box(0xff101436, mic ? GREEN : CYAN, 16));
        startBtn.setText(run ? "■  STOP" : "▶  START  (then opens Clash Royale)");
        startBtn.setBackground(box(run ? 0xff2a1030 : 0xff0c2a22, run ? RED : GREEN, 18));
        statusTv.setText(run ? "● Listening - say a card + a place" : acc && mic ? "Ready - press START" : "Finish steps 1 and 2");
        statusTv.setTextColor(run ? GREEN : acc && mic ? CYAN : AMBER);
    }

    // ---------- tiny UI kit ----------
    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setLineSpacing(2 * dp, 1f);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s.toUpperCase(Locale.US), 12.5f, 0xff9fb2ff, true);
        t.setLetterSpacing(0.06f);
        t.setPadding(0, (int) (20 * dp), 0, (int) (8 * dp));
        return t;
    }

    private GradientDrawable box(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r * dp);
        g.setStroke((int) (1.6f * dp), stroke);
        return g;
    }

    private TextView button(String s, int color) {
        TextView t = text(s, 16, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, (int) (14 * dp), 0, (int) (14 * dp));
        t.setBackground(box(0xff101436, color, 16));
        t.setElevation(6 * dp);
        if (Build.VERSION.SDK_INT >= 28) t.setOutlineSpotShadowColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (8 * dp);
        t.setLayoutParams(lp);
        return t;
    }

    private View toggleRow(String label, String key) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(TEXT);
        s.setTextSize(14);
        s.setChecked(prefs.getBoolean(key, true));
        s.setPadding(0, (int) (6 * dp), 0, (int) (6 * dp));
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
        return s;
    }

    @SuppressWarnings("unused") private static int alpha(int c, float a) { return Color.argb((int) (255 * a), Color.red(c), Color.green(c), Color.blue(c)); }
}
