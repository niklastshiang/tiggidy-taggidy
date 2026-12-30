package ng.tshia.tiggidytaggidy

import ng.tshia.tiggidytaggidy.core.version as coreVersion
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The version is `<major>.<minor>` and the same everywhere it appears (CONSTRAINTS.md, "Version",
 * ADR 0014).
 */
class VersionTest {
    @Test
    fun versionNameIsTwoNumbersAndVersionCodeFollowsTheRule() {
        assertTrue(BuildConfig.VERSION_NAME.matches(Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")))
        assertEquals(
            ReleaseNumber.parse(BuildConfig.VERSION_NAME).versionCode,
            BuildConfig.VERSION_CODE,
        )
    }

    @Test
    fun theRuleForTheVersionCode() {
        assertEquals(11, ReleaseNumber.parse("10.0").versionCode)
        assertEquals(12, ReleaseNumber.parse("11.0").versionCode)
        assertEquals(12000, ReleaseNumber.parse("12.0").versionCode)
        assertEquals(12001, ReleaseNumber.parse("12.1").versionCode)
        assertEquals(12034, ReleaseNumber.parse("12.34").versionCode)
    }

    @Test
    fun rustCoreHasTheSameVersion() {
        assertEquals(BuildConfig.VERSION_NAME, coreVersion())
    }
}
