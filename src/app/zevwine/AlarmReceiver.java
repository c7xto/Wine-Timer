package app.zevwine;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Woken by the scheduled reminder, and by the system after a reboot, an app update, a
 * clock or time-zone change, or the exact-alarm permission changing. In every case:
 * re-check the saved state, remind if due, and set the next wake-up.
 */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        boolean restore = Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        Engine.sync(ctx, restore);
    }
}
