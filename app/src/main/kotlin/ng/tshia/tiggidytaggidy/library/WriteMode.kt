package ng.tshia.tiggidytaggidy.library

/**
 * Whether the app writes into the music by itself (SPEC-suggestions 4, 5): [AUTOMATIC] is release
 * 6's behaviour and the default; in [MANUAL] what the app would write is kept as suggestions until
 * the owner accepts it. The owner's own taps write in both modes (6).
 */
enum class WriteMode {
    AUTOMATIC,
    MANUAL;

    companion object {
        /** The mode before the owner chooses one, and after an update from release 6. */
        val DEFAULT = AUTOMATIC

        /**
         * The mode stored under [name]. Nothing stored (an update from an earlier release) reads as
         * [DEFAULT]; a value this build does not know (a later release's, or damage) reads as
         * [MANUAL], the safe one: the app never writes without consent.
         */
        fun fromStored(name: String?): WriteMode =
            if (name == null) DEFAULT else entries.firstOrNull { it.name == name } ?: MANUAL
    }
}
