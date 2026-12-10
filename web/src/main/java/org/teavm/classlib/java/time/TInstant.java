package org.teavm.classlib.java.time;

import org.teavm.classlib.java.time.temporal.TTemporalAccessor;

/** An instant, as milliseconds since the epoch (the browser has no java.time). */
public class TInstant implements TTemporalAccessor {

    public static final TInstant EPOCH = new TInstant(0L);

    private final long millis;

    private TInstant(long millis) {
        this.millis = millis;
    }

    public static TInstant ofEpochMilli(long millis) {
        return new TInstant(millis);
    }

    public static TInstant now() {
        return new TInstant(System.currentTimeMillis());
    }

    public long toEpochMilli() {
        return millis;
    }

    public TZoneId atZone(TZoneId zone) {
        return zone;
    }

    @Override
    public String toString() {
        return TInstant.class.getSimpleName() + "[" + millis + "]";
    }
}
