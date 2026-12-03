package app.zevwine;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The wine timer's rules, with no Android code, so they can be tested with plain Java.
 * All dates and times are local wall-clock values passed in by the caller.
 *
 * A batch runs from day 1 (start: mix the jar, first stir) to the last day (bottle, the
 * wine is ready). Days 1 to "stir days" are stir days, then one strain day, then rest
 * days, then bottling. The start date is worked out backwards from the "ready by" date.
 * One reminder per step day at the chosen time; "Snooze 1 h" brings it back once; if the
 * phone was off at the reminder time, it comes as soon as the phone is back that day.
 * Ticking a step writes it to the done log (date and an optional note).
 */
public final class WineCore {

    public enum Tick { NONE, REMIND, HIDE }

    public enum Kind { START, STIR, STRAIN, REST, BOTTLE }

    public static final int MAX_DAYS = 60;
    public static final int MAX_FAMILY = 5;
    public static final int DEFAULT_REMIND_MIN = 20 * 60;     // 8:00 PM
    public static final int SNOOZE_MIN = 60;
    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    /** A recipe: total days (bottling day), stir days (1..stir), strain day. */
    public static final class Recipe {
        public final String name;
        public final int total, stir, strain;

        public Recipe(String name, int total, int stir, int strain) {
            this.name = name;
            this.total = total;
            this.stir = stir;
            this.strain = strain;
        }

        /** "21 days · stir days 1-14 · strain day 15". */
        public String summary() {
            return total + " days · stir " + (stir == 1 ? "day 1" : "days 1-" + stir) + " · strain day " + strain;
        }
    }

    /** Typical home recipes; the app says to adjust them to your own. */
    public static final Recipe[] PRESETS = {
            new Recipe("Classic grape", 21, 14, 15),
            new Recipe("Quick grape", 14, 7, 8),
            new Recipe("Pineapple", 14, 7, 8),
            new Recipe("Ginger", 10, 5, 6),
    };

    /** Null if a custom recipe is fine, otherwise what is wrong, in words. */
    public static String checkCustom(int total, int stir, int strain) {
        if (total < 3 || total > MAX_DAYS) return "Total days must be 3 to " + MAX_DAYS + ".";
        if (stir < 1) return "Stir for at least 1 day.";
        if (strain <= stir) return "Strain after the last stir day (day " + (stir + 1) + " or later).";
        if (strain >= total) return "Strain before the bottling day (day " + (total - 1) + " or earlier).";
        return null;
    }

    /** 24 December of this year, or of next year once this year's has passed. */
    public static LocalDate defaultReadyBy(LocalDate today) {
        LocalDate d = LocalDate.of(today.getYear(), 12, 24);
        return today.isAfter(d) ? d.plusYears(1) : d;
    }

    /** Day 1 for a batch that must be bottled on {@code readyBy}. */
    public static LocalDate startFor(Recipe r, LocalDate readyBy) {
        return readyBy.minusDays(r.total - 1);
    }

    /** The bottling day of a batch started on {@code start}. */
    public static LocalDate readyFrom(Recipe r, LocalDate start) {
        return start.plusDays(r.total - 1);
    }

    /** What the setup screen shows for a recipe and a "ready by" date. */
    public static final class Plan {
        public final LocalDate start, readyBy;
        public final boolean startPassed;           // start day is before today
        public final LocalDate readyIfStartedToday;
        public final List<Recipe> quickerThatFit;   // presets that still fit if started today

        Plan(LocalDate start, LocalDate readyBy, boolean startPassed, LocalDate readyIfStartedToday, List<Recipe> quicker) {
            this.start = start;
            this.readyBy = readyBy;
            this.startPassed = startPassed;
            this.readyIfStartedToday = readyIfStartedToday;
            this.quickerThatFit = quicker;
        }
    }

    public static Plan plan(Recipe r, LocalDate readyBy, LocalDate today) {
        LocalDate start = startFor(r, readyBy);
        boolean passed = start.isBefore(today);
        List<Recipe> fit = new ArrayList<>();
        if (passed) {
            for (Recipe p : PRESETS) {
                if (p.total < r.total && !startFor(p, readyBy).isBefore(today)) fit.add(p);
            }
        }
        return new Plan(start, readyBy, passed, readyFrom(r, today), fit);
    }

    /** One line of the step list. REST covers several days and has no tick or reminder. */
    public static final class Step {
        public final Kind kind;
        public final int day, lastDay;              // lastDay > day only for REST
        public final LocalDate date;

        Step(Kind kind, int day, int lastDay, LocalDate date) {
            this.kind = kind;
            this.day = day;
            this.lastDay = lastDay;
            this.date = date;
        }

        public boolean actionable() { return kind != Kind.REST; }

        /** "Stir", "Strain"... */
        public String title() {
            switch (kind) {
                case START: return "Start the jar";
                case STIR: return "Stir";
                case STRAIN: return "Strain";
                case REST: return "Rest";
                default: return "Bottle";
            }
        }

        public String daysText() { return lastDay > day ? "days " + day + "-" + lastDay : "day " + day; }
    }

    /** One tick in the done log. */
    public static final class Entry {
        public final LocalDate date;     // the day it was ticked
        public final int day;            // the batch day it was for
        public final String note;        // may be empty

        Entry(LocalDate date, int day, String note) {
            this.date = date;
            this.day = day;
            this.note = note == null ? "" : note;
        }
    }

    // ---- state ----
    private Recipe recipe;                       // null: no batch yet
    private LocalDate start;
    private int remindMin = DEFAULT_REMIND_MIN;
    private boolean remindersOn = true;
    private final List<Entry> log = new ArrayList<>();
    private LocalDate notified;                  // step day of the last reminder shown
    private LocalDateTime snoozeUntil;
    private boolean showing;
    private long calendarId = -1;
    private String calendarName = "";
    private final List<Long> eventIds = new ArrayList<>();
    private final List<String> family = new ArrayList<>();

    // ---- batch ----

    public boolean hasBatch() { return recipe != null; }
    public Recipe recipe() { return recipe; }
    public LocalDate start() { return start; }
    public LocalDate ready() { return readyFrom(recipe, start); }

    /** Starts a new batch (the done log and the reminder state are cleared; settings and family stay). */
    public void newBatch(Recipe r, LocalDate startDay) {
        String bad = checkCustom(r.total, r.stir, r.strain);
        if (bad != null) throw new IllegalArgumentException(bad);
        recipe = r;
        start = startDay;
        log.clear();
        notified = null;
        snoozeUntil = null;
        showing = false;
    }

    /** Back to the setup screen. Calendar ids must be removed first by the caller. */
    public void clearBatch() {
        recipe = null;
        start = null;
        log.clear();
        notified = null;
        snoozeUntil = null;
        showing = false;
    }

    public LocalDate dateOf(int day) { return start.plusDays(day - 1); }

    public int dayOf(LocalDate date) { return (int) ChronoUnit.DAYS.between(start, date) + 1; }

    /** The kind of the step on a batch day, or null outside the batch. */
    public Kind kindOn(int day) {
        if (recipe == null || day < 1 || day > recipe.total) return null;
        if (day == 1) return Kind.START;
        if (day <= recipe.stir) return Kind.STIR;
        if (day == recipe.strain) return Kind.STRAIN;
        if (day == recipe.total) return Kind.BOTTLE;
        return Kind.REST;
    }

    /** The step list, in order, with the rest days (and any gap between stirring and straining) as one line each. */
    public List<Step> steps() {
        List<Step> out = new ArrayList<>();
        if (recipe == null) return out;
        int restFrom = 0;
        for (int d = 1; d <= recipe.total; d++) {
            Kind k = kindOn(d);
            if (k == Kind.REST) {
                if (restFrom == 0) restFrom = d;
                continue;
            }
            if (restFrom != 0) {
                out.add(new Step(Kind.REST, restFrom, d - 1, dateOf(restFrom)));
                restFrom = 0;
            }
            out.add(new Step(k, d, d, dateOf(d)));
        }
        return out;
    }

    /** The actionable step on a date, or null (no batch, rest day or outside the batch). */
    public Step stepOn(LocalDate date) {
        if (recipe == null || date == null) return null;
        int d = dayOf(date);
        Kind k = kindOn(d);
        return k == null || k == Kind.REST ? null : new Step(k, d, d, date);
    }

    public boolean isDone(int day) {
        for (Entry e : log) if (e.day == day) return true;
        return false;
    }

    private boolean undone(LocalDate date) {
        Step s = stepOn(date);
        return s != null && !isDone(s.day);
    }

    /** Ticks a step (today's or an earlier one). Future steps and rest days are refused. */
    public void markDone(int day, LocalDate today, String note) {
        Kind k = kindOn(day);
        if (k == null || k == Kind.REST) throw new IllegalArgumentException("not a step day");
        if (dateOf(day).isAfter(today)) throw new IllegalArgumentException("that step is still to come");
        if (isDone(day)) return;
        log.add(new Entry(today, day, clean(note)));
        if (dateOf(day).equals(notified)) snoozeUntil = null; // a showing reminder goes at the next tick
    }

    public void undoDone(int day) {
        for (int i = log.size() - 1; i >= 0; i--) if (log.get(i).day == day) log.remove(i);
    }

    /** The done log, newest first. */
    public List<Entry> log() {
        List<Entry> l = new ArrayList<>(log);
        Collections.reverse(l);
        return l;
    }

    private static String clean(String note) {
        if (note == null) return "";
        String s = note.replace('\n', ' ').replace('\r', ' ').trim();
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    // ---- today's job (the big card) ----

    public static final class Job {
        public final String headline, detail;
        public final Step due;          // today's undone step, or null
        public final int daysLeft;      // to the bottling day (0 on it, negative after)
        public final float progress;    // 0..1 through the batch
        public final boolean finished;

        Job(String headline, String detail, Step due, int daysLeft, float progress, boolean finished) {
            this.headline = headline;
            this.detail = detail;
            this.due = due;
            this.daysLeft = daysLeft;
            this.progress = progress;
            this.finished = finished;
        }
    }

    public Job job(LocalDate today) {
        if (recipe == null) return new Job("No batch yet", "", null, 0, 0, false);
        int day = dayOf(today), total = recipe.total;
        int left = (int) ChronoUnit.DAYS.between(today, ready());
        float progress = Math.max(0, Math.min(1, (day - 1) / (float) (total - 1)));
        String readyText = "ready " + DAY.format(ready());

        if (isDone(total)) return new Job("Wine is ready", "Bottled. Merry Christmas!", null, 0, 1, true);
        if (day < 1) {
            int n = 1 - day;
            return new Job(n == 1 ? "Start tomorrow" : "Start in " + n + " days",
                    "Day 1 is " + DAY.format(start) + " · " + readyText, null, left, 0, false);
        }
        Step due = undone(today) ? stepOn(today) : null;
        if (day > total) {
            return new Job("Bottling is overdue", "It was due " + DAY.format(ready()) + ". Tick it when it is done.",
                    null, left, 1, false);
        }
        String dayText = "Day " + day + " of " + total;
        if (due != null) {
            String h;
            switch (due.kind) {
                case START: h = "Start the jar today"; break;
                case STIR: h = "Stir today"; break;
                case STRAIN: h = "Strain today"; break;
                default: h = "Bottle today"; break;
            }
            return new Job(h, dayText, due, left, progress, false); // the ring shows the ready date
        }
        Kind k = kindOn(day);
        String state = k == Kind.REST ? "resting" : "done for today";
        int toStrain = recipe.strain - day;
        String h;
        if (toStrain > 0) h = toStrain == 1 ? "Strain tomorrow" : "Strain in " + toStrain + " days";
        else if (left == 0) h = "Bottle today";
        else h = left == 1 ? "Ready tomorrow" : "Ready in " + left + " days";
        String next = "";
        if (day < recipe.stir) next = " · stir again tomorrow";
        return new Job(h, dayText + " · " + state + next, null, left, progress, false);
    }

    /** Text for "Tell family" on WhatsApp. */
    public String familyMessage(LocalDate today) {
        if (recipe == null) return "Christmas wine is coming! 🍷";
        Job j = job(today);
        String ready = DAY.format(ready());
        if (j.finished) return "Our Christmas wine (" + recipe.name + ") is bottled and ready! Come taste 🍷🎄";
        Step s = stepOn(today);
        if (s != null) {
            switch (s.kind) {
                case START: return "Christmas wine started today (" + recipe.name + ")! Ready on " + ready + " 🍷";
                case STIR: return "Wine stir day " + s.day + " of " + recipe.total + " done ✅ Ready on " + ready + " 🍷";
                case STRAIN: return "Wine strain day! Come taste 🍷 Ready on " + ready + ".";
                default: return "Bottling the Christmas wine today! Come taste 🍷🎄";
            }
        }
        return "Christmas wine update: " + j.headline.toLowerCase(Locale.ENGLISH) + " (ready on " + ready + ") 🍷";
    }

    /** The whole plan as plain text, for "Share schedule". */
    public String scheduleText() {
        if (recipe == null) return "";
        StringBuilder b = new StringBuilder();
        b.append("Christmas wine schedule: ").append(recipe.name).append('\n');
        b.append("Start ").append(DAY.format(start)).append(", ready ").append(DAY.format(ready()))
                .append(" (").append(recipe.total).append(" days)\n\n");
        for (Step s : steps()) {
            b.append(DAY.format(s.date));
            if (s.lastDay > s.day) b.append(" to ").append(DAY.format(dateOf(s.lastDay)));
            b.append("  ").append(s.title()).append(" (").append(s.daysText()).append(')');
            if (s.actionable() && isDone(s.day)) b.append("  done");
            b.append('\n');
        }
        b.append("\nTypical home recipe times: adjust to your recipe.\nMade with Wine Timer.");
        return b.toString();
    }

    // ---- reminders ----

    public int remindMin() { return remindMin; }
    public boolean remindersOn() { return remindersOn; }
    public boolean showing() { return showing; }
    public LocalDate notified() { return notified; }

    public void setRemindMin(int minutes) {
        if (minutes < 0 || minutes >= 24 * 60) throw new IllegalArgumentException("bad time");
        remindMin = minutes;
    }

    public void setRemindersOn(boolean on) {
        remindersOn = on;
        if (!on) snoozeUntil = null;
    }

    private LocalDateTime remindAt(LocalDate d) { return d.atTime(LocalTime.of(remindMin / 60, remindMin % 60)); }

    /** The step the showing (or last) reminder is about. */
    public Step remindedStep() { return stepOn(notified); }

    /** Re-checks at {@code now}: shows today's reminder once its time has come, brings a snoozed one back. */
    public Tick tick(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (recipe == null || !remindersOn) {
            snoozeUntil = null;
            if (showing) { showing = false; return Tick.HIDE; }
            return Tick.NONE;
        }
        if (undone(today) && !today.equals(notified) && !now.isBefore(remindAt(today))) {
            notified = today;
            snoozeUntil = null;
            showing = true;
            return Tick.REMIND;
        }
        if (snoozeUntil != null && !now.isBefore(snoozeUntil)) {
            snoozeUntil = null;
            if (undone(notified)) {
                showing = true;
                return Tick.REMIND;
            }
        }
        if (showing && !undone(notified)) {
            showing = false;
            return Tick.HIDE;
        }
        return Tick.NONE;
    }

    /** "Snooze 1 h" in the reminder. */
    public void snooze(LocalDateTime now) {
        if (notified == null) return;
        snoozeUntil = now.plusMinutes(SNOOZE_MIN);
        showing = false;
    }

    /** "Done" in the reminder: ticks the step it is about. */
    public void doneFromReminder(LocalDate today) {
        Step s = remindedStep();
        if (s != null && !s.date.isAfter(today)) markDone(s.day, today, "");
        showing = false;
        snoozeUntil = null;
    }

    /** Swiped away: no snooze, it stays ticked or not. */
    public void dismiss() {
        showing = false;
    }

    public LocalDateTime snoozeUntil() { return snoozeUntil; }

    /**
     * The next reminder (a snoozed one or the next step day's), which is also when the phone
     * must wake to re-check; null if nothing is coming.
     */
    public LocalDateTime nextWake(LocalDateTime now) {
        if (recipe == null || !remindersOn) return null;
        LocalDateTime best = snoozeUntil;
        for (LocalDate d = now.toLocalDate(); !d.isAfter(ready()); d = d.plusDays(1)) {
            if (d.equals(notified) || !undone(d)) continue;
            LocalDateTime at = remindAt(d);
            if (at.isBefore(now)) at = now.plusMinutes(1); // due already: tick shows it, check again soon
            if (best == null || at.isBefore(best)) best = at;
            break;
        }
        return best;
    }

    // ---- Google Calendar ids (written by the app, so "Remove" can delete them) ----

    public long calendarId() { return calendarId; }
    public String calendarName() { return calendarName; }
    public List<Long> eventIds() { return Collections.unmodifiableList(eventIds); }

    public void setCalendarEvents(long calId, String name, List<Long> ids) {
        calendarId = calId;
        calendarName = clean(name);
        eventIds.clear();
        eventIds.addAll(ids);
    }

    public void clearCalendarEvents() {
        calendarId = -1;
        calendarName = "";
        eventIds.clear();
    }

    // ---- family numbers for WhatsApp ----

    public List<String> family() { return Collections.unmodifiableList(family); }

    /**
     * A phone number with country code as wa.me wants it (digits only), or null if it does
     * not look like one: "+91 98765 43210", "0091-98765-43210" -> "919876543210".
     */
    public static String normalizePhone(String typed) {
        if (typed == null) return null;
        String s = typed.trim().replaceAll("[\\s().-]", "");
        if (s.startsWith("+")) s = s.substring(1);
        else if (s.startsWith("00")) s = s.substring(2);
        else return null; // no country code
        if (!s.matches("[1-9][0-9]{7,14}")) return null;
        return s;
    }

    /** Adds a number; false if it is not valid, already saved, or there are already 5. */
    public boolean addFamily(String typed) {
        String n = normalizePhone(typed);
        if (n == null || family.contains(n) || family.size() >= MAX_FAMILY) return false;
        family.add(n);
        return true;
    }

    public void removeFamily(String number) { family.remove(number); }

    /** "https://wa.me/919876543210?text=..." with the text already URL-encoded by the caller. */
    public static String waLink(String number, String encodedText) {
        return "https://wa.me/" + number + "?text=" + encodedText;
    }

    // ---- saving ----

    public String save() {
        StringBuilder s = new StringBuilder();
        put(s, "version", "1");
        put(s, "remind", String.valueOf(remindMin));
        put(s, "on", String.valueOf(remindersOn));
        put(s, "showing", String.valueOf(showing));
        if (recipe != null) {
            put(s, "recipe", esc(recipe.name) + "|" + recipe.total + "|" + recipe.stir + "|" + recipe.strain);
            put(s, "start", start.toString());
        }
        if (notified != null) put(s, "notified", notified.toString());
        if (snoozeUntil != null) put(s, "snooze", snoozeUntil.toString());
        if (calendarId >= 0) put(s, "calendar", calendarId + "|" + esc(calendarName));
        for (Long id : eventIds) put(s, "event", String.valueOf(id));
        for (String n : family) put(s, "family", n);
        for (Entry e : log) put(s, "log", e.date + "|" + e.day + "|" + esc(e.note));
        return s.toString();
    }

    private static void put(StringBuilder s, String k, String v) { s.append(k).append('=').append(v).append('\n'); }

    /** Backslash, newline and "|" escaped, so a note can hold anything. */
    static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("|", "\\p");
    }

    static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { b.append(c); continue; }
            char n = s.charAt(++i);
            b.append(n == 'n' ? '\n' : n == 'p' ? '|' : n);
        }
        return b.toString();
    }

    /** Reads saved text; null if it is missing, half-written or corrupted. */
    public static WineCore load(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            WineCore c = new WineCore();
            boolean version = false, remind = false, on = false, showing = false;
            for (String line : text.split("\n")) {
                int eq = line.indexOf('=');
                if (eq < 0) return null;
                String k = line.substring(0, eq), v = line.substring(eq + 1);
                switch (k) {
                    case "version": version = "1".equals(v); break;
                    case "remind": c.setRemindMin(Integer.parseInt(v)); remind = true; break;
                    case "on": c.remindersOn = bool(v); on = true; break;
                    case "showing": c.showing = bool(v); showing = true; break;
                    case "recipe": {
                        String[] p = v.split("\\|", -1);
                        if (p.length != 4) return null;
                        Recipe r = new Recipe(unesc(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
                        if (checkCustom(r.total, r.stir, r.strain) != null) return null;
                        c.recipe = r;
                        break;
                    }
                    case "start": c.start = LocalDate.parse(v); break;
                    case "notified": c.notified = LocalDate.parse(v); break;
                    case "snooze": c.snoozeUntil = LocalDateTime.parse(v); break;
                    case "calendar": {
                        int bar = v.indexOf('|');
                        if (bar < 0) return null;
                        c.calendarId = Long.parseLong(v.substring(0, bar));
                        c.calendarName = unesc(v.substring(bar + 1));
                        break;
                    }
                    case "event": c.eventIds.add(Long.parseLong(v)); break;
                    case "family": {
                        if (normalizePhone("+" + v) == null || c.family.size() >= MAX_FAMILY) return null;
                        c.family.add(v);
                        break;
                    }
                    case "log": {
                        String[] p = v.split("\\|", -1);
                        if (p.length != 3) return null;
                        c.log.add(new Entry(LocalDate.parse(p[0]), Integer.parseInt(p[1]), unesc(p[2])));
                        break;
                    }
                    default: break; // a newer version's extra key: ignore
                }
            }
            if (!version || !remind || !on || !showing) return null;
            if ((c.recipe == null) != (c.start == null)) return null;
            return c;
        } catch (RuntimeException e) { // bad number, bad date, bad range
            return null;
        }
    }

    private static boolean bool(String v) {
        if ("true".equals(v)) return true;
        if ("false".equals(v)) return false;
        throw new IllegalArgumentException("bad boolean");
    }
}
