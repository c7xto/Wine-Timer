package app.zevwine;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/** Keeps the whole state as one text value in SharedPreferences (written with commit, so it is on disk before a receiver returns). */
final class Store {
    private static final String TAG = "WineTimer";
    private static final String KEY = "core";

    private Store() {}

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("state", Context.MODE_PRIVATE);
    }

    /** The saved state, or null on first launch (or if the saved text was unreadable). */
    static synchronized WineCore load(Context ctx) {
        String text = prefs(ctx).getString(KEY, null);
        WineCore core = WineCore.load(text);
        // Unreadable (should not happen): keep a copy before the fresh start overwrites it.
        if (core == null && text != null) prefs(ctx).edit().putString(KEY + "_unreadable", text).commit();
        return core;
    }

    static synchronized void save(Context ctx, WineCore core) {
        if (!prefs(ctx).edit().putString(KEY, core.save()).commit()) Log.e(TAG, "could not save state");
    }

    /** Small UI flags (for example "notification permission already asked once"). */
    static SharedPreferences ui(Context ctx) {
        return ctx.getSharedPreferences("ui", Context.MODE_PRIVATE);
    }
}
