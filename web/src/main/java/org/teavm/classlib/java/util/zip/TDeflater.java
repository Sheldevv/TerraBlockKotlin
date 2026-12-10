package org.teavm.classlib.java.util.zip;

/**
 * zlib deflate with stored (uncompressed) blocks only.
 *
 * The browser has no synchronous compressor. Saves are written by wrapping the
 * payload in stored blocks, which every inflater understands; the size cost is
 * irrelevant next to correctness, and the format stays a normal zlib stream.
 */
public class TDeflater {

    private byte[] input = new byte[0];
    private int inputOffset;
    private byte[] output;
    private int outputPos;
    private boolean finished;
    private boolean ended;

    public TDeflater(int level) {
    }

    public TDeflater() {
    }

    public void setInput(byte[] bytes) {
        this.input = bytes == null ? new byte[0] : bytes;
        this.inputOffset = 0;
        this.output = null;
        this.outputPos = 0;
        this.finished = false;
    }

    public void finish() {
        finished = true;
    }

    public boolean finished() {
        if (output == null) return false;
        return outputPos >= output.length;
    }

    public int deflate(byte[] buffer) {
        return deflate(buffer, 0, buffer.length);
    }

    public int deflate(byte[] buffer, int offset, int length) {
        if (output == null) output = build();
        int remaining = output.length - outputPos;
        int count = Math.min(remaining, length);
        System.arraycopy(output, outputPos, buffer, offset, count);
        outputPos += count;
        return count;
    }

    public int getTotalIn() {
        return input.length;
    }

    public void end() {
        ended = true;
    }

    public boolean ended() {
        return ended;
    }

    private byte[] build() {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(0x78);
        out.write(0x01);
        int pos = 0;
        while (pos < input.length || input.length == 0) {
            int chunk = Math.min(65535, input.length - pos);
            boolean last = pos + chunk >= input.length;
            out.write(last ? 1 : 0);
            out.write(chunk & 0xff);
            out.write((chunk >> 8) & 0xff);
            int nlen = (~chunk) & 0xffff;
            out.write(nlen & 0xff);
            out.write((nlen >> 8) & 0xff);
            out.write(input, pos, chunk);
            pos += chunk;
            if (last) break;
        }
        long adler = adler32(input);
        out.write((int) ((adler >> 24) & 0xff));
        out.write((int) ((adler >> 16) & 0xff));
        out.write((int) ((adler >> 8) & 0xff));
        out.write((int) (adler & 0xff));
        return out.toByteArray();
    }

    private static long adler32(byte[] data) {
        long a = 1;
        long b = 0;
        for (byte value : data) {
            a = (a + (value & 0xff)) % 65521;
            b = (b + a) % 65521;
        }
        return (b << 16) | a;
    }
}
