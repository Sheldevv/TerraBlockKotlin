package org.teavm.classlib.java.nio.file;

public class TPaths {
    public static TPath get(String first, String... more) {
        StringBuilder sb = new StringBuilder(first);
        for (String part : more) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '/') sb.append('/');
            sb.append(part);
        }
        return new TPath(sb.toString());
    }
}
