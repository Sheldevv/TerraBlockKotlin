package org.teavm.classlib.java.nio.file.attribute;

public class TFileTime {

    public org.teavm.classlib.java.time.TInstant toInstant() {
        return org.teavm.classlib.java.time.TInstant.ofEpochMilli(millis);
    }
    private final long millis;

    private TFileTime(long millis) {
        this.millis = millis;
    }

    public static TFileTime fromMillis(long millis) {
        return new TFileTime(millis);
    }

    public long toMillis() {
        return millis;
    }

    @Override
    public String toString() {
        return Long.toString(millis);
    }
}
