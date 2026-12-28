package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/** The language the screen is shown in, for the letter case of its words (Turkish i and İ). */
internal val screenLocale: Locale
    @Composable get() = LocalConfiguration.current.locales[0]

/** A name of the texts as a label of its own: "Track number", in Turkish "İsim". */
internal fun asLabel(name: String, locale: Locale) = name.replaceFirstChar { it.titlecase(locale) }

/**
 * A name inside a sentence: it starts in lower case ("lyrics, cover"), but not an abbreviation
 * ("BPM"). Only German nouns keep their capital (SPEC-languages 5).
 */
internal fun inSentence(name: String, locale: Locale): String =
    if (locale.language != "de" && name.length > 1 && name[1].isLowerCase()) {
        name.replaceFirstChar { it.lowercase(locale) }
    } else {
        name
    }
