package app.zevwine;

import android.Manifest;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Reminders;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Google Calendar through the phone's calendar provider (no internet permission needed:
 * the Google account's own sync uploads the events). Each step becomes a 15-minute event
 * with a popup reminder and an email reminder; Google Calendar sends the email itself.
 */
final class Cal {
    static final String[] PERMISSIONS = {Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR};
    private static final int EVENT_MINUTES = 15;

    private Cal() {}

    /** A calendar the app may write to. */
    static final class Calendar {
        final long id;
        final String name, account;
        final boolean google;

        Calendar(long id, String name, String account, boolean google) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.account = account == null ? "" : account;
            this.google = google;
        }

        String label() {
            if (name.isEmpty() || name.equals(account)) return account;
            return name + " · " + account;
        }
    }

    static boolean allowed(Context ctx) {
        for (String p : PERMISSIONS) if (ctx.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    /** Visible calendars the user can add events to: Google accounts first, their primary calendar first. */
    static List<Calendar> writable(Context ctx) {
        List<Calendar> google = new ArrayList<>(), other = new ArrayList<>();
        String[] cols = {Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
                Calendars.IS_PRIMARY};
        String where = Calendars.CALENDAR_ACCESS_LEVEL + ">=" + Calendars.CAL_ACCESS_CONTRIBUTOR + " AND " + Calendars.VISIBLE + "=1";
        try (Cursor c = ctx.getContentResolver().query(Calendars.CONTENT_URI, cols, where, null, null)) {
            if (c == null) return google;
            while (c.moveToNext()) {
                boolean g = "com.google".equals(c.getString(3));
                Calendar cal = new Calendar(c.getLong(0), c.getString(1), c.getString(2), g);
                boolean primary = !c.isNull(4) && c.getInt(4) == 1;
                List<Calendar> list = g ? google : other;
                if (primary) list.add(0, cal);
                else list.add(cal);
            }
        }
        google.addAll(other);
        return google;
    }

    /** The steps still to come (not ticked, today or later), in order. */
    static List<WineCore.Step> upcoming(WineCore core, LocalDate today) {
        List<WineCore.Step> out = new ArrayList<>();
        for (WineCore.Step s : core.steps()) {
            if (s.actionable() && !core.isDone(s.day) && !s.date.isBefore(today)) out.add(s);
        }
        return out;
    }

    /** Writes the events in one batch; returns their ids. Run off the main thread. */
    static List<Long> addSteps(Context ctx, WineCore core, long calendarId) throws Exception {
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        List<Integer> eventOps = new ArrayList<>();
        String zone = ZoneId.systemDefault().getId();
        for (WineCore.Step s : upcoming(core, LocalDate.now())) {
            long start = millis(core, s);
            int idx = ops.size();
            eventOps.add(idx);
            ops.add(ContentProviderOperation.newInsert(Events.CONTENT_URI)
                    .withValue(Events.CALENDAR_ID, calendarId)
                    .withValue(Events.TITLE, title(core, s))
                    .withValue(Events.DESCRIPTION, description(core, s))
                    .withValue(Events.DTSTART, start)
                    .withValue(Events.DTEND, start + EVENT_MINUTES * 60_000L)
                    .withValue(Events.EVENT_TIMEZONE, zone)
                    .withValue(Events.HAS_ALARM, 1)
                    .build());
            for (int method : new int[] {Reminders.METHOD_ALERT, Reminders.METHOD_EMAIL}) {
                ops.add(ContentProviderOperation.newInsert(Reminders.CONTENT_URI)
                        .withValueBackReference(Reminders.EVENT_ID, idx)
                        .withValue(Reminders.METHOD, method)
                        .withValue(Reminders.MINUTES, 0)
                        .build());
            }
        }
        ContentProviderResult[] results = ctx.getContentResolver().applyBatch(CalendarContract.AUTHORITY, ops);
        List<Long> ids = new ArrayList<>();
        for (int i : eventOps) ids.add(ContentUris.parseId(results[i].uri));
        return ids;
    }

    /** Deletes the events the app wrote (already deleted ones are skipped). Run off the main thread. */
    static void remove(Context ctx, List<Long> ids) throws Exception {
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        for (long id : ids) ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(Events.CONTENT_URI, id)).build());
        if (!ops.isEmpty()) ctx.getContentResolver().applyBatch(CalendarContract.AUTHORITY, ops);
    }

    /** Without the permission: Google Calendar's own "new event" screen, filled in with one step. */
    static Intent insertIntent(WineCore core, WineCore.Step s) {
        long start = millis(core, s);
        return new Intent(Intent.ACTION_INSERT, Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + EVENT_MINUTES * 60_000L)
                .putExtra(Events.TITLE, title(core, s))
                .putExtra(Events.DESCRIPTION, description(core, s));
    }

    private static long millis(WineCore core, WineCore.Step s) {
        LocalDateTime at = s.date.atTime(core.remindMin() / 60, core.remindMin() % 60);
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static String title(WineCore core, WineCore.Step s) {
        return "🍷 " + Notifs.title(s) + " (day " + s.day + " of " + core.recipe().total + ")";
    }

    private static String description(WineCore core, WineCore.Step s) {
        return "Christmas wine: " + core.recipe().name + ", ready " + Fmt.day(core.ready()) + ".\nAdded by Wine Timer.";
    }
}
