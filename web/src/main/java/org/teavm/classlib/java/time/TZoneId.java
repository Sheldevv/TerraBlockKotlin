package org.teavm.classlib.java.time;

/** Only the system zone is ever asked for; timestamps are shown in UTC. */
public class TZoneId {

    public static TZoneId systemDefault() {
        return new TZoneId();
    }

    public static TZoneId of(String id) {
        return new TZoneId();
    }

    public String getId() {
        return "UTC";
    }
}
