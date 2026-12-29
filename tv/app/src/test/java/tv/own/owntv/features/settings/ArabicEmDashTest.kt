package tv.own.owntv.features.settings

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element

class ArabicEmDashTest {

    @Test
    fun arabicSettingsSetupCoreAndProfileStringsHaveNoEmDash() {
        val valuesArDir = locateValuesArDir()
        val offenders = mutableListOf<String>()
        var checkedEntries = 0

        for ((fileName, namePrefix) in TARGET_FILES) {
            val file = File(valuesArDir, fileName)
            assertTrue("Missing Arabic resource file: ${file.path}", file.isFile)
            checkedEntries += checkResourceFile(file, namePrefix, offenders)
        }

        assertTrue("Expected to inspect Arabic strings, found $checkedEntries", checkedEntries > 0)
        if (offenders.isNotEmpty()) {
            fail(
                "Arabic strings must not contain em-dash (—) or \\u2014:\n" +
                    offenders.joinToString("\n"),
            )
        }
    }

    private fun checkResourceFile(
        file: File,
        namePrefix: String?,
        offenders: MutableList<String>,
    ): Int {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val root = document.documentElement
        var count = 0

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            if (namePrefix != null && !name.startsWith(namePrefix)) continue

            when (node.tagName) {
                "string" -> {
                    count++
                    recordIfEmDash(file.name, name, node.textContent, offenders)
                }
                "plurals" -> {
                    val items = node.getElementsByTagName("item")
                    for (j in 0 until items.length) {
                        val item = items.item(j) as? Element ?: continue
                        count++
                        val quantity = item.getAttribute("quantity")
                        recordIfEmDash(file.name, "$name[$quantity]", item.textContent, offenders)
                    }
                }
            }
        }
        return count
    }

    private fun recordIfEmDash(
        fileName: String,
        entryName: String,
        text: String,
        offenders: MutableList<String>,
    ) {
        if (EM_DASH in text || ESCAPED_EM_DASH in text) {
            offenders += "$fileName:$entryName -> $text"
        }
    }

    // Walks up from the module's test working directory to find core/core/src/main/res/values-ar.
    private fun locateValuesArDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, VALUES_AR_RELATIVE_PATH)
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        error("Could not locate $VALUES_AR_RELATIVE_PATH from ${File(".").canonicalPath}")
    }

    private companion object {
        const val EM_DASH = '\u2014'
        const val ESCAPED_EM_DASH = "\\u2014"
        const val VALUES_AR_RELATIVE_PATH = "core/core/src/main/res/values-ar"

        val TARGET_FILES = listOf(
            "strings_settings.xml" to null,
            "strings_setup.xml" to null,
            "strings.xml" to null,
            "strings_features.xml" to "profiles_",
        )
    }
}
