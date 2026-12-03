package app.zevwine;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import app.zevwine.WineCore.Kind;
import app.zevwine.WineCore.Recipe;
import app.zevwine.WineCore.Step;
import app.zevwine.WineCore.Tick;

/** Plain-Java tests for WineCore, run by build.ps1. Exit code 1 on failure. */
public final class WineCoreTest {

    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL: " + what); }
    }

    private static void eq(Object expected, Object actual, String what) {
        check(expected == null ? actual == null : expected.equals(actual), what + " (expected " + expected + ", got " + actual + ")");
    }

    private static void throwsIAE(Runnable r, String what) {
        try { r.run(); check(false, what + " (no exception)"); }
        catch (IllegalArgumentException e) { check(true, what); }
    }

    private static LocalDate d(int y, int m, int day) { return LocalDate.of(y, m, day); }
    private static LocalDateTime t(LocalDate d, int h, int m) { return d.atTime(h, m); }

    private static final Recipe CLASSIC = WineCore.PRESETS[0], QUICK = WineCore.PRESETS[1],
            PINEAPPLE = WineCore.PRESETS[2], GINGER = WineCore.PRESETS[3];

    /** Classic grape, ready 24 Dec 2026, so day 1 is Fri 4 Dec 2026. */
    private static WineCore classic() {
        WineCore c = new WineCore();
        c.newBatch(CLASSIC, WineCore.startFor(CLASSIC, d(2026, 12, 24)));
        return c;
    }

    private static WineCore reload(WineCore c) { return WineCore.load(c.save()); }

    public static void main(String[] args) {
        presets();
        backwardsDateMath();
        pastStart();
        customValidation();
        yearEnd();
        stepList();
        todaysJob();
        ticking();
        reminders();
        snooze();
        phoneOff();
        remindersOff();
        familyNumbers();
        messages();
        saveAndLoad();
        corrupted();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void presets() {
        eq("21/14/15", CLASSIC.total + "/" + CLASSIC.stir + "/" + CLASSIC.strain, "classic grape");
        eq("14/7/8", QUICK.total + "/" + QUICK.stir + "/" + QUICK.strain, "quick grape");
        eq("14/7/8", PINEAPPLE.total + "/" + PINEAPPLE.stir + "/" + PINEAPPLE.strain, "pineapple");
        eq("10/5/6", GINGER.total + "/" + GINGER.stir + "/" + GINGER.strain, "ginger");
        for (Recipe r : WineCore.PRESETS) eq(null, WineCore.checkCustom(r.total, r.stir, r.strain), r.name + " is valid");
        eq("21 days · stir days 1-14 · strain day 15", CLASSIC.summary(), "summary line");
    }

    static void backwardsDateMath() {
        eq(d(2026, 12, 4), WineCore.startFor(CLASSIC, d(2026, 12, 24)), "21 days ending 24 Dec start 4 Dec");
        eq(d(2026, 12, 11), WineCore.startFor(QUICK, d(2026, 12, 24)), "14 days ending 24 Dec start 11 Dec");
        eq(d(2026, 12, 15), WineCore.startFor(GINGER, d(2026, 12, 24)), "10 days ending 24 Dec start 15 Dec");
        eq(d(2026, 12, 24), WineCore.readyFrom(CLASSIC, d(2026, 12, 4)), "and forwards again");
        eq(d(2024, 2, 9), WineCore.startFor(CLASSIC, d(2024, 2, 29)), "leap day ready date");
        eq(d(2027, 2, 28), WineCore.readyFrom(QUICK, d(2027, 2, 15)), "February in a common year");
        WineCore.Plan p = WineCore.plan(CLASSIC, d(2026, 12, 24), d(2026, 12, 4));
        check(!p.startPassed, "start today is not passed");
        eq(d(2026, 12, 4), p.start, "plan start");
        check(p.quickerThatFit.isEmpty(), "no alternatives needed");
        check(!WineCore.plan(QUICK, d(2026, 12, 24), d(2026, 12, 4)).startPassed, "future start is fine");
        eq(d(2026, 12, 24), WineCore.defaultReadyBy(d(2026, 12, 4)), "default ready by: 24 Dec this year");
        eq(d(2026, 12, 24), WineCore.defaultReadyBy(d(2026, 12, 24)), "on 24 Dec itself: today");
    }

    static void pastStart() {
        WineCore.Plan p = WineCore.plan(CLASSIC, d(2026, 12, 24), d(2026, 12, 10));
        check(p.startPassed, "classic grape on 10 Dec: start (4 Dec) has passed");
        eq(d(2026, 12, 4), p.start, "the start it would have needed");
        eq(d(2026, 12, 30), p.readyIfStartedToday, "start today: ready 30 Dec");
        eq(3, p.quickerThatFit.size(), "quick grape, pineapple and ginger still fit");
        eq("Quick grape", p.quickerThatFit.get(0).name, "quick grape first");
        WineCore.Plan late = WineCore.plan(CLASSIC, d(2026, 12, 24), d(2026, 12, 16));
        eq(0, late.quickerThatFit.size(), "on 16 Dec even ginger (10 days) is too slow");
        WineCore.Plan g = WineCore.plan(GINGER, d(2026, 12, 24), d(2026, 12, 15));
        check(!g.startPassed, "ginger on 15 Dec starts today");
        WineCore.Plan g2 = WineCore.plan(GINGER, d(2026, 12, 24), d(2026, 12, 16));
        check(g2.startPassed, "ginger on 16 Dec is one day late");
        eq(d(2026, 12, 25), g2.readyIfStartedToday, "start today: ready Christmas Day");
        check(g2.quickerThatFit.isEmpty(), "nothing quicker than the quickest");
    }

    static void customValidation() {
        eq(null, WineCore.checkCustom(12, 6, 7), "12 / 6 / 7 is fine");
        eq(null, WineCore.checkCustom(3, 1, 2), "smallest batch");
        eq(null, WineCore.checkCustom(60, 30, 31), "longest batch");
        check(WineCore.checkCustom(2, 1, 2) != null, "2 days too short");
        check(WineCore.checkCustom(61, 10, 11) != null, "61 days too long");
        check(WineCore.checkCustom(14, 0, 8) != null, "no stir days refused");
        check(WineCore.checkCustom(14, 8, 8) != null, "strain on a stir day refused");
        check(WineCore.checkCustom(14, 9, 8) != null, "strain before stirring ends refused");
        check(WineCore.checkCustom(14, 7, 14) != null, "strain on the bottling day refused");
        check(WineCore.checkCustom(14, 7, 20) != null, "strain after bottling refused");
        WineCore c = new WineCore();
        throwsIAE(() -> c.newBatch(new Recipe("Bad", 10, 9, 5), d(2026, 12, 1)), "a bad custom batch is refused");
        check(!c.hasBatch(), "refused batch is not saved");
    }

    static void yearEnd() {
        eq(d(2027, 12, 24), WineCore.defaultReadyBy(d(2026, 12, 25)), "after Christmas: next year's 24 Dec");
        eq(d(2027, 12, 24), WineCore.defaultReadyBy(d(2026, 12, 31)), "New Year's Eve: next year");
        eq(d(2027, 12, 24), WineCore.defaultReadyBy(d(2027, 1, 1)), "1 Jan: this (new) year");
        eq(d(2026, 12, 17), WineCore.startFor(CLASSIC, d(2027, 1, 6)), "ready 6 Jan: start in December");
        WineCore.Plan p = WineCore.plan(CLASSIC, d(2026, 12, 24), d(2026, 12, 28));
        eq(d(2027, 1, 17), p.readyIfStartedToday, "start 28 Dec: ready 17 Jan next year");
        WineCore c = new WineCore();
        c.newBatch(QUICK, d(2026, 12, 25));
        eq(d(2027, 1, 7), c.ready(), "batch across New Year");
        eq(8, c.dayOf(d(2027, 1, 1)), "1 Jan is day 8");
        eq(Kind.STRAIN, c.kindOn(c.dayOf(d(2027, 1, 1))), "strain on New Year's Day");
        c.markDone(1, d(2026, 12, 25), "");
        for (int i = 2; i <= 7; i++) c.markDone(i, d(2026, 12, 24).plusDays(i), "");
        eq(Tick.REMIND, c.tick(t(d(2027, 1, 1), 20, 0)), "reminder on 1 Jan for the strain");
        eq(t(d(2027, 1, 7), 20, 0), c.nextWake(t(d(2027, 1, 1), 21, 0)), "then the bottling day");
    }

    static void stepList() {
        WineCore c = classic();
        List<Step> s = c.steps();
        eq(17, s.size(), "start + 13 stirs + strain + rest + bottle");
        eq(Kind.START, s.get(0).kind, "day 1 starts the jar");
        eq(d(2026, 12, 4), s.get(0).date, "day 1 date");
        eq(Kind.STIR, s.get(13).kind, "day 14 is the last stir");
        eq(Kind.STRAIN, s.get(14).kind, "then strain");
        eq(d(2026, 12, 18), s.get(14).date, "strain on 18 Dec");
        eq(Kind.REST, s.get(15).kind, "rest");
        eq("days 16-20", s.get(15).daysText(), "rest days 16-20");
        check(!s.get(15).actionable(), "rest has no tick");
        eq(Kind.BOTTLE, s.get(16).kind, "bottle last");
        eq(d(2026, 12, 24), s.get(16).date, "bottle on 24 Dec");
        WineCore g = new WineCore();
        g.newBatch(new Recipe("Custom", 12, 4, 7), d(2026, 12, 1));
        List<Step> gs = g.steps();
        eq("REST days 5-6", gs.get(4).kind + " " + gs.get(4).daysText(), "a gap between stirring and straining is a rest line");
        eq("REST days 8-11", gs.get(6).kind + " " + gs.get(6).daysText(), "rest after straining");
        WineCore n = new WineCore();
        n.newBatch(new Recipe("No rest", 3, 1, 2), d(2026, 12, 1));
        eq(3, n.steps().size(), "no rest line when there is no rest");
    }

    static void todaysJob() {
        WineCore c = classic();
        WineCore.Job before = c.job(d(2026, 12, 1));
        eq("Start in 3 days", before.headline, "before the start");
        eq("Start tomorrow", c.job(d(2026, 12, 3)).headline, "the day before");
        eq("Start the jar today", c.job(d(2026, 12, 4)).headline, "day 1");
        eq(20, c.job(d(2026, 12, 4)).daysLeft, "20 days to go on day 1");
        eq(0f, c.job(d(2026, 12, 4)).progress, "ring empty on day 1");
        eq("Stir today", c.job(d(2026, 12, 8)).headline, "stir day");
        c.markDone(5, d(2026, 12, 8), "");
        WineCore.Job afterStir = c.job(d(2026, 12, 8));
        eq("Strain in 10 days", afterStir.headline, "stirred: count down to the strain");
        eq("Day 5 of 21 · done for today · stir again tomorrow", afterStir.detail, "detail line");
        eq("Strain today", c.job(d(2026, 12, 18)).headline, "strain day");
        c.markDone(15, d(2026, 12, 18), "");
        eq("Ready in 6 days", c.job(d(2026, 12, 18)).headline, "strained: count down to ready");
        eq("Ready in 3 days", c.job(d(2026, 12, 21)).headline, "rest day");
        check(c.job(d(2026, 12, 21)).detail.contains("resting"), "rest day says resting");
        eq("Bottle today", c.job(d(2026, 12, 24)).headline, "bottling day");
        eq(1f, c.job(d(2026, 12, 24)).progress, "ring full on the last day");
        eq("Bottling is overdue", c.job(d(2026, 12, 26)).headline, "not bottled after the day");
        c.markDone(21, d(2026, 12, 26), "late");
        check(c.job(d(2026, 12, 26)).finished, "bottled: finished");
        eq("Wine is ready", c.job(d(2026, 12, 26)).headline, "finished headline");
    }

    static void ticking() {
        WineCore c = classic();
        throwsIAE(() -> c.markDone(6, d(2026, 12, 8), ""), "a future step cannot be ticked");
        throwsIAE(() -> c.markDone(17, d(2026, 12, 30), ""), "a rest day cannot be ticked");
        throwsIAE(() -> c.markDone(22, d(2026, 12, 30), ""), "outside the batch");
        c.markDone(3, d(2026, 12, 8), "  added 100 g sugar\n ");
        c.markDone(3, d(2026, 12, 8), "twice");
        eq(1, c.log().size(), "ticking twice logs once");
        eq("added 100 g sugar", c.log().get(0).note, "note trimmed, one line");
        eq(d(2026, 12, 8), c.log().get(0).date, "log has the day it was ticked");
        c.markDone(4, d(2026, 12, 8), "");
        eq(4, c.log().get(0).day, "newest first");
        c.undoDone(3);
        check(!c.isDone(3) && c.isDone(4), "undo one tick");
    }

    static void reminders() {
        WineCore c = classic();
        LocalDate day1 = d(2026, 12, 4);
        eq(t(day1, 20, 0), c.nextWake(t(day1, 9, 0)), "default reminder 8:00 PM on day 1");
        eq(Tick.NONE, c.tick(t(day1, 19, 59)), "nothing before 8 PM");
        eq(Tick.REMIND, c.tick(t(day1, 20, 0)), "reminds at 8 PM");
        check(c.showing(), "showing");
        eq(Tick.NONE, c.tick(t(day1, 20, 30)), "only once a day");
        eq(t(day1.plusDays(1), 20, 0), c.nextWake(t(day1, 20, 0)), "next: tomorrow 8 PM");
        c.doneFromReminder(day1);
        check(c.isDone(1) && !c.showing(), "Done from the reminder ticks day 1");
        c.setRemindMin(8 * 60);
        eq(t(day1.plusDays(1), 8, 0), c.nextWake(t(day1, 21, 0)), "reminder time moved to 8 AM");
        // Ticked in the app before the reminder time: no reminder that day.
        c.markDone(2, day1.plusDays(1), "");
        eq(Tick.NONE, c.tick(t(day1.plusDays(1), 8, 0)), "already ticked: no reminder");
        eq(t(day1.plusDays(2), 8, 0), c.nextWake(t(day1.plusDays(1), 7, 0)), "skips a ticked day");
        // Ticked in the app while the reminder shows: it goes.
        c.tick(t(day1.plusDays(2), 8, 0));
        check(c.showing(), "day 3 showing");
        c.markDone(3, day1.plusDays(2), "");
        eq(Tick.HIDE, c.tick(t(day1.plusDays(2), 8, 1)), "ticked in the app: reminder hidden");
        // Rest days: no reminder; the bottling day has one.
        WineCore r = classic();
        for (int i = 1; i <= 15; i++) r.markDone(i, d(2026, 12, 3).plusDays(i), "");
        eq(t(d(2026, 12, 24), 20, 0), r.nextWake(t(d(2026, 12, 18), 21, 0)), "after straining: next is bottling");
        eq(Tick.NONE, r.tick(t(d(2026, 12, 20), 20, 0)), "no reminder on a rest day");
        r.markDone(21, d(2026, 12, 24), "");
        eq(null, r.nextWake(t(d(2026, 12, 24), 21, 0)), "all done: no more wake-ups");
        throwsIAE(() -> r.setRemindMin(24 * 60), "bad reminder time refused");
    }

    static void snooze() {
        WineCore c = classic();
        LocalDate day2 = d(2026, 12, 5);
        c.tick(t(day2, 20, 0));
        c.snooze(t(day2, 20, 5));
        check(!c.showing(), "snoozed: hidden");
        eq(t(day2, 21, 5), c.nextWake(t(day2, 20, 5)), "back in 1 h");
        eq(Tick.NONE, c.tick(t(day2, 21, 4)), "not yet");
        eq(Tick.REMIND, c.tick(t(day2, 21, 5)), "snoozed reminder back");
        eq(Tick.NONE, c.tick(t(day2, 21, 6)), "only once");
        // Snooze, then tick in the app: the snooze is dropped.
        c.snooze(t(day2, 21, 10));
        c.markDone(2, day2, "");
        eq(Tick.NONE, c.tick(t(day2, 22, 10)), "ticked: snooze does nothing");
        // Snooze past midnight still reminds about yesterday's step, until today's own reminder.
        WineCore m = classic();
        LocalDate day3 = d(2026, 12, 6);
        m.setRemindMin(23 * 60 + 30);
        m.tick(t(day3, 23, 30));
        m.snooze(t(day3, 23, 30));
        eq(Tick.REMIND, m.tick(t(day3.plusDays(1), 0, 30)), "snooze across midnight");
        eq(3, m.remindedStep().day, "about day 3's stir");
        m.doneFromReminder(day3.plusDays(1));
        check(m.isDone(3) && !m.isDone(4), "Done ticks day 3, not day 4");
    }

    static void phoneOff() {
        WineCore c = classic();
        LocalDate day4 = d(2026, 12, 7);
        eq(Tick.REMIND, c.tick(t(day4, 22, 40)), "phone back on at 22:40: today's reminder comes once");
        eq(Tick.NONE, c.tick(t(day4, 22, 41)), "not twice");
        eq(Tick.REMIND, c.tick(t(day4.plusDays(1), 20, 0)), "next day as usual");
        check(!c.isDone(4), "a missed day stays unticked (it can still be ticked)");
        c.markDone(4, day4.plusDays(1), "late");
        check(c.isDone(4), "ticked a day late");
    }

    static void remindersOff() {
        WineCore c = classic();
        c.tick(t(d(2026, 12, 4), 20, 0));
        c.setRemindersOn(false);
        eq(Tick.HIDE, c.tick(t(d(2026, 12, 4), 20, 1)), "off hides the showing reminder");
        eq(null, c.nextWake(t(d(2026, 12, 4), 20, 1)), "off: no wake-ups");
        eq(Tick.NONE, c.tick(t(d(2026, 12, 5), 20, 0)), "off: no reminders");
        c.setRemindersOn(true);
        eq(Tick.REMIND, c.tick(t(d(2026, 12, 5), 20, 0)), "on again");
        WineCore none = new WineCore();
        eq(Tick.NONE, none.tick(t(d(2026, 12, 5), 20, 0)), "no batch: nothing");
        eq(null, none.nextWake(t(d(2026, 12, 5), 20, 0)), "no batch: no wake-ups");
    }

    static void familyNumbers() {
        eq("919876543210", WineCore.normalizePhone("+91 98765 43210"), "spaces removed");
        eq("919876543210", WineCore.normalizePhone("0091-98765-43210"), "00 prefix");
        eq("971501234567", WineCore.normalizePhone(" +971 (50) 123.4567 "), "brackets and dots");
        eq(null, WineCore.normalizePhone("98765 43210"), "no country code refused");
        eq(null, WineCore.normalizePhone("+0 123456789"), "country code cannot start with 0");
        eq(null, WineCore.normalizePhone("+91 9876"), "too short");
        eq(null, WineCore.normalizePhone("+1234567890123456"), "too long (over 15 digits)");
        eq(null, WineCore.normalizePhone("+91 98765 4321x"), "letters refused");
        eq(null, WineCore.normalizePhone(null), "null");
        WineCore c = new WineCore();
        check(c.addFamily("+91 98765 43210"), "add one");
        check(!c.addFamily("+919876543210"), "same number again refused");
        check(!c.addFamily("98765"), "invalid refused");
        for (int i = 1; i <= 4; i++) check(c.addFamily("+4477001000" + i), "add " + i);
        check(!c.addFamily("+447700100099"), "a sixth number refused");
        eq(5, c.family().size(), "five numbers");
        c.removeFamily("919876543210");
        eq(4, c.family().size(), "removed");
        eq("https://wa.me/919876543210?text=Hi%20there", WineCore.waLink("919876543210", "Hi%20there"), "wa.me link");
    }

    static void messages() {
        WineCore c = classic();
        check(c.familyMessage(d(2026, 12, 18)).startsWith("Wine strain day! Come taste"), "strain day message");
        check(c.familyMessage(d(2026, 12, 8)).contains("stir day 5 of 21"), "stir message");
        check(c.familyMessage(d(2026, 12, 8)).contains("Thu 24 Dec"), "has the ready date");
        String s = c.scheduleText();
        check(s.startsWith("Christmas wine schedule: Classic grape"), "schedule title");
        check(s.contains("Fri 4 Dec  Start the jar (day 1)"), "schedule first line");
        check(s.contains("Sat 19 Dec to Wed 23 Dec  Rest (days 16-20)"), "rest range");
        check(s.contains("Thu 24 Dec  Bottle (day 21)"), "bottle line");
        c.markDone(1, d(2026, 12, 4), "");
        check(c.scheduleText().contains("(day 1)  done"), "done steps marked");
    }

    static void saveAndLoad() {
        WineCore c = classic();
        c.setRemindMin(19 * 60 + 30);
        c.addFamily("+91 98765 43210");
        c.markDone(1, d(2026, 12, 4), "yeast | sugar\nwarm water \\ 1 L");
        c.tick(t(d(2026, 12, 5), 20, 0));
        c.snooze(t(d(2026, 12, 5), 20, 0));
        c.setCalendarEvents(7, "me@gmail.com", Arrays.asList(101L, 102L, 103L));
        WineCore r = reload(c);
        check(r != null, "loads");
        eq(c.save(), r.save(), "round trip is identical");
        eq("yeast | sugar warm water \\ 1 L", r.log().get(0).note, "note with | and \\ kept (newline flattened)");
        eq(Arrays.asList(101L, 102L, 103L), r.eventIds(), "calendar event ids kept");
        eq("me@gmail.com", r.calendarName(), "calendar name kept");
        eq(t(d(2026, 12, 5), 21, 0), r.snoozeUntil(), "snooze kept");
        eq(Arrays.asList("919876543210"), r.family(), "family kept");
        eq(1170, r.remindMin(), "reminder time kept");
        r.clearCalendarEvents();
        check(reload(r).eventIds().isEmpty() && reload(r).calendarId() == -1, "calendar cleared");
        WineCore empty = new WineCore();
        WineCore e2 = reload(empty);
        check(e2 != null && !e2.hasBatch(), "no batch round trip");
        c.clearBatch();
        check(!reload(c).hasBatch() && reload(c).family().size() == 1, "new batch keeps the family numbers");
        eq("a\\b|c\nd", WineCore.unesc(WineCore.esc("a\\b|c\nd")), "escape round trip");
    }

    static void corrupted() {
        check(WineCore.load(null) == null, "nothing saved: null (fresh start)");
        check(WineCore.load("") == null, "empty");
        check(WineCore.load("garbage") == null, "garbage");
        String good = classic().save();
        check(WineCore.load(good) != null, "good text");
        check(WineCore.load(good.replace("version=1", "version=9")) == null, "unknown version");
        check(WineCore.load(good.replace("|21|14|15", "|21|14|30")) == null, "impossible recipe refused");
        check(WineCore.load(good.replace("start=2026-12-04", "start=tomorrow")) == null, "bad date");
        check(WineCore.load(good.replace("showing=false\n", "")) == null, "half-written (missing key)");
        check(WineCore.load(good.replace("start=2026-12-04\n", "")) == null, "recipe without start");
        check(WineCore.load(good + "family=12\n") == null, "bad family number");
        check(WineCore.load(good + "log=2026-12-04|1\n") == null, "bad log line");
        check(WineCore.load(good + "future=1\n") != null, "unknown extra key ignored");
    }
}
