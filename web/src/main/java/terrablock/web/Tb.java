package terrablock.web;

import org.teavm.jso.JSBody;

/**
 * The JavaScript bridge. Every method is a direct call into `tb.js`; they live in
 * Java rather than Kotlin because TeaVM only recognises `@JSBody` on plain
 * `native` methods, which Kotlin's `external` does not produce.
 */
public final class Tb {

    private Tb() {
    }

    // ---------------------------------------------------------------- window --
    @JSBody(params = {}, script = "return TB.width();")
    public static native int width();

    @JSBody(params = {}, script = "return TB.height();")
    public static native int height();

    @JSBody(params = {}, script = "return TB.fps();")
    public static native int fps();

    @JSBody(params = {"visible"}, script = "TB.cursor(visible);")
    public static native void setCursor(boolean visible);

    @JSBody(params = {}, script = "TB.toggleFullscreen();")
    public static native void toggleFullscreen();

    @JSBody(params = {}, script = "return TB.fullscreen();")
    public static native boolean isFullscreen();

    @JSBody(params = {"name"}, script = "TB.screenshot(name);")
    public static native void screenshot(String name);

    @JSBody(params = {}, script = "TB.close();")
    public static native void closeWindow();

    @JSBody(params = {"r", "g", "b", "a"}, script = "TB.clear(r,g,b,a);")
    public static native void clear(byte r, byte g, byte b, byte a);

    // --------------------------------------------------------------- drawing --
    @JSBody(params = {"x", "y", "w", "h", "r", "g", "b", "a"}, script = "TB.rect(x,y,w,h,r,g,b,a);")
    public static native void rect(float x, float y, float w, float h, byte r, byte g, byte b, byte a);

    @JSBody(
        params = {"x", "y", "w", "h", "roundness", "r", "g", "b", "a"},
        script = "TB.roundRect(x,y,w,h,roundness,r,g,b,a);"
    )
    public static native void roundRect(
        float x, float y, float w, float h, float roundness, byte r, byte g, byte b, byte a
    );

    @JSBody(
        params = {"x", "y", "w", "h", "roundness", "r", "g", "b", "a"},
        script = "TB.roundOutline(x,y,w,h,roundness,r,g,b,a);"
    )
    public static native void roundOutline(
        float x, float y, float w, float h, float roundness, byte r, byte g, byte b, byte a
    );

    @JSBody(
        params = {"x", "y", "w", "h", "thickness", "r", "g", "b", "a"},
        script = "TB.rectLines(x,y,w,h,thickness,r,g,b,a);"
    )
    public static native void rectLines(
        float x, float y, float w, float h, float thickness, byte r, byte g, byte b, byte a
    );

    @JSBody(params = {"x", "y", "radius", "r", "g", "b", "a"}, script = "TB.circle(x,y,radius,r,g,b,a);")
    public static native void circle(float x, float y, float radius, byte r, byte g, byte b, byte a);

    @JSBody(params = {"x", "y", "radius", "r", "g", "b", "a"}, script = "TB.circleRing(x,y,radius,r,g,b,a);")
    public static native void circleRing(float x, float y, float radius, byte r, byte g, byte b, byte a);

    @JSBody(
        params = {"x1", "y1", "x2", "y2", "thickness", "r", "g", "b", "a"},
        script = "TB.line(x1,y1,x2,y2,thickness,r,g,b,a);"
    )
    public static native void line(
        float x1, float y1, float x2, float y2, float thickness, byte r, byte g, byte b, byte a
    );

    @JSBody(
        params = {"x1", "y1", "x2", "y2", "x3", "y3", "r", "g", "b", "a"},
        script = "TB.triangle(x1,y1,x2,y2,x3,y3,r,g,b,a);"
    )
    public static native void triangle(
        float x1, float y1, float x2, float y2, float x3, float y3, byte r, byte g, byte b, byte a
    );

    @JSBody(params = {"x", "y", "w", "h"}, script = "TB.scissor(x,y,w,h);")
    public static native void scissor(int x, int y, int w, int h);

    @JSBody(params = {}, script = "TB.noScissor();")
    public static native void noScissor();

    // ------------------------------------------------------------------ text --
    @JSBody(params = {"weight", "size"}, script = "TB.font(weight,size);")
    public static native void fontLoad(String weight, int size);

    @JSBody(
        params = {"text", "x", "y", "size", "bold", "r", "g", "b", "a", "spacing"},
        script = "TB.text(text,x,y,size,bold,r,g,b,a,spacing);"
    )
    public static native void text(
        String text, float x, float y, int size, boolean bold,
        byte r, byte g, byte b, byte a, float spacing
    );

    @JSBody(params = {"text", "size", "bold", "spacing"}, script = "return TB.measure(text,size,bold,spacing);")
    public static native float measure(String text, int size, boolean bold, float spacing);

    // -------------------------------------------------------------- textures --
    @JSBody(params = {"path"}, script = "return TB.loadTexture(path);")
    public static native int texLoad(String path);

    @JSBody(params = {"id"}, script = "return TB.texW(id);")
    public static native int texW(int id);

    @JSBody(params = {"id"}, script = "return TB.texH(id);")
    public static native int texH(int id);

    @JSBody(
        params = {"id", "sx", "sy", "sw", "sh", "dx", "dy", "dw", "dh", "r", "g", "b", "a"},
        script = "TB.texDraw(id,sx,sy,sw,sh,dx,dy,dw,dh,r,g,b,a);"
    )
    public static native void texDraw(
        int id, float sx, float sy, float sw, float sh, float dx, float dy, float dw, float dh,
        byte r, byte g, byte b, byte a
    );

    // ----------------------------------------------------------------- input --
    @JSBody(params = {"key"}, script = "return TB.keyDown(key);")
    public static native boolean keyDown(int key);

    @JSBody(params = {"key"}, script = "return TB.keyPressed(key);")
    public static native boolean keyPressed(int key);

    @JSBody(params = {"button"}, script = "return TB.mouseDown(button);")
    public static native boolean mouseDown(int button);

    @JSBody(params = {"button"}, script = "return TB.mousePressed(button);")
    public static native boolean mousePressed(int button);

    @JSBody(params = {"button"}, script = "return TB.mouseReleased(button);")
    public static native boolean mouseReleased(int button);

    @JSBody(params = {}, script = "return TB.mouseX();")
    public static native int mouseX();

    @JSBody(params = {}, script = "return TB.mouseY();")
    public static native int mouseY();

    @JSBody(params = {}, script = "return TB.wheel();")
    public static native float mouseWheel();

    @JSBody(params = {}, script = "return TB.nextChar();")
    public static native int nextChar();

    @JSBody(params = {}, script = "TB.endFrame();")
    public static native void endFrame();

    // ------------------------------------------------------------------ misc --
    @JSBody(params = {}, script = "return TB.now();")
    public static native double now();

    @JSBody(params = {"cb"}, script = "TB.start(cb);")
    public static native void startLoop(FrameCallback cb);

    @JSBody(params = {"url"}, script = "return TB.readText(url);")
    public static native String readText(String url);

    @JSBody(params = {"message"}, script = "TB.boot(message);")
    public static native void boot(String message);

    // ------------------------------------------------------------ touch UI --
    // Raw fingers, in game pixels. Kotlin decides what each one means.
    @JSBody(params = {}, script = "return TB.touchCount();")
    public static native int touchCount();

    @JSBody(params = {"i"}, script = "return TB.touchId(i);")
    public static native int touchId(int index);

    @JSBody(params = {"i"}, script = "return TB.touchX(i);")
    public static native float touchX(int index);

    @JSBody(params = {"i"}, script = "return TB.touchY(i);")
    public static native float touchY(int index);

    @JSBody(params = {"i"}, script = "return TB.touchUp(i);")
    public static native boolean touchUp(int index);

    @JSBody(params = {}, script = "return TB.stickActive();")
    public static native boolean stickActive();

    @JSBody(params = {}, script = "return TB.stickDX();")
    public static native float stickDX();

    @JSBody(params = {}, script = "return TB.stickDY();")
    public static native float stickDY();

    @JSBody(params = {}, script = "return TB.stickOX();")
    public static native float stickOX();

    @JSBody(params = {}, script = "return TB.stickOY();")
    public static native float stickOY();

    @JSBody(params = {"on"}, script = "TB.setLeftHanded(on);")
    public static native void setLeftHanded(boolean on);

    @JSBody(params = {"focused"}, script = "TB.textFocus(focused);")
    public static native void textFocus(boolean focused);

    @JSBody(params = {"ui"}, script = "TB.setUiMode(ui);")
    public static native void setUiMode(boolean ui);

    @JSBody(params = {}, script = "return TB.isTouch();")
    public static native boolean isTouch();

    /** 0 keyboard, 1 touch screen, 2 gamepad: the device that moved last. */
    @JSBody(params = {}, script = "return TB.inputMode();")
    public static native int inputMode();

    @JSBody(params = {"pad"}, script = "return TB.gamepadAvailable(pad);")
    public static native boolean gamepadAvailable(int pad);

    @JSBody(params = {"pad", "button"}, script = "return TB.gamepadDown(pad,button);")
    public static native boolean gamepadDown(int pad, int button);

    @JSBody(params = {"pad", "axis"}, script = "return TB.gamepadAxis(pad,axis);")
    public static native float gamepadAxis(int pad, int axis);

    // ------------------------------------------------------------ file store --
    // Saves and settings are mirrored into IndexedDB so they outlive a reload.
    // Bytes travel as base64 because a JS bridge cannot pass a byte array.
    @JSBody(params = {}, script = "return TB.fsKeys();")
    public static native String fsKeys();

    @JSBody(params = {"path"}, script = "return TB.fsGet(path);")
    public static native String fsGet(String path);

    @JSBody(params = {"path"}, script = "return TB.fsTime(path);")
    public static native double fsTime(String path);

    @JSBody(params = {"path", "data", "time"}, script = "TB.fsPut(path,data,time);")
    public static native void fsPut(String path, String base64, double time);

    @JSBody(params = {"path"}, script = "TB.fsDelete(path);")
    public static native void fsDelete(String path);
}
