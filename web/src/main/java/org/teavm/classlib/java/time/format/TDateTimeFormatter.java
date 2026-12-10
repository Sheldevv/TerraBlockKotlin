package org.teavm.classlib.java.time.format;

import org.teavm.classlib.java.time.TInstant;
import org.teavm.classlib.java.time.temporal.TTemporalAccessor;

/**
 * A tiny formatter: the game only ever prints save timestamps as
 * `yyyy-MM-dd HH:mm`, so that pattern is implemented directly and anything else
 * falls back to the instant's number of milliseconds.
 */
public class TDateTimeFormatter {

    private final String pattern;

    private TDateTimeFormatter(String pattern) {
        this.pattern = pattern;
    }

    public static TDateTimeFormatter ofPattern(String pattern) {
        return new TDateTimeFormatter(pattern);
    }

    public String format(TTemporalAccessor value) {
        if (!(value instanceof TInstant)) return String.valueOf(value);
        long millis = ((TInstant) value).toEpochMilli();
        long minutes = Math.floorDiv(millis, 60000L);
        long days = Math.floorDiv(minutes, 1440L);
        int hour = (int) Math.floorMod(minutes, 1440L) / 60;
        int minute = (int) Math.floorMod(minutes, 60L);
        int[] date = civilFromDays(days);
        if ("yyyy-MM-dd HH:mm".equals(pattern)) {
            return pad(date[0], 4) + "-" + pad(date[1], 2) + "-" + pad(date[2], 2)
                + " " + pad(hour, 2) + ":" + pad(minute, 2);
        }
        return String.valueOf(millis);
    }

    private static String pad(int value, int width) {
        StringBuilder sb = new StringBuilder(String.valueOf(value));
        while (sb.length() < width) sb.insert(0, '0');
        return sb.toString();
    }

    /** Days since 1970-01-01 to a proleptic Gregorian y/m/d (Howard Hinnant's algorithm). */
    private static int[] civilFromDays(long days) {
        long z = days + 719468L;
        long era = (z >= 0 ? z : z - 146096L) / 146097L;
        long doe = z - era * 146097L;
        long yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L;
        long y = yoe + era * 400L;
        long doy = doe - (365L * yoe + yoe / 4L - yoe / 100L);
        long mp = (5L * doy + 2L) / 153L;
        long d = doy - (153L * mp + 2L) / 5L + 1L;
        long m = mp < 10L ? mp + 3L : mp - 9L;
        long year = m <= 2L ? y + 1L : y;
        return new int[] {(int) year, (int) m, (int) d};
    }
}
