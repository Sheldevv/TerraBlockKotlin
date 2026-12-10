package org.teavm.classlib.java.nio.file;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.teavm.classlib.java.net.TURI;
import org.teavm.classlib.java.nio.file.attribute.TFileAttribute;
import org.teavm.classlib.java.nio.file.attribute.TFileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import terrablock.web.WebFs;

/** `TFiles` on top of {@link WebFs}: everything is in memory. */
public class TFiles {

    public static boolean exists(TPath path) {
        return WebFs.exists(path.raw);
    }

    public static boolean isDirectory(TPath path, TLinkOption... options) {
        return WebFs.isDirectory(path.raw);
    }

    public static boolean isRegularFile(TPath path, TLinkOption... options) {
        return WebFs.isFile(path.raw);
    }

    public static boolean exists(TPath path, TLinkOption... options) {
        return WebFs.exists(path.raw);
    }

    public static TPath createDirectories(TPath path, TFileAttribute<?>... attrs) {
        WebFs.mkdirs(path.raw);
        return path;
    }

    public static TPath createFile(TPath path, TFileAttribute<?>... attrs) throws IOException {
        if (WebFs.isFile(path.raw)) throw new IOException("already exists: " + path.raw);
        WebFs.writeBytes(path.raw, new byte[0]);
        return path;
    }

    public static long size(TPath path) throws IOException {
        byte[] bytes = WebFs.readBytes(path.raw);
        if (bytes == null) throw new IOException("no such file: " + path.raw);
        return bytes.length;
    }

    public static TPath createDirectory(TPath path) {
        WebFs.mkdirs(path.raw);
        return path;
    }

    public static String readString(TPath path) throws IOException {
        String text = WebFs.readText(path.raw);
        if (text == null) throw new IOException("no such file: " + path.raw);
        return text;
    }

    public static byte[] readAllBytes(TPath path) throws IOException {
        byte[] bytes = WebFs.readBytes(path.raw);
        if (bytes == null) throw new IOException("no such file: " + path.raw);
        return bytes;
    }

    public static TPath writeString(TPath path, CharSequence text, TOpenOption... options) {
        WebFs.writeText(path.raw, text == null ? "" : text.toString());
        return path;
    }

    public static TPath write(TPath path, byte[] bytes, TOpenOption... options) {
        WebFs.writeBytes(path.raw, bytes);
        return path;
    }

    public static TPath copy(TPath source, TPath target, TCopyOption... options) {
        byte[] bytes = WebFs.readBytes(source.raw);
        WebFs.writeBytes(target.raw, bytes == null ? new byte[0] : bytes);
        return target;
    }

    public static long copy(InputStream source, TPath target, TCopyOption... options) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = source.read(chunk)) > 0) buffer.write(chunk, 0, read);
        byte[] bytes = buffer.toByteArray();
        WebFs.writeBytes(target.raw, bytes);
        return bytes.length;
    }

    public static InputStream newInputStream(TPath path, TOpenOption... options) throws IOException {
        return new ByteArrayInputStream(readAllBytes(path));
    }

    public static OutputStream newOutputStream(TPath path, TOpenOption... options) {
        return new ByteArrayOutputStream() {
            @Override
            public void close() {
                WebFs.writeBytes(path.raw, toByteArray());
            }
        };
    }

    public static boolean deleteIfExists(TPath path) {
        return WebFs.delete(path.raw);
    }

    public static void delete(TPath path) throws IOException {
        if (!WebFs.delete(path.raw)) throw new IOException("no such file: " + path.raw);
    }

    public static Stream<TPath> list(TPath dir) {
        return paths(WebFs.children(dir.raw));
    }

    public static Stream<TPath> walk(TPath root, TFileVisitOption... options) {
        return paths(WebFs.walk(root.raw));
    }

    public static TFileTime getLastModifiedTime(TPath path, TLinkOption... options) {
        return TFileTime.fromMillis(WebFs.modified(path.raw));
    }

    public static TURI toUri(TPath path) {
        return path.toUri();
    }

    private static Stream<TPath> paths(List<String> names) {
        List<TPath> out = new ArrayList<>();
        for (String name : names) out.add(new TPath(name));
        return out.stream();
    }
}
