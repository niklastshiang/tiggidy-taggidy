package ng.tshia.tiggidytaggidy

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Every text that names a release takes it as `<major>.<minor>`, in every language (ADR 0014). */
@RunWith(RobolectricTestRunner::class)
class VersionTextsTest {
    @Test
    fun everyLanguageTakesAReleaseNumberWithADot() {
        for (language in StringsTest.PLURAL_FORMS.keys) {
            val qualifier = if (language == "values") "en" else language.removePrefix("values-")
            RuntimeEnvironment.setQualifiers("+$qualifier")
            val context = RuntimeEnvironment.getApplication()
            val texts =
                listOf(
                    context.getString(R.string.news_label, "12.1"),
                    context.getString(R.string.backup_from, "12.1", "x"),
                    context.getString(R.string.backup_locked, "12.1"),
                    context.getString(R.string.backup_newer_text, "12.1", "12.0"),
                    context.getString(R.string.tile_about_version, "12.1"),
                )
            for (text in texts) assertTrue("$language: $text", "12.1" in text)
        }
    }
}
