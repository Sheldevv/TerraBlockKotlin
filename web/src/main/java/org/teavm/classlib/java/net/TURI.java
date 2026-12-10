package org.teavm.classlib.java.net;

/** Minimal TURI: only what the client asks for (a file TURL string). */
public class TURI {
    private final String spec;

    private TURI(String spec) {
        this.spec = spec;
    }

    public static TURI create(String spec) {
        return new TURI(spec);
    }

    public TURL toURL() {
        return new TURL(spec);
    }

    @Override
    public String toString() {
        return spec;
    }
}
