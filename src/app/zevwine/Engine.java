package app.zevwine;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Glue between the saved state and Android: every entry point (alarm, boot, time change,
 * notification button, app opened, button pressed) loads the state, applies the rules,
 * saves, then makes the phone match: reminder notification up or down, next wake-up set.
 */
final class Engine {
    private static final String TAG = "WineTimer";
    static final String ACTION_FIRE = "app.zevwine.FIRE";
    private static final long BACKUP_DELAY_MS = 2 * 60_000;

    private Engine() {}

    interface Change { void run(WineCore core, LocalDateTime now); }

    static WineCore load(Context ctx) {
        WineCore core = Store.load(ctx);
        return core == null ? new WineCore() : core;
    }

    /**
     * Re-checks now. {@code restore} is true after a reboot or app update, when the system
     * has cleared the notification: a reminder that was showing is put back, silently.
     */
    static synchronized WineCore sync(Context ctx, boolean restore) {
        return change(ctx, restore, null);
    }

    /** Applies a change (tick, setting, new batch), then re-checks and saves. */
    static synchronized WineCore change(Context ctx, Change change) {
        return change(ctx, false, change);
    }

    /** "Done" in the reminder: ticks the step and shows a short confirmation. */
    static synchronized void doneFromNotification(Context ctx) {
        WineCore before = load(ctx);
        WineCore.Step step = before.remindedStep();
        WineCore core = change(ctx, (c, now) -> c.doneFromReminder(now.toLocalDate()));
        if (step != null) Notifs.showTicked(ctx, core, step);
    }

    private static WineCore change(Context ctx, boolean restore, Change change) {
        LocalDateTime now = LocalDateTime.now();
        WineCore core = load(ctx);
        boolean wasShowing = core.showing();
        if (change != null) change.run(core, now);
        WineCore.Tick tick = core.tick(now);
        Store.save(ctx, core);

        if (tick == WineCore.Tick.REMIND) Notifs.showReminder(ctx, core, false);
        else if (!core.showing() && (wasShowing || tick == WineCore.Tick.HIDE)) Notifs.cancelReminder(ctx);
        else if (restore && core.showing()) Notifs.showReminder(ctx, core, true);
        schedule(ctx, core.nextWake(now));
        return core;
    }

    // ---- AlarmManager (same as Water Goal) ----

    private static void schedule(Context ctx, LocalDateTime at) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        PendingIntent exact = fire(ctx, 0), backup = fire(ctx, 1);
        if (at == null) {
            am.cancel(exact);
            am.cancel(backup);
            return;
        }
        long when = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); // offset of that moment, so DST-safe
        // With the "Alarms & reminders" permission it comes on time, also in Doze; without
        // it Android may deliver it later (it batches inexact alarms).
        long inexactAt = when;
        if (canScheduleExact(ctx)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, exact);
                inexactAt = when + BACKUP_DELAY_MS;
            } catch (SecurityException e) {
                Log.w(TAG, "exact alarm refused", e);
            }
        } else {
            am.cancel(exact);
        }
        // Always also an inexact one: revoking "Alarms & reminders" cancels exact alarms
        // without telling the app. If the exact one already ran, this finds nothing due.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, inexactAt, backup);
    }

    private static PendingIntent fire(Context ctx, int code) {
        Intent i = new Intent(ctx, AlarmReceiver.class).setAction(ACTION_FIRE);
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static boolean canScheduleExact(Context ctx) {
        return Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
}
