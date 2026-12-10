package terrablock.core.model

/**
 * Anything mobs can chase and hit. Implemented by the local [Player] and by
 * server-side peers, which lets one enemy AI serve both game modes.
 */
interface Damageable {
    var x: Double
    var y: Double
    var w: Double
    var h: Double
    var vx: Double
    var vy: Double
    var health: Int
    var hurt: Double
    var onGround: Boolean
}

val Damageable.centerX: Double get() = x + w / 2
val Damageable.centerY: Double get() = y + h / 2
