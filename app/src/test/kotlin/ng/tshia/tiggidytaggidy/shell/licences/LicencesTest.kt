package ng.tshia.tiggidytaggidy.shell.licences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LicencesTest {
    private val shipped = licenceSource(RuntimeEnvironment.getApplication())

    @Test
    fun theIndexIsReadWithEveryField() {
        val index =
            """{"app": "a.txt", "libraries": [
                {"name": "lofty", "version": "1.0", "licence": "MIT", "url": "https://x.test/l",
                 "texts": ["b.txt", "c.txt"]},
                {"name": "bare", "version": "2", "licence": "ISC", "url": "https://x.test/b",
                 "texts": []}]}"""
        val source = LicenceSource { if (it == "index.json") index else "text of $it" }
        val lofty = Library("lofty", "1.0", "MIT", "https://x.test/l", listOf("b.txt", "c.txt"))
        val bare = Library("bare", "2", "ISC", "https://x.test/b", emptyList())
        assertEquals(Licences("a.txt", listOf(lofty, bare)), source.licences)
        assertNull(lofty.takenIn("de"))
        assertEquals(lofty, source.library("lofty 1.0"))
        assertNull(source.library("lofty 2.0"))
        assertEquals(listOf("text of b.txt", "text of c.txt"), source.paragraphs(lofty.texts))
    }

    @Test
    fun aSourceCreditNamesWhatWasTakenAndHasNoVersion() {
        val index =
            """{"app": "a.txt", "libraries": [
                {"name": "Mornye", "version": "", "licence": "LGPL-3.0",
                 "url": "https://github.com/mornyeapp/Mornye",
                 "taken": {"en": "the spectral cutoff estimator, ported to Rust",
                           "de": "der Schätzer für das Ende des Spektrums, nach Rust übertragen"},
                 "texts": ["l.txt", "g.txt"]}]}"""
        val source = LicenceSource { if (it == "index.json") index else "text" }
        val mornye = source.library("Mornye")!!
        assertEquals("the spectral cutoff estimator, ported to Rust", mornye.takenIn("en"))
        assertEquals(
            "der Schätzer für das Ende des Spektrums, nach Rust übertragen",
            mornye.takenIn("de"),
        )
        // A language the credit has no words for gets the English ones.
        assertEquals("the spectral cutoff estimator, ported to Rust", mornye.takenIn("fr"))
        assertEquals(listOf("l.txt", "g.txt"), mornye.texts)
    }

    @Test
    fun mornyeIsCreditedInTheShippedLicencesWithBothTexts() {
        val mornye = shipped.library("Mornye")!!
        assertEquals("LGPL-3.0", mornye.licence)
        assertEquals("https://github.com/mornyeapp/Mornye", mornye.url)
        assertEquals("the spectral cutoff estimator, ported to Rust", mornye.takenIn("en"))
        assertEquals(
            "der Schätzer für das Ende des Spektrums, nach Rust übertragen",
            mornye.takenIn("de"),
        )
        val texts = mornye.texts.map { shipped.paragraphs(listOf(it)).first() }
        assertTrue(texts[0].contains("GNU LESSER GENERAL PUBLIC LICENSE"))
        assertTrue(texts[1].contains("GNU GENERAL PUBLIC LICENSE"))
    }

    @Test
    fun everyShippedLibraryHasAnIdOfItsOwnAndItsTextsAreThere() {
        val libraries = shipped.licences.libraries
        assertEquals(libraries.size, libraries.map { it.id }.toSet().size)
        for (library in libraries) {
            for (text in library.texts) {
                assertTrue("${library.id}: $text", shipped.paragraphs(listOf(text)).isNotEmpty())
            }
        }
        assertTrue(
            shipped.paragraphs(listOf(shipped.licences.app)).first().contains("GNU GENERAL PUBLIC"),
        )
    }

    @Test
    fun noWordOfAShippedTextIsLostOrChanged() {
        val words = Regex("""\S+""")
        val assets = RuntimeEnvironment.getApplication().assets
        val files = assets.list("licences")!!.filter { it.endsWith(".txt") }
        assertTrue(files.isNotEmpty())
        for (file in files) {
            val text = assets.open("licences/$file").use { it.readBytes().decodeToString() }
            assertEquals(
                file,
                words.findAll(text).map { it.value }.toList(),
                paragraphsOf(text).flatMap { p -> words.findAll(p).map { it.value } },
            )
        }
    }

    @Test
    fun linesBrokenForATerminalAreJoined() {
        val text =
            """
            Permission is hereby granted, free of charge, to any person obtaining a copy
            of this software and associated documentation files, to deal in the Software
            without restriction.

            The second paragraph.
            """
                .trimIndent()
        assertEquals(
            listOf(
                "Permission is hereby granted, free of charge, to any person obtaining a copy " +
                    "of this software and associated documentation files, to deal in the Software " +
                    "without restriction.",
                "The second paragraph.",
            ),
            paragraphsOf(text),
        )
    }

    @Test
    fun anIndentedFirstLineIsJoinedToo() {
        val lines =
            listOf(
                "  The licenses for most software and other practical works are designed",
                "to take away your freedom to share and change the works.  By contrast,",
                "the GNU General Public License is intended to guarantee your freedom to",
                "share and change all versions of a program--to make sure it remains free",
            )
        assertEquals(
            listOf(lines.joinToString(" ").trim()),
            paragraphsOf(lines.joinToString(System.lineSeparator())),
        )
    }

    @Test
    fun aLineWiderThanATerminalDoesNotKeepTheOthersApart() {
        val lines =
            listOf(
                "LIMITATION OF LIABILITY. IN NO EVENT WILL INTEL BE LIABLE FOR ANY DAMAGES, BUT NOT",
                "LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES, OR ANY OF THE FOLLOWING:",
                "BUSINESS INTERRUPTION ".repeat(8).trim(),
            )
        assertEquals(
            listOf(lines.joinToString(" ")),
            paragraphsOf(lines.joinToString(System.lineSeparator())),
        )
    }

    @Test
    fun linesThatEndEarlyStayLines() {
        val text = "Apache License\nVersion 2.0, January 2004\nhttp://www.apache.org/licenses/"
        assertEquals(listOf(text), paragraphsOf(text))
    }

    @Test
    fun aCentredHeadingKeepsItsLines() {
        val lines =
            listOf(
                "                    GNU GENERAL PUBLIC LICENSE",
                "                       Version 3, 29 June 2007",
            )
        assertEquals(
            lines.map { it.trim() },
            paragraphsOf(lines.joinToString(System.lineSeparator())).single().lines(),
        )
    }

    @Test
    fun aCopyrightAndAListItemBeginALineOfTheirOwn() {
        val long = "Copyright (c) 2016 The First Author and everybody else who helped to write it"
        val second = "Copyright (c) 2017 The Second Author"
        assertEquals(listOf("$long\n$second"), paragraphsOf("$long\n$second"))
        val item = "* Redistributions of source code must retain the above copyright notice, this"
        assertEquals(listOf("$item\n* Next"), paragraphsOf("$item\n  * Next"))
        val numbered =
            "1. Redistributions of source code must retain the above copyright notice, as"
        assertEquals(listOf("$numbered\n2. Next"), paragraphsOf("$numbered\n2. Next"))
        assertEquals(listOf("$numbered\n(b) Next"), paragraphsOf("$numbered\n(b) Next"))
    }

    @Test
    fun blankLinesWithSpacesAndWindowsLineEndsSeparateParagraphsToo() {
        assertEquals(listOf("One", "Two", "Three"), paragraphsOf("\n\nOne\n  \nTwo\r\n\r\nThree\n"))
    }
}
