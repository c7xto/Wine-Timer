package app.zevwine;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

import java.time.LocalDate;
import java.util.Arrays;

/** The step reminder (Done, Snooze 1 h, Tell family), a test reminder, and the short "ticked" confirmation. */
final class Notifs {
    static final String CH_REMIND = "reminders";
    static final String CH_TICKED = "ticked";
    private static final int ID = 1, TEST_ID = 2;

    private Notifs() {}

    static void ensureChannels(Context ctx) {
        NotificationChannel remind = new NotificationChannel(CH_REMIND, "Wine step reminders", NotificationManager.IMPORTANCE_DEFAULT);
        remind.setDescription("Once on each step day (start, stir, strain, bottle) at the time you chose.");
        NotificationChannel ticked = new NotificationChannel(CH_TICKED, "Step ticked", NotificationManager.IMPORTANCE_LOW);
        ticked.setDescription("A short confirmation after \"Done\" in a reminder.");
        ticked.setShowBadge(false);
        manager(ctx).createNotificationChannels(Arrays.asList(remind, ticked));
    }

    /** "Stir the wine", "Strain the wine"... */
    static String title(WineCore.Step s) {
        switch (s.kind) {
            case START: return "Start the wine jar";
            case STIR: return "Stir the wine";
            case STRAIN: return "Strain the wine";
            default: return "Bottle the wine";
        }
    }

    /** Posts the reminder for the step it is about. {@code silent}: put back after a restart without sound. */
    static void showReminder(Context ctx, WineCore core, boolean silent) {
        WineCore.Step s = core.remindedStep();
        if (s == null) return;
        LocalDate today = LocalDate.now();
        String title = title(s) + (s.date.equals(today) ? " today" : " (" + Fmt.day(s.date) + ")");
        String text = "Day " + s.day + " of " + core.recipe().total + " · ready " + Fmt.day(core.ready());
        post(ctx, ID, title, text, silent);
    }

    /** "Send a test reminder": the same reminder, now, about today's job. */
    static void showTest(Context ctx, WineCore core) {
        WineCore.Job job = core.job(LocalDate.now());
        String text = core.hasBatch() ? job.detail : "Set up a batch to get real reminders.";
        post(ctx, TEST_ID, "Test: " + job.headline, text, false);
    }

    private static void post(Context ctx, int id, String title, String text, boolean silent) {
        ensureChannels(ctx);
        Icon icon = Icon.createWithResource(ctx, R.drawable.ic_notif);
        Notification.Builder b = new Notification.Builder(ctx, CH_REMIND)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(ctx.getColor(R.color.wine))
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openApp(ctx, null, 0))
                .setDeleteIntent(action(ctx, ActionReceiver.ACTION_DISMISS, 3))
                .addAction(new Notification.Action.Builder(icon, "Done", action(ctx, ActionReceiver.ACTION_DONE, 1)).build())
                .addAction(new Notification.Action.Builder(icon, "Snooze 1 h", action(ctx, ActionReceiver.ACTION_SNOOZE, 2)).build())
                .addAction(new Notification.Action.Builder(icon, "Tell family",
                        openApp(ctx, MainActivity.ACTION_TELL, 1)).build());
        // Silent: a lone group child that only lets a (never posted) summary alert. Same trick as NotificationCompat.setSilent.
        if (silent) b.setGroup("restored").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        manager(ctx).notify(id, b.build());
    }

    /** Replaces the reminder with a quiet confirmation that goes away by itself. */
    static void showTicked(Context ctx, WineCore core, WineCore.Step step) {
        ensureChannels(ctx);
        manager(ctx).cancel(TEST_ID);
        Notification n = new Notification.Builder(ctx, CH_TICKED)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(ctx.getColor(R.color.wine))
                .setContentTitle("Ticked: " + step.title().toLowerCase(java.util.Locale.ENGLISH) + ", day " + step.day)
                .setContentText(core.job(LocalDate.now()).headline)
                .setCategory(Notification.CATEGORY_STATUS)
                .setContentIntent(openApp(ctx, null, 0))
                .setAutoCancel(true)
                .setTimeoutAfter(6_000)
                .build();
        manager(ctx).notify(ID, n);
    }

    static void cancelTest(Context ctx) {
        manager(ctx).cancel(TEST_ID);
    }

    static void cancelReminder(Context ctx) {
        manager(ctx).cancel(ID);
        manager(ctx).cancel(TEST_ID);
    }

    /** A button handled by ActionReceiver, without opening the app. */
    private static PendingIntent action(Context ctx, String what, int code) {
        Intent i = new Intent(ctx, ActionReceiver.class).setAction(what);
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent openApp(Context ctx, String action, int code) {
        Intent i = new Intent(ctx, MainActivity.class).setAction(action);
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static NotificationManager manager(Context ctx) {
        return ctx.getSystemService(NotificationManager.class);
    }
}
