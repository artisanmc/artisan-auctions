package net.artisanmc.auctions.files

import net.artisanmc.modules.api.template.TemplateDeclaration
import org.yaml.snakeyaml.Yaml
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

internal val legacyFiles = TemplateDeclaration.fromResourceFolder(
    VariantFilesTest::class.java.classLoader, "legacy", "legacy", 1
).build()

/** Older projects can still contain the Bedrock variant. */
class VariantFilesTest {
    private val otherClick = Regex("^\\s*(right|shift_left|shift_right|middle|drop)\\s*:", RegexOption.MULTILINE)

    /**
     * A variant's menu takes the inputs of the module's menu (Artisan leaves it out otherwise, and
     * its players silently get the module's), and the Bedrock versions only use the left click,
     * the only one Bedrock sends.
     */
    @Test fun `the legacy variant keeps the inputs and Bedrock only taps`() {
        val files = ModuleFiles.template(javaClass.classLoader)
        val rules = Yaml().load<Map<String, Any?>>(legacyFiles.getFile("variants.yml")!!.decodeToString())
        assertEquals(listOf("bedrock"), rules["variants"])
        val path = "menus/ah_main.yml"
        assertEquals(setOf("variants.yml", "variants/bedrock/$path"), legacyFiles.paths.toSet())
        val text = legacyFiles.getFile("variants/bedrock/$path")!!.decodeToString()
        val variant = Yaml().load<Map<String, Any?>>(text)
        val module = Yaml().load<Map<String, Any?>>(files.getFile(path)!!.decodeToString())
        assertEquals(module["inputs"], variant["inputs"])
        assertFalse(otherClick.containsMatchIn(text))
    }
}
