package terrablock.core

/**
 * `use` without Kotlin's exception-suppression machinery.
 *
 * The stdlib version routes through `kotlin.internal.PlatformImplementations`,
 * whose initialiser calls `Class.newInstance`; TeaVM cannot compile that
 * (`org.teavm.platform.Platform.prepareNewInstance` has no import binding), so
 * code compiled for the browser imports this one instead.
 */
inline fun <T : AutoCloseable?, R> T.use(block: (T) -> R): R {
    var closed = false
    try {
        return block(this)
    } catch (e: Throwable) {
        closed = true
        try {
            this?.close()
        } catch (_: Throwable) {
            // The original failure is the interesting one.
        }
        throw e
    } finally {
        if (!closed) this?.close()
    }
}
