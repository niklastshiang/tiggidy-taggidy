package ng.tshia.tiggidytaggidy

import ng.tshia.tiggidytaggidy.core.version as coreVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The version is an integer and the same everywhere it appears (CONSTRAINTS.md, "Version"). */
class VersionTest {
    @Test
    fun versionNameIsAnIntegerAndVersionCodeIsOneMore() {
        assertTrue(BuildConfig.VERSION_NAME.isNotEmpty())
        assertTrue(BuildConfig.VERSION_NAME.all(Char::isDigit))
        assertEquals(BuildConfig.VERSION_NAME.toInt() + 1, BuildConfig.VERSION_CODE)
    }

    @Test
    fun rustCoreHasTheSameVersion() {
        assertEquals(BuildConfig.VERSION_NAME, coreVersion().toString())
    }
}
