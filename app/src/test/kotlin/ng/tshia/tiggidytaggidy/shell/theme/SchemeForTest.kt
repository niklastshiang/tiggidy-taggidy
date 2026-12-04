package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemeForTest {
    private val blocks = 0 until ColourBlocks.COUNT

    private fun pairs(s: ColorScheme): List<Triple<String, Color, Color>> =
        listOf(
            Triple("onPrimary/primary", s.onPrimary, s.primary),
            Triple("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer),
            Triple("onSecondary/secondary", s.onSecondary, s.secondary),
            Triple(
                "onSecondaryContainer/secondaryContainer",
                s.onSecondaryContainer,
                s.secondaryContainer,
            ),
            Triple("onTertiary/tertiary", s.onTertiary, s.tertiary),
            Triple(
                "onTertiaryContainer/tertiaryContainer",
                s.onTertiaryContainer,
                s.tertiaryContainer,
            ),
            Triple("onError/error", s.onError, s.error),
            Triple("onBackground/background", s.onBackground, s.background),
            Triple("onSurface/surface", s.onSurface, s.surface),
            Triple("onSurface/surfaceContainer", s.onSurface, s.surfaceContainer),
            Triple("onSurface/surfaceContainerHigh", s.onSurface, s.surfaceContainerHigh),
            Triple("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface),
            Triple("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer),
            Triple(
                "onSurfaceVariant/surfaceContainerHigh",
                s.onSurfaceVariant,
                s.surfaceContainerHigh,
            ),
        )

    private fun scheme(block: Int, dark: Boolean) = schemeFor(ColourBlocks.hue(block), dark)

    @Test
    fun everyHueACoverCanNameHoldsEveryTextPairInBothThemes() {
        // A cover names a whole degree (coverHue), so these 720 schemes are all there can be.
        for (hue in 0 until 360) {
            for (dark in listOf(false, true)) {
                val s = schemeFor(hue.toDouble(), dark)
                val own =
                    derivedTiggidyColors(if (dark) DarkTiggidyColors else LightTiggidyColors, s)
                val all =
                    pairs(s).filter { "Error" !in it.first } +
                        listOf(
                            Triple("error/primaryContainer", s.error, s.primaryContainer),
                            Triple("onSurface/primaryContainer", s.onSurface, s.primaryContainer),
                            Triple(
                                "onSurfaceVariant/primaryContainer",
                                s.onSurfaceVariant,
                                s.primaryContainer,
                            ),
                            Triple("good/primaryContainer", own.good, s.primaryContainer),
                            Triple("primary/background", s.primary, s.background),
                            Triple("primary/surfaceContainer", s.primary, s.surfaceContainer),
                        )
                for ((name, on, role) in all) {
                    assertTrue(
                        "hue $hue dark=$dark $name: ${contrastRatio(on, role)}",
                        contrastRatio(on, role) >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun theLouderLooksPairsHaveEnoughContrastInEveryBlockAndBothThemes() {
        for (block in blocks) {
            for (dark in listOf(false, true)) {
                val s = scheme(block, dark)
                val own = if (dark) DarkTiggidyColors else LightTiggidyColors
                val pairs =
                    listOf(
                        // The lyrics card: a failed state's text, the time pills.
                        Triple("error/primaryContainer", s.error, s.primaryContainer),
                        Triple("onSurface/surface", s.onSurface, s.surface),
                        // The tonal buttons on the progress card and the undo card.
                        Triple(
                            "onSecondaryContainer/secondaryContainer",
                            s.onSecondaryContainer,
                            s.secondaryContainer,
                        ),
                        // A gap among the tags.
                        Triple("onGapContainer/gapContainer", own.onGapContainer, own.gapContainer),
                        // A song that just became done: its card in primaryContainer.
                        Triple("onSurface/primaryContainer", s.onSurface, s.primaryContainer),
                        Triple(
                            "onSurfaceVariant/primaryContainer",
                            s.onSurfaceVariant,
                            s.primaryContainer,
                        ),
                        Triple("good/primaryContainer", own.good, s.primaryContainer),
                        // The large titles.
                        Triple("primary/background", s.primary, s.background),
                        Triple("primary/surfaceContainer", s.primary, s.surfaceContainer),
                    )
                for ((name, on, role) in pairs) {
                    assertTrue(
                        "block $block dark=$dark $name: ${contrastRatio(on, role)}",
                        contrastRatio(on, role) >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun everyOnRoleHasEnoughContrastAgainstItsRoleInEveryBlockAndBothThemes() {
        for (block in blocks) {
            for (dark in listOf(false, true)) {
                for ((name, on, role) in pairs(scheme(block, dark))) {
                    assertTrue(
                        "block $block dark=$dark $name: ${contrastRatio(on, role)}",
                        contrastRatio(on, role) >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun theOnRolesOfTheRotatedRolesReachTheMarginOf4Point6() {
        for (block in blocks) {
            for (dark in listOf(false, true)) {
                for ((name, on, role) in
                    pairs(scheme(block, dark)).filter { "Error" !in it.first }) {
                    assertTrue(
                        "block $block dark=$dark $name: ${contrastRatio(on, role)}",
                        contrastRatio(on, role) >= 4.6 - 0.02,
                    )
                }
            }
        }
    }

    @Test
    fun theTwelvePrimariesDifferFromOneAnotherInBothThemes() {
        for (dark in listOf(false, true)) {
            assertEquals(12, blocks.map { scheme(it, dark).primary }.toSet().size)
            assertEquals(12, blocks.map { scheme(it, dark).primaryContainer }.toSet().size)
        }
    }

    @Test
    fun noRoleIsLeftAtMaterialsDefaultPurple() {
        val light = lightColorScheme()
        val dark = darkColorScheme()
        for (block in blocks - ColourBlocks.VIOLET) {
            for ((s, default) in
                listOf(scheme(block, false) to light, scheme(block, true) to dark)) {
                assertNotEquals("primary $block", default.primary, s.primary)
                assertNotEquals("secondary $block", default.secondary, s.secondary)
                assertNotEquals("tertiary $block", default.tertiary, s.tertiary)
                assertNotEquals("background $block", default.background, s.background)
                assertNotEquals("surfaceVariant $block", default.surfaceVariant, s.surfaceVariant)
                assertNotEquals("inversePrimary $block", default.inversePrimary, s.inversePrimary)
                assertNotEquals("inverseSurface $block", default.inverseSurface, s.inverseSurface)
                assertNotEquals("surfaceTint $block", default.surfaceTint, s.surfaceTint)
                assertNotEquals("primaryFixed $block", default.primaryFixed, s.primaryFixed)
            }
        }
        // The violet block is the violet scheme itself, so its primary is the app's, not
        // Material's.
        assertNotEquals(light.primary, scheme(ColourBlocks.VIOLET, false).primary)
        assertNotEquals(dark.primary, scheme(ColourBlocks.VIOLET, true).primary)
    }

    @Test
    fun theErrorRolesAreKeptInEveryBlock() {
        for (block in blocks) {
            val l = scheme(block, false)
            val d = scheme(block, true)
            assertEquals(LightColorScheme.error, l.error)
            assertEquals(LightColorScheme.errorContainer, l.errorContainer)
            assertEquals(LightColorScheme.onErrorContainer, l.onErrorContainer)
            assertEquals(DarkColorScheme.error, d.error)
            assertEquals(DarkColorScheme.errorContainer, d.errorContainer)
        }
    }

    @Test
    fun theSameHueGivesTheSameSchemeEveryTime() {
        for (block in blocks) {
            for (dark in listOf(false, true)) {
                assertEquals(scheme(block, dark), schemeFor(ColourBlocks.hue(block), dark))
            }
        }
        assertSame(scheme(3, false), scheme(3, false))
        assertNotEquals(scheme(3, false), scheme(3, true))
    }

    @Test
    fun theVioletBlockIsTheAppsVioletSchemeWithinEightBitRounding() {
        for ((own, given) in
            listOf(
                scheme(ColourBlocks.VIOLET, false) to LightColorScheme,
                scheme(ColourBlocks.VIOLET, true) to DarkColorScheme,
            )) {
            for ((derived, original) in
                listOf(
                    own.primary to given.primary,
                    own.primaryContainer to given.primaryContainer,
                    own.background to given.background,
                    own.surfaceContainer to given.surfaceContainer,
                    own.onSurfaceVariant to given.onSurfaceVariant,
                )) {
                assertTrue("$derived vs $original", distance(derived, original) < 0.01)
            }
        }
    }

    /** The distance between two colours in OKLab. */
    private fun distance(a: Color, b: Color): Double {
        val x = a.toOklch()
        val y = b.toOklch()
        val ax = x.c * Math.cos(Math.toRadians(x.h))
        val ay = x.c * Math.sin(Math.toRadians(x.h))
        val bx = y.c * Math.cos(Math.toRadians(y.h))
        val by = y.c * Math.sin(Math.toRadians(y.h))
        val dl = x.l - y.l
        return Math.sqrt(dl * dl + hypot(ax - bx, ay - by).let { it * it })
    }

    @Test
    fun theDerivedSchemesReproduceTheFourOldPreparedOnesWithinATolerance() {
        // The primary, secondary, tertiary and background of the prepared blue, teal, green and
        // orange schemes of the first version (light, dark), at their target hues.
        data class Old(val hue: Double, val light: List<Long>, val dark: List<Long>)
        val old =
            listOf(
                Old(
                    255.0,
                    listOf(0xFF005EB8, 0xFF575F74, 0xFF735472, 0xFFF9F9FF),
                    listOf(0xFFA8CAFF, 0xFFBFC6E1, 0xFFE3BBDF, 0xFF121418),
                ),
                Old(
                    195.0,
                    listOf(0xFF036E6E, 0xFF47656A, 0xFF525F83, 0xFFF3FCFF),
                    listOf(0xFF7DDADE, 0xFFADCED6, 0xFFB8C8F6, 0xFF0F1516),
                ),
                Old(
                    145.0,
                    listOf(0xFF02751D, 0xFF4E6658, 0xFF346977, 0xFFF4FCF9),
                    listOf(0xFFA0D9A8, 0xFFB3CFC0, 0xFF98D4E7, 0xFF101512),
                ),
                Old(
                    50.0,
                    listOf(0xFF974501, 0xFF6E5B4A, 0xFF5A663F, 0xFFFEF9F2),
                    listOf(0xFFF7B991, 0xFFD8C3AE, 0xFFC0D1A2, 0xFF17130F),
                ),
            )
        for (o in old) {
            for ((dark, expected) in listOf(false to o.light, true to o.dark)) {
                val s = schemeFor(o.hue, dark)
                val got = listOf(s.primary, s.secondary, s.tertiary, s.background)
                got.zip(expected).forEachIndexed { i, (derived, was) ->
                    assertTrue(
                        "hue ${o.hue} dark=$dark role $i: $derived vs ${Color(was)}",
                        distance(derived, Color(was)) < OLD_TOLERANCE,
                    )
                }
            }
        }
    }

    @Test
    fun theExtrasOfEveryBlockAreDerivedFromItsRoles() {
        for (dark in listOf(false, true)) {
            val own = if (dark) DarkTiggidyColors else LightTiggidyColors
            for (block in blocks) {
                val scheme = scheme(block, dark)
                val derived = derivedTiggidyColors(own, scheme)
                assertEquals(
                    scheme.primary.copy(alpha = 0.35f).compositeOver(scheme.primaryContainer),
                    derived.cardTrack,
                )
                assertEquals(own.copy(cardTrack = derived.cardTrack), derived)
            }
        }
    }

    private companion object {
        const val OLD_TOLERANCE = 0.003
    }
}
