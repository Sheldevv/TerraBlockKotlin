package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.S

/**
 * Fixed-rate tick system. Handlers run once per tick; [schedule] queues a
 * one-shot callback a number of ticks from now (used by block logic timers).
 */
object Ticks {

    private val handlers = ArrayList<() -> Unit>()
    private val scheduled = HashMap<Long, Scheduled>()
    private var nextId = 0L

    private class Scheduled(val at: Long, val action: () -> Unit)

    fun register(handler: () -> Unit): () -> Unit {
        handlers += handler
        return handler
    }

    fun unregister(handler: () -> Unit) {
        handlers.remove(handler)
    }

    /** Runs [action] once, [delayTicks] ticks from now. Returns a cancellable id. */
    fun schedule(delayTicks: Long, action: () -> Unit): Long {
        nextId += 1
        scheduled[nextId] = Scheduled(S.tickCount + delayTicks, action)
        return nextId
    }

    fun cancel(id: Long) {
        scheduled.remove(id)
    }

    fun update(dt: Double) {
        S.tickAccumulator += dt
        val interval = 1.0 / Cfg.tickRate
        if (S.tickAccumulator > 1.0) S.tickAccumulator = 1.0 // anti-spiral
        while (S.tickAccumulator >= interval) {
            S.tickAccumulator -= interval
            S.tickCount += 1

            // One-shots first, so a scheduled callback sees this tick's count.
            if (scheduled.isNotEmpty()) {
                val due = scheduled.filterValues { it.at <= S.tickCount }
                for ((id, entry) in due) {
                    scheduled.remove(id)
                    entry.action()
                }
            }
            for (handler in handlers.toList()) handler()
        }
    }
}
