package org.teavm.classlib.java.nio.file;

public class TStandardOpenOption implements TOpenOption {
    public static final TOpenOption READ = new TStandardOpenOption();
    public static final TOpenOption WRITE = new TStandardOpenOption();
    public static final TOpenOption CREATE = new TStandardOpenOption();
    public static final TOpenOption TRUNCATE_EXISTING = new TStandardOpenOption();
    public static final TOpenOption APPEND = new TStandardOpenOption();
}
