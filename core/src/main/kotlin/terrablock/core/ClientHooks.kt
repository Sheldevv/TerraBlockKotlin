package terrablock.core

import terrablock.core.systems.LogicCell

/**
 * Client-provided callbacks.
 *
 * Block interaction in core sometimes needs to open a full-screen editor or
 * focus a station tab, which are client-only concerns. The client installs
 * these at start-up; the headless server leaves them null.
 */
object ClientHooks {

    /**
     * Named block menus, keyed by `BlockDef.menu`. The client registers the
     * vanilla ones; a mod adds its own without a core change, which is what
     * makes `configure = "menu"` a data field rather than a hardcoded switch.
     */
    val menus: LinkedHashMap<String, (terrablock.core.model.Block) -> Boolean> = LinkedHashMap()

    /** Opens a registered menu; false when no side registered it (headless). */
    fun openMenu(kind: String, block: terrablock.core.model.Block): Boolean =
        menus[kind]?.invoke(block) ?: false

    /** Opens the circuit-board editor for a logic cell. */
    var openBoardEditor: ((LogicCell) -> Unit)? = null

    /** Opens the program editor for a programmable circuit. */
    var openProgramEditor: ((LogicCell) -> Unit)? = null

    /** Selects a station tab (1 = crafting, 2 = furnace, 3 = chest). */
    var setStationTab: ((Int) -> Unit)? = null

    /** Invoked by the pause menu to quit to the title screen. */
    var requestQuitToMenu: (() -> Unit)? = null

    /** Fingers on a touch screen; null on a frontend without touch input. */
    var touch: TouchSource? = null
}
