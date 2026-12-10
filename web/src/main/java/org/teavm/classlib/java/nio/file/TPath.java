package org.teavm.classlib.java.nio.file;

import java.io.File;

/**
 * A path in the browser build. TPaths are plain normalised strings; existence is
 * answered by {@link TFiles} against the in-memory tree in
 * {@code terrablock.web.WebFs}.
 */
public class TPath {

    public final String raw;

    public TPath(String raw) {
        this.raw = raw;
    }

    public static TPath of(String first, String... more) {
        StringBuilder sb = new StringBuilder(first);
        for (String part : more) {
            if (!part.isEmpty()) {
                if (sb.length() > 0) sb.append('/');
                sb.append(part);
            }
        }
        return new TPath(normalize(sb.toString()));
    }

    public TPath resolve(String other) {
        if (other.isEmpty()) return this;
        if (other.startsWith("/")) return new TPath(normalize(other));
        if (raw.isEmpty() || raw.equals(".")) return new TPath(normalize(other));
        return new TPath(normalize(raw.endsWith("/") ? raw + other : raw + "/" + other));
    }

    public TPath resolve(TPath other) {
        return resolve(other.raw);
    }

    public TPath toAbsolutePath() {
        return raw.startsWith("/") ? this : new TPath("/" + raw);
    }

    public TPath normalize() {
        return new TPath(normalize(raw));
    }

    public TPath getParent() {
        String trimmed = trimSlash(raw);
        int index = trimmed.lastIndexOf('/');
        if (index < 0) return null;
        if (index == 0) return new TPath("/");
        return new TPath(trimmed.substring(0, index));
    }

    public TPath getFileName() {
        String trimmed = trimSlash(raw);
        int index = trimmed.lastIndexOf('/');
        String name = index < 0 ? trimmed : trimmed.substring(index + 1);
        return name.isEmpty() ? null : new TPath(name);
    }

    public boolean startsWith(String other) {
        String prefix = trimSlash(other);
        return raw.equals(prefix) || raw.startsWith(prefix + "/");
    }

    public boolean startsWith(TPath other) {
        return startsWith(other.raw);
    }

    public boolean endsWith(String other) {
        return raw.equals(other) || raw.endsWith("/" + other);
    }

    public boolean endsWith(TPath other) {
        return endsWith(other.raw);
    }

    public TPath relativize(TPath other) {
        if (!other.raw.startsWith(raw)) return other;
        String rest = other.raw.substring(raw.length());
        while (rest.startsWith("/")) rest = rest.substring(1);
        return new TPath(rest);
    }

    public org.teavm.classlib.java.net.TURI toUri() {
        return org.teavm.classlib.java.net.TURI.create("file://" + toAbsolutePath().raw);
    }

    public File toFile() {
        return new File(raw);
    }

    @Override
    public String toString() {
        return raw;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TPath && ((TPath) other).raw.equals(raw);
    }

    @Override
    public int hashCode() {
        return raw.hashCode();
    }

    private static String trimSlash(String value) {
        String out = value;
        while (out.endsWith("/") && out.length() > 1) out = out.substring(0, out.length() - 1);
        return out;
    }

    private static String normalize(String value) {
        boolean absolute = value.startsWith("/");
        java.util.ArrayList<String> parts = new java.util.ArrayList<>();
        for (String part : value.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (!parts.isEmpty()) parts.remove(parts.size() - 1);
            } else {
                parts.add(part);
            }
        }
        StringBuilder sb = new StringBuilder();
        if (absolute) sb.append('/');
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append('/');
            sb.append(parts.get(i));
        }
        if (sb.length() == 0) return absolute ? "/" : ".";
        return sb.toString();
    }
}
