package ng.tshia.tiggidytaggidy.shell.setup

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.settings.onAtFirst

/**
 * What the bar step shows and stores (SPEC-setup-bar 1, 4): fifteen switches, the fourteen items
 * and the cover's second switch. [items] holds an item while its switch is on, and [BarItem.COVER]
 * while "Fill in missing covers" is on; [improve] is "Improve existing covers".
 */
data class BarChoice(val items: Set<BarItem>, val improve: Boolean) {
    /** Whether the switch of [item] is on; for the cover, the fill switch. */
    fun isOn(item: BarItem): Boolean = item in items

    /** All switches are off: the step then says that the app does nothing. */
    val nothing: Boolean
        get() = items.isEmpty() && !improve

    /** [item]'s switch set to [on]; for the cover, the fill switch. */
    fun with(item: BarItem, on: Boolean): BarChoice =
        copy(items = if (on) items + item else items - item)

    companion object {
        /** What is on until the owner chooses: every item but those that begin switched off. */
        val DEFAULT =
            BarChoice(BarItem.entries.filterTo(mutableSetOf()) { it.onAtFirst }, improve = true)
    }
}
