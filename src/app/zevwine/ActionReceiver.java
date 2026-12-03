package app.zevwine;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The reminder's "Done" (ticks the step without opening the app) and "Snooze 1 h" buttons, and swiping it away. */
public class ActionReceiver extends BroadcastReceiver {
    static final String ACTION_DONE = "app.zevwine.DONE";
    static final String ACTION_SNOOZE = "app.zevwine.SNOOZE";
    static final String ACTION_DISMISS = "app.zevwine.DISMISS";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent.getAction();
        Notifs.cancelTest(ctx); // the test reminder is only a preview: any button closes it
        if (ACTION_DONE.equals(a)) Engine.doneFromNotification(ctx);
        else if (ACTION_SNOOZE.equals(a)) Engine.change(ctx, (core, now) -> core.snooze(now));
        else if (ACTION_DISMISS.equals(a)) Engine.change(ctx, (core, now) -> core.dismiss());
    }
}
