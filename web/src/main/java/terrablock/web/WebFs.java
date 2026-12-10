package terrablock.web;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The browser build's file system.
 *
 * The page registers every packaged asset path (from {@code assets/index.txt})
 * before the game starts, so {@code Files.isRegularFile("assets/...")} answers
 * true and the renderer can load a sprite by name.
 *
 * Everything the game writes (saves, `config.json`) is mirrored into the
 * browser's IndexedDB through {@link Tb}. {@link #hydrate()} puts those files
 * back at boot, so worlds and settings survive a reload.
 */
public final class WebFs {

    private static final Map<String, byte[]> FILES = new LinkedHashMap<>();
    private static final Set<String> DIRS = new HashSet<>();
    private static final Map<String, Long> MODIFIED = new HashMap<>();

    private WebFs() {
    }

    private static String key(String path) {
        String out = path;
        while (out.startsWith("/")) out = out.substring(1);
        while (out.endsWith("/") && out.length() > 0) out = out.substring(0, out.length() - 1);
        return out;
    }

    public static void registerAsset(String path) {
        String k = key(path);
        FILES.put(k, new byte[0]);
        MODIFIED.put(k, 0L);
        String parent = k.contains("/") ? k.substring(0, k.lastIndexOf('/')) : "";
        while (!parent.isEmpty()) {
            DIRS.add(parent);
            parent = parent.contains("/") ? parent.substring(0, parent.lastIndexOf('/')) : "";
        }
    }

    public static void mkdirs(String path) {
        String p = key(path);
        while (!p.isEmpty()) {
            DIRS.add(p);
            p = p.contains("/") ? p.substring(0, p.lastIndexOf('/')) : "";
        }
    }

    public static boolean exists(String path) {
        String k = key(path);
        return k.isEmpty() || FILES.containsKey(k) || DIRS.contains(k);
    }

    public static boolean isDirectory(String path) {
        return DIRS.contains(key(path));
    }

    public static boolean isFile(String path) {
        return FILES.containsKey(key(path));
    }

    public static String readText(String path) {
        byte[] bytes = FILES.get(key(path));
        return bytes == null ? null : new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    public static byte[] readBytes(String path) {
        return FILES.get(key(path));
    }

    public static void writeText(String path, String text) {
        writeBytes(path, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static void writeBytes(String path, byte[] bytes) {
        String k = key(path);
        FILES.put(k, bytes);
        long now = System.currentTimeMillis();
        MODIFIED.put(k, now);
        String parent = k.contains("/") ? k.substring(0, k.lastIndexOf('/')) : "";
        mkdirs(parent);
        try {
            Tb.fsPut(k, encode(bytes), (double) now);
        } catch (Throwable ignored) {
            // No bridge (a test harness, or storage refused): stay in memory.
        }
    }

    /** Puts back the files a previous visit saved. Call once, before the game starts. */
    public static void hydrate() {
        String keys;
        try {
            keys = Tb.fsKeys();
        } catch (Throwable ignored) {
            return;
        }
        if (keys == null || keys.isEmpty()) return;
        for (String raw : keys.split("\n")) {
            String p = key(raw);
            if (p.isEmpty()) continue;
            String data;
            try {
                data = Tb.fsGet(p);
            } catch (Throwable ignored) {
                continue;
            }
            if (data == null) continue;
            FILES.put(p, decode(data));
            MODIFIED.put(p, (long) Tb.fsTime(p));
            String parent = p.contains("/") ? p.substring(0, p.lastIndexOf('/')) : "";
            mkdirs(parent);
        }
    }

    public static boolean delete(String path) {
        String k = key(path);
        if (FILES.remove(k) != null) {
            forget(k);
            return true;
        }
        if (DIRS.remove(k)) {
            List<String> kill = new ArrayList<>();
            for (String name : FILES.keySet()) {
                if (name.startsWith(k + "/")) kill.add(name);
            }
            for (String name : kill) FILES.remove(name);
            forget(k);
            return true;
        }
        return false;
    }

    private static void forget(String path) {
        MODIFIED.remove(path);
        try {
            Tb.fsDelete(path);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Direct children (files and folders) as full paths, like `Files.list`.
     *
     * The world list reads `path.fileName` to find the seed folder, so returning
     * every descendant here would hide every save.
     */
    public static List<String> children(String dir) {
        String k = key(dir);
        String prefix = k.isEmpty() ? "" : k + "/";
        Set<String> out = new HashSet<>();
        List<String> names = new ArrayList<>();
        names.addAll(FILES.keySet());
        names.addAll(DIRS);
        for (String name : names) {
            if (!name.startsWith(prefix) || name.length() <= prefix.length()) continue;
            String rest = name.substring(prefix.length());
            int slash = rest.indexOf('/');
            String child = slash >= 0 ? rest.substring(0, slash) : rest;
            out.add(prefix + child);
        }
        List<String> result = new ArrayList<>(out);
        java.util.Collections.sort(result);
        return result;
    }

    public static List<String> walk(String root) {
        String k = key(root);
        String prefix = k.isEmpty() ? "" : k + "/";
        List<String> out = new ArrayList<>();
        for (String name : FILES.keySet()) if (name.startsWith(prefix)) out.add(name);
        for (String name : DIRS) if (name.startsWith(prefix)) out.add(name);
        out.sort(String::compareTo);
        return out;
    }

    public static long modified(String path) {
        Long value = MODIFIED.get(key(path));
        return value == null ? 0L : value;
    }

    // ---------------------------------------------------------------- base64 --
    private static final char[] BASE64 =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private static String encode(byte[] data) {
        StringBuilder out = new StringBuilder((data.length + 2) / 3 * 4);
        int i = 0;
        while (i + 2 < data.length) {
            int n = ((data[i] & 0xff) << 16) | ((data[i + 1] & 0xff) << 8) | (data[i + 2] & 0xff);
            out.append(BASE64[(n >> 18) & 63]).append(BASE64[(n >> 12) & 63])
                .append(BASE64[(n >> 6) & 63]).append(BASE64[n & 63]);
            i += 3;
        }
        int rest = data.length - i;
        if (rest == 1) {
            int n = (data[i] & 0xff) << 16;
            out.append(BASE64[(n >> 18) & 63]).append(BASE64[(n >> 12) & 63]).append("==");
        } else if (rest == 2) {
            int n = ((data[i] & 0xff) << 16) | ((data[i + 1] & 0xff) << 8);
            out.append(BASE64[(n >> 18) & 63]).append(BASE64[(n >> 12) & 63])
                .append(BASE64[(n >> 6) & 63]).append('=');
        }
        return out.toString();
    }

    private static byte[] decode(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(text.length() * 3 / 4 + 3);
        int buffer = 0;
        int bits = 0;
        for (int i = 0; i < text.length(); i++) {
            int value = base64Value(text.charAt(i));
            if (value < 0) continue;
            buffer = (buffer << 6) | value;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((buffer >> bits) & 0xff);
            }
        }
        return out.toByteArray();
    }

    private static int base64Value(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }
}
