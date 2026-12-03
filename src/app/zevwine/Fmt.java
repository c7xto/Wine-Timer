package app.zevwine;

import android.content.Context;
import android.text.format.DateFormat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Dates and times in the phone's 12/24-hour setting. */
final class Fmt {
    private Fmt() {}

    /** Minutes after midnight -> "20:00" or "8:00 PM". */
    static String clock(Context ctx, int minutes) {
        LocalTime t = LocalTime.of(minutes / 60 % 24, minutes % 60);
        String pattern = DateFormat.is24HourFormat(ctx) ? "HH:mm" : "h:mm a";
        return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
    }

    static String clock(Context ctx, LocalTime t) { return clock(ctx, t.getHour() * 60 + t.getMinute()); }

    /** "Thu 24 Dec" (the same short form as the shared texts). */
    static String day(LocalDate d) { return WineCore.DAY.format(d); }

    /** "today", "tomorrow" or "Thu 24 Dec". */
    static String dayWords(LocalDate d, LocalDate today) {
        if (d.equals(today)) return "today";
        if (d.equals(today.plusDays(1))) return "tomorrow";
        return day(d);
    }
}
