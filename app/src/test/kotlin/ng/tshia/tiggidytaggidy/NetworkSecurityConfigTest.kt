package ng.tshia.tiggidytaggidy

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/**
 * Release builds trust the system CAs alone; only debug builds add the user's CAs (SPEC-pipeline
 * decision 7). Read from the source file, as the manifest names it.
 */
class NetworkSecurityConfigTest {
    private val root: Element =
        DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(File("src/main/res/xml/network_security_config.xml"))
            .documentElement

    private fun sources(section: String): List<String> {
        val sections = root.getElementsByTagName(section)
        assertEquals(1, sections.length)
        val certificates = (sections.item(0) as Element).getElementsByTagName("certificates")
        return (0 until certificates.length).map {
            (certificates.item(it) as Element).getAttribute("src")
        }
    }

    @Test
    fun releaseTrustsTheSystemCasAloneAndNoCleartext() {
        assertEquals(listOf("system"), sources("base-config"))
        val base = root.getElementsByTagName("base-config").item(0) as Element
        assertEquals("false", base.getAttribute("cleartextTrafficPermitted"))
        assertEquals(0, root.getElementsByTagName("domain-config").length)
    }

    @Test
    fun onlyTheDebugOverridesAddTheUsersCas() {
        assertEquals(listOf("user"), sources("debug-overrides"))
    }

    @Test
    fun theManifestUsesThisConfig() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertEquals(
            1,
            Regex("""android:networkSecurityConfig="@xml/network_security_config"""")
                .findAll(manifest)
                .count(),
        )
    }
}
