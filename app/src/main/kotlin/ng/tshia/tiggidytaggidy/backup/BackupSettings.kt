package ng.tshia.tiggidytaggidy.backup

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks

/**
 * The settings by the names they have in a backup (SPEC-backup 1). The names are part of the file's
 * form: one that exists never changes. A new setting gets a line here and no new format; what an
 * app does not know it leaves out ([known]).
 */
class BackupSettings(
    private val store: SettingsStore,
    /** A run for the lookups that waits follows the two switches for mobile data. */
    private val followNetworkRule: () -> Unit = {},
    /** The model downloads follow their switch (SPEC-models-mobile). */
    private val followModelSwitch: () -> Unit = {},
    /** Also gives the periodic run its new interval. */
    private val changeInterval: (CheckInterval) -> Unit,
) {
    /** One setting: how it reads, and how a text is taken (null: a text it cannot take). */
    private class Setting(val read: () -> String, val taken: (String) -> (() -> Unit)?)

    private val settings: Map<String, Setting> = buildMap {
        for (item in BarItem.entries - BarItem.COVER) {
            put(
                "bar_${item.name.lowercase()}",
                switch({ store.isOnBar(item) }) { store.setOnBar(item, it) },
            )
        }
        put("cover_fill", switch(store::coverFill) { store.coverFill = it })
        put("cover_improve", switch(store::coverImprove) { store.coverImprove = it })
        put("cover_quality", choice(store::coverQuality) { store.coverQuality = it })
        put("cover_shrink", switch(store::coverShrink) { store.coverShrink = it })
        put("cover_limit", choice(store::coverLimit) { store.coverLimit = it })
        put("grouping", choice(store::grouping) { store.grouping = it })
        put("colours", choice(store::colours) { store.colours = it })
        put(
            "colour_block",
            Setting({ store.colourBlock.toString() }) { text ->
                text
                    .toIntOrNull()
                    ?.takeIf { it in 0 until ColourBlocks.COUNT }
                    ?.let { { store.colourBlock = it } }
            },
        )
        put("text_thickness", choice(store::textThickness) { store.textThickness = it })
        put("existing_songs", switch(store::workOnExisting) { store.workOnExisting = it })
        put("check_lyrics", switch(store::checkLyrics) { store.checkLyrics = it })
        put(
            "mobile_data",
            switch(store::manualMetered) {
                store.manualMetered = it
                followNetworkRule()
            },
        )
        put(
            "mobile_data_lookups",
            switch(store::lookupsMetered) {
                store.lookupsMetered = it
                followNetworkRule()
            },
        )
        put(
            "models_mobile_data",
            switch(store::modelsMetered) {
                store.modelsMetered = it
                followModelSwitch()
            },
        )
        put("news", switch(store::newsWanted) { store.newsWanted = it })
        put("interval", choice(store::interval, changeInterval))
        put(MODE, choice(::mode) { store.storeWriteMode(it) })
    }

    /** "Just do it" that is only held back is what the owner chose (SPEC-backup 11). */
    private fun mode(): WriteMode = if (store.modeHeld) WriteMode.AUTOMATIC else store.writeMode

    /** Every setting as it is now. */
    fun read(): Map<String, String> = settings.mapValues { it.value.read() }

    /** Those of [wanted] this version knows and can take, the mode last. */
    fun known(wanted: Map<String, String>): Map<String, String> =
        settings.keys
            .mapNotNull { name -> wanted[name]?.let { name to it } }
            .filter { (name, value) -> settings.getValue(name).taken(value) != null }
            .toMap()

    /** Sets the setting [name] to [value]; one this version cannot take stays as it is. */
    fun set(name: String, value: String) {
        settings[name]?.taken?.invoke(value)?.invoke()
    }

    /** The setting [name] now; null for one this version does not know. */
    fun now(name: String): String? = settings[name]?.read?.invoke()

    internal companion object {
        /** "Just do it" or "Ask first". */
        const val MODE = "write_mode"

        private fun switch(read: () -> Boolean, write: (Boolean) -> Unit) =
            Setting({ read().toString() }) { text ->
                text.toBooleanStrictOrNull()?.let { { write(it) } }
            }

        private inline fun <reified T : Enum<T>> choice(
            crossinline read: () -> T,
            crossinline write: (T) -> Unit,
        ) =
            Setting({ read().name.lowercase() }) { text ->
                enumValues<T>().firstOrNull { it.name.lowercase() == text }?.let { { write(it) } }
            }
    }
}
