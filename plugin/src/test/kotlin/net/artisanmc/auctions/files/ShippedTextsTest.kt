package net.artisanmc.auctions.files

import org.yaml.snakeyaml.Yaml
import kotlin.test.*

/** The module's translations also serve legacy menus on upgraded servers. */
class ShippedTextsTest {
    private val languages = listOf("en", "fr", "es", "pt", "de", "ru", "pl", "zh")
    private val key = Regex("""\{i18n:([^}"]+)}""")

    private val shippedKeys: Set<String> by lazy {
        listOf(ModuleFiles.template(javaClass.classLoader), legacyFiles).flatMap { files ->
            files.paths.filter { "menus/" in it || it.startsWith("dialogs/") }.flatMap { path ->
                key.findAll(files.getFile(path)!!.decodeToString()).map { it.groupValues[1].trim() }
            }
        }.toSortedSet()
    }

    private fun valueAt(lang: String, key: String): Any? =
        key.split('.').fold(Yaml().load<Any?>(javaClass.getResource("/module/lang/$lang.yml")!!.readText())) { node, segment ->
            (node as? Map<*, *>)?.get(segment)
        }

    @Test fun `every shipped text is written in each language`() {
        assertTrue(shippedKeys.isNotEmpty())
        for (lang in languages) {
            assertEquals(emptyList(), shippedKeys.filter { valueAt(lang, it) !is String }, lang)
        }
    }

    @Test fun `the shipped texts are the add-on's own keys`() =
        assertEquals(emptyList(), shippedKeys.filterNot { it.startsWith("auctions.") && !it.startsWith("auctions.messages.") })
}
