package terrablock.core

/**
 * What the desktop can do that the browser cannot: hand a folder to the OS file
 * manager, launch a process. The desktop entry point fills these in; the browser
 * leaves them null and the call sites fall back to a message.
 */
object DesktopHooks {

    /** Opens [path] in the system file manager. Returns false when nothing opened. */
    var openFolder: ((String) -> Boolean)? = null
}
