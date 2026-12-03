package app.zevwine;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The one screen. Without a batch: recipe, "ready by" date and the start date worked out
 * backwards. With a batch: today's job with its countdown ring, the steps, reminders,
 * Google Calendar, family on WhatsApp, sharing and the done log.
 */
public class MainActivity extends Activity {
    static final String ACTION_TELL = "app.zevwine.TELL_FAMILY";
    private static final int REQ_NOTIF = 1, REQ_CAL_ADD = 2, REQ_CAL_REMOVE = 3;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tickRender = new Runnable() {
        @Override public void run() {
            render(false);
            handler.postDelayed(this, 60_000);
        }
    };
    // A step ticked from the notification while the screen is open: show it at once.
    private final SharedPreferences.OnSharedPreferenceChangeListener stateChanged = (p, key) -> render(false);

    private LinearLayout body;
    private AlertDialog dialog;
    private String shown = "";     // what the screen was last built from, so the minute timer rebuilds only on change

    // Setup choices (no batch yet).
    private int presetIndex = 0;   // PRESETS index, or -1 for custom
    private int cTotal = 14, cStir = 7, cStrain = 8;
    private LocalDate readyBy;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        readyBy = WineCore.defaultReadyBy(LocalDate.now());
        LinearLayout col = Ui.cappedColumn(this, 560);
        int side = Ui.dp(this, 16);
        col.setPadding(side, Ui.dp(this, 12), side, Ui.dp(this, 32));
        body = col;
        ScrollView scroll = new ScrollView(this);
        scroll.addView(col, Ui.centredTop());
        Ui.edgeToEdge(this, scroll);
        setContentView(scroll);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        WineCore core = Engine.sync(this, false);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(stateChanged);
        render(true);
        handler.postDelayed(tickRender, 60_000);
        if (core.hasBatch() && core.remindersOn()) askNotificationsOnce();
        if (ACTION_TELL.equals(getIntent().getAction())) {
            getIntent().setAction(null); // once, not again after the screen is recreated
            tellFamily();
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tickRender);
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(stateChanged);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (dialog != null) dialog.dismiss();
        super.onDestroy();
    }

    // ---- building the screen (rebuilt from the saved state on every change) ----

    private void render(boolean force) {
        if (body == null) return;
        WineCore core = Engine.load(this);
        LocalDate today = LocalDate.now();
        String key = core.save() + today + presetIndex + cTotal + cStir + cStrain + readyBy;
        if (!force && key.equals(shown)) return;
        shown = key;
        body.removeAllViews();

        TextView title = Ui.text(this, 34, R.color.text);
        title.setTypeface(Ui.HEAVY);
        title.setText("Wine Timer");
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        body.addView(title, Ui.matchWidth(this, 8));
        TextView sub = Ui.text(this, 15, R.color.muted);
        String date = today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()));
        sub.setText(core.hasBatch() ? date + " · " + core.recipe().name : "Christmas home-made wine, on time");
        body.addView(sub, Ui.matchWidth(this, 0));

        if (core.hasBatch()) buildBatch(core, today);
        else buildSetup(today);
    }

    private void buildSetup(LocalDate today) {
        body.addView(Ui.sectionHeader(this, "Recipe"), Ui.matchWidth(this, 24));
        LinearLayout card = Ui.card(this);
        for (int i = 0; i < WineCore.PRESETS.length; i++) {
            WineCore.Recipe r = WineCore.PRESETS[i];
            if (i > 0) Ui.separator(this, card, 52);
            final int index = i;
            card.addView(choiceRow(r.name, r.summary(), presetIndex == i, () -> { presetIndex = index; render(true); }));
        }
        Ui.separator(this, card, 52);
        card.addView(choiceRow("Custom", "Your own days", presetIndex < 0, () -> { presetIndex = -1; render(true); }));
        body.addView(card, Ui.matchWidth(this, 6));
        body.addView(footnote("Typical home recipes: adjust to your recipe."), Ui.matchWidth(this, 6));

        String bad = null;
        if (presetIndex < 0) {
            body.addView(Ui.sectionHeader(this, "Custom days"), Ui.matchWidth(this, 24));
            LinearLayout cc = Ui.card(this);
            Stepper total = new Stepper("Total days (bottling day)", cTotal + " days", cTotal > 3, cTotal < WineCore.MAX_DAYS, d -> {
                cTotal += d;
                if (cStrain >= cTotal) cStrain = cTotal - 1;
                if (cStir >= cStrain) cStir = cStrain - 1;
            });
            total.add(cc, false);
            Stepper stir = new Stepper("Stir daily", cStir == 1 ? "Day 1" : "Days 1-" + cStir, cStir > 1, cStir < cTotal - 2, d -> {
                cStir += d;
                if (cStrain <= cStir) cStrain = cStir + 1;
            });
            stir.add(cc, true);
            Stepper strain = new Stepper("Strain on", "Day " + cStrain, cStrain > cStir + 1, cStrain < cTotal - 1, d -> cStrain += d);
            strain.add(cc, true);
            body.addView(cc, Ui.matchWidth(this, 6));
            bad = WineCore.checkCustom(cTotal, cStir, cStrain);
            if (bad != null) {
                TextView t = Ui.text(this, 15, R.color.warn);
                t.setText(bad);
                t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
                body.addView(t, Ui.matchWidth(this, 6));
            }
        }

        body.addView(Ui.sectionHeader(this, "Ready by"), Ui.matchWidth(this, 24));
        LinearLayout rc = Ui.card(this);
        rc.addView(valueRow("Ready by", Fmt.day(readyBy) + " " + readyBy.getYear(), this::pickReadyBy));
        body.addView(rc, Ui.matchWidth(this, 6));
        if (bad != null) return;

        WineCore.Recipe recipe = chosenRecipe();
        WineCore.Plan plan = WineCore.plan(recipe, readyBy, today);
        TextView planText = Ui.text(this, 15, plan.startPassed ? R.color.warn : R.color.muted);
        planText.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        body.addView(planText, Ui.matchWidth(this, 12));
        if (!plan.startPassed) {
            planText.setText("Start on " + Fmt.dayWords(plan.start, today) + (plan.start.equals(today) ? "" : " (" + Fmt.day(plan.start) + ")")
                    + ", " + recipe.total + " days, bottled " + Fmt.day(readyBy) + ".");
            Button go = pill(plan.start.equals(today) ? "Start the batch today" : "Plan the batch · start " + Fmt.day(plan.start));
            go.setOnClickListener(v -> startBatch(recipe, plan.start));
            body.addView(go, Ui.matchWidth(this, 16));
        } else {
            planText.setText(recipe.name + " needs " + recipe.total + " days, so it should have started on "
                    + Fmt.day(plan.start) + ". That date has passed.");
            LinearLayout fix = Ui.card(this);
            Button today1 = Ui.rowButton(this, "Start today, ready " + Fmt.day(plan.readyIfStartedToday));
            today1.setOnClickListener(v -> startBatch(recipe, today));
            fix.addView(today1, Ui.matchWidth(this, 0));
            for (WineCore.Recipe q : plan.quickerThatFit) {
                Ui.separator(this, fix, 16);
                Button b = Ui.rowButton(this, "Use " + q.name + " (" + q.total + " days), start " + Fmt.dayWords(WineCore.startFor(q, readyBy), today));
                b.setOnClickListener(v -> { presetIndex = indexOf(q); render(true); });
                fix.addView(b, Ui.matchWidth(this, 0));
            }
            body.addView(fix, Ui.matchWidth(this, 8));
        }
        body.addView(footnote("Reminders, calendar and family messages are set up after the start. "
                + "No internet access, no data collected."), Ui.matchWidth(this, 24));
    }

    private WineCore.Recipe chosenRecipe() {
        return presetIndex >= 0 ? WineCore.PRESETS[presetIndex] : new WineCore.Recipe("Custom", cTotal, cStir, cStrain);
    }

    private static int indexOf(WineCore.Recipe r) {
        for (int i = 0; i < WineCore.PRESETS.length; i++) if (WineCore.PRESETS[i] == r) return i;
        return 0;
    }

    private void startBatch(WineCore.Recipe r, LocalDate start) {
        Engine.change(this, (c, now) -> c.newBatch(r, start));
        askNotificationsOnce();
        render(true);
    }

    private void buildBatch(WineCore core, LocalDate today) {
        WineCore.Job job = core.job(today);

        // Today's job: ring, headline, Done and Tell family.
        LinearLayout jc = Ui.card(this);
        jc.setGravity(Gravity.CENTER_HORIZONTAL);
        jc.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 8));
        FrameLayout ringBox = new FrameLayout(this);
        Ring ring = new Ring(this);
        ringBox.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout mid = Ui.column(this);
        mid.setGravity(Gravity.CENTER);
        TextView big = Ui.text(this, 56, R.color.text);
        big.setTypeface(Ui.THIN);
        big.setGravity(Gravity.CENTER);
        big.setIncludeFontPadding(false);
        int left = Math.max(0, job.daysLeft);
        big.setText(job.finished ? "🍷" : String.valueOf(left));
        mid.addView(big, new LinearLayout.LayoutParams(-1, -2));
        TextView unit = Ui.text(this, 15, R.color.muted);
        unit.setGravity(Gravity.CENTER);
        unit.setText(job.finished ? "ready" : left == 1 ? "day to go" : "days to go");
        mid.addView(unit, new LinearLayout.LayoutParams(-1, -2));
        TextView readyOn = Ui.text(this, 14, R.color.accent);
        readyOn.setTypeface(Ui.MEDIUM);
        readyOn.setGravity(Gravity.CENTER);
        readyOn.setText("ready " + Fmt.day(core.ready()));
        mid.addView(readyOn, new LinearLayout.LayoutParams(-1, -2));
        ringBox.addView(mid, new FrameLayout.LayoutParams(Ui.dp(this, 140), -2, Gravity.CENTER));
        ringBox.setContentDescription(left + " days to go, ready " + Fmt.day(core.ready()));
        jc.addView(ringBox, new LinearLayout.LayoutParams(Ui.dp(this, 200), Ui.dp(this, 200)));
        ring.setProgress(job.progress, false);

        TextView head = Ui.text(this, 26, R.color.text);
        head.setTypeface(Ui.HEAVY);
        head.setGravity(Gravity.CENTER);
        head.setText(job.headline);
        head.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        jc.addView(head, Ui.matchWidth(this, 16));
        TextView detail = Ui.text(this, 15, R.color.muted);
        detail.setGravity(Gravity.CENTER);
        detail.setText(job.detail);
        jc.addView(detail, Ui.matchWidth(this, 4));
        if (job.due != null) {
            WineCore.Step due = job.due;
            Button done = pill("Done: " + due.title().toLowerCase(Locale.ENGLISH));
            done.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                askNote(due);
            });
            jc.addView(done, Ui.matchWidth(this, 16));
        }
        Button tell = Ui.rowButton(this, "Tell family on WhatsApp");
        tell.setGravity(Gravity.CENTER);
        tell.setOnClickListener(v -> tellFamily());
        jc.addView(tell, Ui.matchWidth(this, 8));
        body.addView(jc, Ui.matchWidth(this, 20));

        LinearLayout issues = Ui.card(this);
        renderIssues(core, issues);
        if (issues.getChildCount() > 0) body.addView(issues, Ui.matchWidth(this, 12));

        // Steps with ticks.
        body.addView(Ui.sectionHeader(this, "Steps"), Ui.matchWidth(this, 24));
        LinearLayout sc = Ui.card(this);
        boolean first = true;
        for (WineCore.Step s : core.steps()) {
            if (!first) Ui.separator(this, sc, 56);
            first = false;
            sc.addView(stepRow(core, s, today));
        }
        body.addView(sc, Ui.matchWidth(this, 6));
        body.addView(footnote("Tap a step to tick it, with a note if you like (sugar, yeast, taste)."), Ui.matchWidth(this, 6));

        // Phone reminders.
        body.addView(Ui.sectionHeader(this, "Phone reminder"), Ui.matchWidth(this, 24));
        LinearLayout rc = Ui.card(this);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
        LinearLayout words = Ui.column(this);
        TextView rl = Ui.text(this, 17, R.color.text);
        rl.setText("On each step day");
        rl.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        words.addView(rl);
        TextView next = Ui.text(this, 15, R.color.muted);
        next.setText(nextLine(core));
        words.addView(next, Ui.matchWidth(this, 2));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        PillSwitch sw = new PillSwitch(this);
        sw.setChecked(core.remindersOn());
        sw.setContentDescription("Phone reminder on each step day");
        sw.setOnCheckedChangeListener((b, on) -> {
            Engine.change(this, (c, now) -> c.setRemindersOn(on));
            if (on) askNotificationsOnce();
            render(true);
        });
        row.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        rc.addView(row);
        Ui.separator(this, rc, 16);
        rc.addView(valueRow("Time", Fmt.clock(this, core.remindMin()), () -> pickTime(core.remindMin())));
        Ui.separator(this, rc, 16);
        Button test = Ui.rowButton(this, "Send a test reminder");
        test.setOnClickListener(v -> {
            Notifs.showTest(this, Engine.load(this));
            Toast.makeText(this, "Test reminder sent. Pull down the notifications.", Toast.LENGTH_SHORT).show();
        });
        rc.addView(test, Ui.matchWidth(this, 0));
        body.addView(rc, Ui.matchWidth(this, 6));
        body.addView(footnote("The reminder has Done, Snooze 1 h and Tell family buttons."), Ui.matchWidth(this, 6));

        // Google Calendar.
        body.addView(Ui.sectionHeader(this, "Google Calendar"), Ui.matchWidth(this, 24));
        LinearLayout cc = Ui.card(this);
        TextView cs = Ui.text(this, 15, R.color.muted);
        cs.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), 0);
        boolean added = !core.eventIds().isEmpty();
        cs.setText(added ? core.eventIds().size() + " steps added to " + core.calendarName() + ", each with a phone popup and an email reminder."
                : "Not added yet.");
        cc.addView(cs, Ui.matchWidth(this, 0));
        Button cal = Ui.rowButton(this, added ? "Remove from calendar" : "Add to Google Calendar");
        cal.setOnClickListener(v -> { if (added) removeFromCalendar(); else addToCalendar(); });
        cc.addView(cal, Ui.matchWidth(this, 4));
        body.addView(cc, Ui.matchWidth(this, 6));
        body.addView(footnote("Each step becomes an event at your reminder time. Google Calendar emails you itself, "
                + "so the reminder reaches any device."), Ui.matchWidth(this, 6));

        // Family on WhatsApp.
        body.addView(Ui.sectionHeader(this, "Family on WhatsApp"), Ui.matchWidth(this, 24));
        LinearLayout fc = Ui.card(this);
        for (String n : core.family()) {
            Button b = Ui.rowButton(this, "+" + n);
            b.setTextColor(Ui.color(this, R.color.text));
            b.setContentDescription("+" + n + ". Double-tap to remove.");
            b.setOnClickListener(v -> confirmRemoveNumber(n));
            fc.addView(b, Ui.matchWidth(this, 0));
            Ui.separator(this, fc, 16);
        }
        Button add = Ui.rowButton(this, core.family().size() >= WineCore.MAX_FAMILY ? "5 numbers saved (the most)" : "Add a number");
        Ui.setEnabled(add, core.family().size() < WineCore.MAX_FAMILY);
        add.setOnClickListener(v -> addNumber());
        fc.addView(add, Ui.matchWidth(this, 0));
        body.addView(fc, Ui.matchWidth(this, 6));
        body.addView(footnote("Up to 5 numbers, with country code. \"Tell family\" opens WhatsApp with the message typed: "
                + "you tap send. Nothing is ever sent by itself."), Ui.matchWidth(this, 6));

        // Share.
        LinearLayout share = Ui.card(this);
        Button sb = Ui.rowButton(this, "Share schedule (email or any app)");
        sb.setOnClickListener(v -> shareSchedule());
        share.addView(sb, Ui.matchWidth(this, 0));
        body.addView(share, Ui.matchWidth(this, 24));

        // Done log.
        body.addView(Ui.sectionHeader(this, "Done log"), Ui.matchWidth(this, 24));
        LinearLayout lc = Ui.card(this);
        List<WineCore.Entry> log = core.log();
        if (log.isEmpty()) {
            TextView t = Ui.text(this, 15, R.color.muted);
            t.setText("Nothing ticked yet.");
            t.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            lc.addView(t, Ui.matchWidth(this, 0));
        }
        for (int i = 0; i < log.size(); i++) {
            WineCore.Entry e = log.get(i);
            if (i > 0) Ui.separator(this, lc, 16);
            WineCore.Kind k = core.kindOn(e.day);
            TextView t = Ui.text(this, 15, R.color.text);
            String what = k == null ? "Day " + e.day : new WineCore.Step(k, e.day, e.day, core.dateOf(e.day)).title() + " · day " + e.day;
            t.setText(Fmt.day(e.date) + "  " + what + (e.note.isEmpty() ? "" : "\n" + e.note));
            t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
            lc.addView(t, Ui.matchWidth(this, 0));
        }
        body.addView(lc, Ui.matchWidth(this, 6));

        LinearLayout nb = Ui.card(this);
        Button newBatch = Ui.rowButton(this, "Start a new batch");
        newBatch.setTextColor(Ui.color(this, R.color.warn));
        newBatch.setOnClickListener(v -> confirmNewBatch());
        nb.addView(newBatch, Ui.matchWidth(this, 0));
        body.addView(nb, Ui.matchWidth(this, 24));

        body.addView(footnote("Times are typical home recipes: adjust to your recipe. Keep the jar clean and loosely covered.\n\n"
                + "No internet access, no data collected. Calendar events go through your phone's calendar app."),
                Ui.matchWidth(this, 24));
    }

    private CharSequence nextLine(WineCore core) {
        if (!core.remindersOn()) return "Off.";
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime next = core.nextWake(now);
        if (core.showing()) return "Showing now.";
        if (next == null) return "No more step days.";
        if (core.snoozeUntil() != null && next.equals(core.snoozeUntil()))
            return "Snoozed until " + Fmt.clock(this, next.toLocalTime()) + ".";
        return "Next: " + Fmt.dayWords(next.toLocalDate(), now.toLocalDate()) + " at " + Fmt.clock(this, next.toLocalTime()) + ".";
    }

    // ---- rows ----

    private View stepRow(WineCore core, WineCore.Step s, LocalDate today) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPaddingRelative(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        boolean done = s.actionable() && core.isDone(s.day);
        boolean isToday = !s.date.isAfter(today) && !core.dateOf(s.lastDay).isBefore(today);
        boolean missed = s.actionable() && !done && s.date.isBefore(today);

        TextView tick = new TextView(this);
        tick.setGravity(Gravity.CENTER);
        tick.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        tick.setTypeface(Ui.HEAVY);
        int gold = Ui.color(this, R.color.accent);
        if (!s.actionable()) {
            tick.setText("·");
            tick.setTextColor(Ui.color(this, R.color.muted));
        } else if (done) {
            tick.setText("✓");
            tick.setTextColor(Ui.color(this, R.color.on_accent));
            tick.setBackground(circle(gold, 0));
        } else {
            tick.setBackground(circle(0, missed ? Ui.color(this, R.color.warn) : isToday ? gold : Ui.color(this, R.color.separator)));
        }
        int size = Ui.dp(this, 28);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(size, size);
        tp.setMarginEnd(Ui.dp(this, 14));
        row.addView(tick, tp);

        LinearLayout words = Ui.column(this);
        TextView name = Ui.text(this, 17, s.actionable() ? R.color.text : R.color.muted);
        name.setText(s.title());
        words.addView(name);
        TextView when = Ui.text(this, 14, missed ? R.color.warn : isToday ? R.color.accent : R.color.muted);
        String dates = s.lastDay > s.day ? Fmt.day(s.date) + " to " + Fmt.day(core.dateOf(s.lastDay)) : Fmt.day(s.date);
        String state = done ? "" : missed ? " · missed" : isToday && s.actionable() ? " · today" : "";
        when.setText(capital(s.daysText()) + " · " + dates + state);
        words.addView(when);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));

        if (s.actionable()) {
            row.setBackground(Ui.pressable(0x00000000, 0));
            row.setContentDescription(s.title() + ", " + s.daysText() + ", " + dates + (done ? ", done" : state));
            row.setOnClickListener(v -> {
                if (s.date.isAfter(today)) {
                    Toast.makeText(this, s.title() + " is on " + Fmt.day(s.date) + ": tick it on the day.", Toast.LENGTH_SHORT).show();
                } else if (core.isDone(s.day)) {
                    confirmUndo(s);
                } else {
                    askNote(s);
                }
            });
        }
        return row;
    }

    private static String capital(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static GradientDrawable circle(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        if (stroke != 0) d.setStroke(4, stroke);
        return d;
    }

    /** A selectable setup row with a round marker. */
    private View choiceRow(String label, String detail, boolean selected, Runnable pick) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setPaddingRelative(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        View dot = new View(this);
        int gold = Ui.color(this, R.color.accent);
        dot.setBackground(selected ? circle(gold, 0) : circle(0, Ui.color(this, R.color.separator)));
        int s = Ui.dp(this, 22);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(s, s);
        dp.setMarginEnd(Ui.dp(this, 16));
        row.addView(dot, dp);
        LinearLayout words = Ui.column(this);
        TextView l = Ui.text(this, 17, R.color.text);
        l.setText(label);
        words.addView(l);
        TextView d = Ui.text(this, 14, selected ? R.color.accent : R.color.muted);
        d.setText(detail);
        words.addView(d);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        row.setBackground(Ui.pressable(0x00000000, 0));
        row.setContentDescription(label + ", " + detail + (selected ? ", selected" : ""));
        row.setOnClickListener(v -> pick.run());
        return row;
    }

    /** Label on the left, gold value on the right; the whole row is the button. */
    private View valueRow(String label, String value, Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView l = Ui.text(this, 17, R.color.text);
        l.setText(label);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = Ui.text(this, 17, R.color.accent);
        v.setText(value);
        row.addView(v);
        row.setBackground(Ui.pressable(0x00000000, 0));
        row.setContentDescription(label + " " + value + ". Double-tap to change.");
        row.setOnClickListener(x -> onTap.run());
        return row;
    }

    private Button pill(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTypeface(Ui.MEDIUM);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        b.setTextColor(Ui.color(this, R.color.on_accent));
        b.setMinHeight(Ui.dp(this, 60));
        b.setMinimumHeight(Ui.dp(this, 60));
        b.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8));
        b.setBackground(Ui.pressable(Ui.color(this, R.color.accent), Ui.dp(this, 999)));
        return b;
    }

    private TextView footnote(String text) {
        TextView t = Ui.text(this, 13, R.color.muted);
        t.setText(text);
        t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        return t;
    }

    private interface Step { void by(int direction); }

    /** A settings row: label and value on the left, round minus and plus buttons on the right (as in Water Goal). */
    private final class Stepper {
        final LinearLayout row;

        Stepper(String label, String value, boolean canLower, boolean canRaise, Step onStep) {
            row = new LinearLayout(MainActivity.this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(MainActivity.this, 64));
            row.setPaddingRelative(Ui.dp(MainActivity.this, 16), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8));
            LinearLayout words = Ui.column(MainActivity.this);
            TextView l = Ui.text(MainActivity.this, 17, R.color.text);
            l.setText(label);
            l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            words.addView(l);
            TextView v = Ui.text(MainActivity.this, 15, R.color.accent);
            v.setText(value);
            v.setContentDescription(label + " " + value);
            words.addView(v);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            round("−", "Lower " + label, canLower, () -> onStep.by(-1));
            round("+", "Raise " + label, canRaise, () -> onStep.by(1));
        }

        private void round(String sign, String description, boolean enabled, Runnable r) {
            Button b = new Button(MainActivity.this);
            b.setText(sign);
            b.setContentDescription(description);
            b.setTypeface(Ui.LIGHT);
            b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26); // a symbol, not text: fixed size so it fits the circle
            b.setTextColor(Ui.color(MainActivity.this, R.color.text));
            b.setIncludeFontPadding(false);
            b.setPadding(0, 0, 0, 0);
            b.setStateListAnimator(null);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setBackground(new android.graphics.drawable.InsetDrawable(Ui.pressableOval(Ui.color(MainActivity.this, R.color.card_press)), Ui.dp(MainActivity.this, 3)));
            b.setOnClickListener(x -> { r.run(); render(true); });
            Ui.setEnabled(b, enabled);
            int s = Ui.dp(MainActivity.this, 50);
            row.addView(b, new LinearLayout.LayoutParams(s, s));
        }

        void add(LinearLayout card, boolean separator) {
            if (separator) Ui.separator(MainActivity.this, card, 16);
            card.addView(row, Ui.matchWidth(MainActivity.this, 0));
        }
    }

    // ---- dialogs ----

    private EditText field(String hint, int inputType, int maxLength) {
        EditText f = new EditText(this);
        f.setInputType(inputType);
        f.setHint(hint);
        f.setSingleLine(true);
        f.setFilters(new InputFilter[] {new InputFilter.LengthFilter(maxLength)});
        f.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        f.setTextColor(Ui.color(this, R.color.text));
        f.setHintTextColor(Ui.color(this, R.color.muted));
        return f;
    }

    private View wrap(View v) {
        FrameLayout w = new FrameLayout(this);
        int pad = Ui.dp(this, 24);
        w.setPadding(pad, Ui.dp(this, 8), pad, 0);
        w.addView(v);
        return w;
    }

    private void askNote(WineCore.Step s) {
        EditText note = field("Note (optional)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 200);
        dialog = new AlertDialog.Builder(this)
                .setTitle(s.title() + " done · day " + s.day)
                .setMessage("Add a note if you like: sugar, yeast, taste.")
                .setView(wrap(note))
                .setPositiveButton("Tick it", (d, w) -> {
                    String text = note.getText().toString();
                    Engine.change(this, (c, now) -> c.markDone(s.day, now.toLocalDate(), text));
                    render(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmUndo(WineCore.Step s) {
        dialog = new AlertDialog.Builder(this)
                .setTitle("Untick " + s.title().toLowerCase(Locale.ENGLISH) + ", day " + s.day + "?")
                .setMessage("Its line in the done log is removed too.")
                .setPositiveButton("Untick", (d, w) -> {
                    Engine.change(this, (c, now) -> c.undoDone(s.day));
                    render(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickReadyBy() {
        DatePickerDialog d = new DatePickerDialog(this, (v, y, m, day) -> {
            readyBy = LocalDate.of(y, m + 1, day);
            render(true);
        }, readyBy.getYear(), readyBy.getMonthValue() - 1, readyBy.getDayOfMonth());
        d.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        dialog = d;
        d.show();
    }

    private void pickTime(int minutes) {
        TimePickerDialog d = new TimePickerDialog(this, (v, h, m) -> {
            Engine.change(this, (c, now) -> c.setRemindMin(h * 60 + m));
            render(true);
        }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(this));
        dialog = d;
        d.show();
    }

    private void confirmNewBatch() {
        WineCore core = Engine.load(this);
        int events = core.eventIds().size();
        dialog = new AlertDialog.Builder(this)
                .setTitle("Start a new batch?")
                .setMessage("The steps and done log of this batch are cleared."
                        + (events > 0 ? " Its " + events + " calendar events are removed too." : "")
                        + " Family numbers and the reminder time stay.")
                .setPositiveButton("New batch", (d, w) -> {
                    if (events > 0 && Cal.allowed(this)) removeEvents(core.eventIds(), true);
                    else clearBatch();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void clearBatch() {
        Engine.change(this, (c, now) -> {
            c.clearCalendarEvents();
            c.clearBatch();
        });
        Notifs.cancelReminder(this);
        readyBy = WineCore.defaultReadyBy(LocalDate.now());
        render(true);
    }

    // ---- Google Calendar ----

    private void addToCalendar() {
        if (!Cal.allowed(this)) {
            requestPermissions(Cal.PERMISSIONS, REQ_CAL_ADD);
            return;
        }
        WineCore core = Engine.load(this);
        if (Cal.upcoming(core, LocalDate.now()).isEmpty()) {
            Toast.makeText(this, "No steps left to add.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<Cal.Calendar> cals;
        try {
            cals = Cal.writable(this);
        } catch (RuntimeException e) {
            cals = new ArrayList<>();
        }
        if (cals.isEmpty()) {
            dialog = new AlertDialog.Builder(this)
                    .setTitle("No calendar to write to")
                    .setMessage("Add your Google account in Android Settings > Accounts, then try again. "
                            + "Or open Google Calendar with the first step filled in.")
                    .setPositiveButton("Open Google Calendar", (d, w) -> insertFirstStep())
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        if (cals.size() == 1) {
            writeEvents(cals.get(0));
            return;
        }
        List<Cal.Calendar> list = cals;
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = list.get(i).label() + (list.get(i).google ? "" : " (not Google)");
        dialog = new AlertDialog.Builder(this)
                .setTitle("Add the steps to")
                .setItems(labels, (d, which) -> writeEvents(list.get(which)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void writeEvents(Cal.Calendar cal) {
        WineCore core = Engine.load(this);
        new Thread(() -> {
            try {
                List<Long> ids = Cal.addSteps(getApplicationContext(), core, cal.id);
                runOnUiThread(() -> {
                    Engine.change(this, (c, now) -> c.setCalendarEvents(cal.id, cal.label(), ids));
                    render(true);
                    if (isFinishing()) return;
                    dialog = new AlertDialog.Builder(this)
                            .setTitle("Added to your calendar")
                            .setMessage(ids.size() + " steps added to " + cal.label() + ", each at "
                                    + Fmt.clock(this, core.remindMin()) + " with a popup and an email reminder."
                                    + (cal.google ? " Google Calendar sends the emails once the phone has synced."
                                            : " This is not a Google calendar, so email reminders may not come."))
                            .setPositiveButton("OK", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Could not add the events: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void removeFromCalendar() {
        if (!Cal.allowed(this)) {
            requestPermissions(Cal.PERMISSIONS, REQ_CAL_REMOVE);
            return;
        }
        removeEvents(Engine.load(this).eventIds(), false);
    }

    private void removeEvents(List<Long> ids, boolean thenClearBatch) {
        List<Long> copy = new ArrayList<>(ids);
        new Thread(() -> {
            Exception failed = null;
            try {
                Cal.remove(getApplicationContext(), copy);
            } catch (Exception e) {
                failed = e;
            }
            Exception f = failed;
            runOnUiThread(() -> {
                if (f != null) {
                    Toast.makeText(this, "Could not remove the events: " + f.getMessage(), Toast.LENGTH_LONG).show();
                    if (!thenClearBatch) return;
                }
                if (thenClearBatch) clearBatch();
                else {
                    Engine.change(this, (c, now) -> c.clearCalendarEvents());
                    render(true);
                    Toast.makeText(this, "Removed from your calendar.", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    /** Calendar access refused: Google Calendar's own screen with the first step, and why. */
    private void calendarRefused() {
        dialog = new AlertDialog.Builder(this)
                .setTitle("Calendar access refused")
                .setMessage("Without it the app cannot add every step at once. Google Calendar can open with the "
                        + "first step filled in; add the others there, or allow calendar access in Settings and tap again.")
                .setPositiveButton("Open Google Calendar", (d, w) -> insertFirstStep())
                .setNegativeButton("Settings", (d, w) -> openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()))))
                .show();
    }

    private void insertFirstStep() {
        WineCore core = Engine.load(this);
        List<WineCore.Step> up = Cal.upcoming(core, LocalDate.now());
        if (up.isEmpty()) return;
        try {
            startActivity(Cal.insertIntent(core, up.get(0)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No calendar app found.", Toast.LENGTH_LONG).show();
        }
    }

    // ---- WhatsApp and sharing ----

    private void tellFamily() {
        WineCore core = Engine.load(this);
        List<String> nums = core.family();
        String msg = core.familyMessage(LocalDate.now());
        if (nums.isEmpty()) {
            dialog = new AlertDialog.Builder(this)
                    .setTitle("No family numbers yet")
                    .setMessage("Save up to 5 WhatsApp numbers first. The message will be:\n\n" + msg)
                    .setPositiveButton("Add a number", (d, w) -> addNumber())
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        if (nums.size() == 1) {
            openWhatsApp(nums.get(0), msg);
            return;
        }
        String[] labels = new String[nums.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = "+" + nums.get(i);
        dialog = new AlertDialog.Builder(this)
                .setTitle("Tell who?")
                .setItems(labels, (d, which) -> openWhatsApp(nums.get(which), msg))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Opens the chat with the message typed; the user taps send. Never sends by itself. */
    private void openWhatsApp(String number, String msg) {
        Uri uri = Uri.parse(WineCore.waLink(number, Uri.encode(msg)));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "WhatsApp (or a browser) is needed to open the message.", Toast.LENGTH_LONG).show();
        }
    }

    private void addNumber() {
        EditText f = field("+91 98765 43210", InputType.TYPE_CLASS_PHONE, 24);
        dialog = new AlertDialog.Builder(this)
                .setTitle("Family WhatsApp number")
                .setMessage("With the country code, starting with +.")
                .setView(wrap(f))
                .setPositiveButton("Save", (d, w) -> {
                    String typed = f.getText().toString();
                    if (WineCore.normalizePhone(typed) == null) {
                        Toast.makeText(this, "Not saved: type the number with its country code, like +91 98765 43210.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    boolean[] ok = {false};
                    Engine.change(this, (c, now) -> ok[0] = c.addFamily(typed));
                    if (!ok[0]) Toast.makeText(this, "Already saved, or 5 numbers saved already.", Toast.LENGTH_LONG).show();
                    render(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmRemoveNumber(String n) {
        dialog = new AlertDialog.Builder(this)
                .setTitle("Remove +" + n + "?")
                .setPositiveButton("Remove", (d, w) -> {
                    Engine.change(this, (c, now) -> c.removeFamily(n));
                    render(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareSchedule() {
        WineCore core = Engine.load(this);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Christmas wine schedule: " + core.recipe().name)
                .putExtra(Intent.EXTRA_TEXT, core.scheduleText());
        startActivity(Intent.createChooser(send, "Share the schedule"));
    }

    // ---- permissions: one line for each missing one, with a button to fix it (as in Water Goal) ----

    private void renderIssues(WineCore core, LinearLayout issues) {
        if (!core.remindersOn()) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        Notifs.ensureChannels(this);
        if (!nm.areNotificationsEnabled()) {
            addIssue(issues, "Notifications are off, so step reminders cannot show.", "Allow notifications", this::fixNotifications);
        } else {
            NotificationChannel ch = nm.getNotificationChannel(Notifs.CH_REMIND);
            if (ch != null && ch.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) {
                addIssue(issues, ch.getImportance() == NotificationManager.IMPORTANCE_NONE
                                ? "\"Wine step reminders\" are blocked in Android settings."
                                : "\"Wine step reminders\" are set to silent, so you may not notice them.",
                        "Open settings", () -> openSettings(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                                .putExtra(Settings.EXTRA_CHANNEL_ID, Notifs.CH_REMIND)));
            }
        }
        if (!Engine.canScheduleExact(this)) {
            addIssue(issues, "Reminders may come late: Android delays them to save battery. Allow \"Alarms & reminders\" "
                    + "to get them on time.", "Allow on-time reminders", () -> openSettings(
                    new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))));
        }
    }

    private void addIssue(LinearLayout issues, String text, String action, Runnable fix) {
        if (issues.getChildCount() > 0) Ui.separator(this, issues, 16);
        TextView t = Ui.text(this, 15, R.color.warn);
        t.setText(text);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), 0);
        issues.addView(t, Ui.matchWidth(this, 0));
        Button b = Ui.rowButton(this, action);
        b.setOnClickListener(v -> fix.run());
        issues.addView(b, Ui.matchWidth(this, 0));
    }

    /** Android 13+: ask once, the first time reminders are on. Later only the issue button asks. */
    private void askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences ui = Store.ui(this);
        if (ui.getBoolean("askedNotifications", false)) return;
        ui.edit().putBoolean("askedNotifications", true).apply();
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
    }

    private void fixNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        // The system dialog shows at most twice; after that only Settings can change it.
        openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (requestCode == REQ_CAL_ADD || requestCode == REQ_CAL_REMOVE) {
            if (Cal.allowed(this)) {
                if (requestCode == REQ_CAL_ADD) addToCalendar();
                else removeFromCalendar();
            } else if (requestCode == REQ_CAL_ADD) {
                calendarRefused();
            } else {
                dialog = new AlertDialog.Builder(this)
                        .setTitle("Calendar access refused")
                        .setMessage("Allow calendar access to remove the events, or delete them in Google Calendar.")
                        .setPositiveButton("Forget them here", (d, w) -> {
                            Engine.change(this, (c, now) -> c.clearCalendarEvents());
                            render(true);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        }
        render(true);
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }
}
