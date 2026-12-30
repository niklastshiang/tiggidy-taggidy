package ng.tshia.tiggidytaggidy.shell.news

/**
 * A release number, `<major>.<minor>`, two numbers and no third (ADR 0014). Releases up to 11.0
 * were counted and published by the major number alone, so none of them has a minor number.
 */
data class ReleaseNumber(val major: Int, val minor: Int) : Comparable<ReleaseNumber> {
    init {
        require(major >= 0 && minor in 0..MAX_MINOR) { "no release number: $major.$minor" }
        require(minor == 0 || major > LAST_PLAIN_MAJOR) { "no release $major.$minor existed" }
    }

    /**
     * The version code of the release, the same rule as in `app/build.gradle.kts` and
     * `scripts/release.py`: one more than the number up to release 11.0, whose codes are published,
     * and `major * 1000 + minor` after it.
     */
    val versionCode: Int
        get() = if (major <= LAST_PLAIN_MAJOR && minor == 0) major + 1 else major * 1000 + minor

    override fun compareTo(other: ReleaseNumber): Int =
        compareValuesBy(this, other, ReleaseNumber::major, ReleaseNumber::minor)

    override fun toString(): String = "$major.$minor"

    companion object {
        private const val LAST_PLAIN_MAJOR = 11
        private const val MAX_MINOR = 999
        private val TEXT = Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")

        /** The number in [text], such as a `versionName`. */
        fun parse(text: String): ReleaseNumber {
            val (major, minor) =
                requireNotNull(TEXT.matchEntire(text)) { "no release number: $text" }.destructured
            return ReleaseNumber(major.toInt(), minor.toInt())
        }
    }
}
