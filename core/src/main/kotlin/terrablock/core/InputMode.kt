package terrablock.core

/**
 * The device that produced the last input.
 *
 * The game shows the controls of this device and nothing else: a keyboard and
 * mouse by default, the on-screen rings after a finger touches the screen, and
 * a small pad hint after a controller moves. Any key goes straight back to
 * [KEYBOARD], so a player never has to find a setting.
 */
enum class InputMode { KEYBOARD, TOUCH, GAMEPAD }
