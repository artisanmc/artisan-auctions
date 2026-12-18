package net.artisanmc.auctions.files

import org.yaml.snakeyaml.Yaml
import kotlin.test.*

/** The texts of the menus and dialogs the add-on ships, kept in its lang files under `auctions.`. */
class ShippedTextsTest {
    private val languages = listOf("en", "fr", "es", "pt", "de", "ru", "pl", "zh")
    private val key = Regex("""\{i18n:([^}"]+)}""")

    private val shippedKeys: Set<String> by lazy {
        ModuleFiles.PATHS.filter { it.startsWith("menus/") || it.startsWith("dialogs/") || it.startsWith("variants/") }
            .flatMap { path -> key.findAll(javaClass.getResource("/module/$path")!!.readText()).map { it.groupValues[1].trim() } }
            .toSortedSet()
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
