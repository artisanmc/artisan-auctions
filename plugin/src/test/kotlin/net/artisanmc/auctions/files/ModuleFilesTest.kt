package net.artisanmc.auctions.files

import net.artisanmc.modules.api.project.ProjectContentApi
import net.artisanmc.modules.api.project.ProjectMigration
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.jar.JarFile
import kotlin.test.*

class ModuleFilesTest {
    private val root = Files.createTempDirectory("auc-files").toFile()

    @AfterTest fun cleanup() { root.deleteRecursively() }

    @Test fun `the plugin jar ships the standalone system template with no legacy variants`() {
        val template = ModuleFiles.template(javaClass.classLoader)
        assertTrue(template.isSystem)
        assertEquals(mapOf("menus" to 4, "dialogs" to 7, "lang" to 8, "settings" to 1),
            template.paths.groupingBy { it.substringBefore('/') }.eachCount())
        val root = "${ModuleFiles.ROOT}/"
        JarFile(System.getProperty("pluginJar")).use { jar ->
            val files = jar.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toList()
            assertFalse(files.any { it.startsWith("legacy/") })
            assertEquals(template.paths.map { root + it }.sorted(), files.filter { it.startsWith(root) }.sorted())
            assertContains(files, "config.yml")
        }
    }

    private fun settings(files: Map<String, String>, registered: Boolean = true): ModuleFiles.Settings {
        val type = ProjectContentApi::class.java
        val projects = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            assertEquals("read", method.name)
            assertEquals("auctions", args[0])
            files[args[1] as String]
        } as ProjectContentApi
        val template = if (registered) ModuleFiles.template(javaClass.classLoader) else null
        return ModuleFiles.Settings(projects, "auctions", template)
    }

    @Test fun `reloads before installation use the bundled settings and later reloads follow the project`() {
        val files = mutableMapOf<String, String>()
        val source = settings(files)
        val bundled = javaClass.getResource("/module/settings/config.yml")!!.readText()
        assertEquals(bundled, source.read())
        assertEquals(bundled, source.read())
        files["artisan-shipped.yml"] = "installed"
        files["settings/config.yml"] = "edited"
        assertEquals("edited", source.read())
        files["settings/config.yml"] = "edited again"
        assertEquals("edited again", source.read())
        files.remove("settings/config.yml")
        assertNull(source.read())
    }

    @Test fun `a missing file on an existing installation or a failed template registration still warns`() {
        assertNull(settings(mapOf("artisan-shipped.yml" to "installed")).read())
        assertNull(settings(emptyMap(), registered = false).read())
        val files = mutableMapOf<String, String>()
        val source = settings(files)
        assertNotNull(source.read())
        files["artisan-shipped.yml"] = "installed"
        assertNull(source.read())
    }

    @Test fun `existing settings take priority and deleting them before installation also warns`() {
        val files = mutableMapOf<String, String>()
        val source = settings(files)
        files["data/config.yml"] = "legacy"
        assertEquals("legacy", source.read())
        files["settings/config.yml"] = "edited"
        assertEquals("edited", source.read())
        files.clear()
        assertNull(source.read())
    }

    @Test fun `registers the manifest and upgrades existing settings before templates run`() {
        val legacy = File(root, "artisan_module").apply { mkdirs() }
        File(root, "editor").mkdirs()
        val type = ProjectContentApi::class.java
        val projects = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            assertEquals("registerModuleProject", method.name)
            assertEquals("auctions", args[0])
            assertEquals("auctions", args[1])
            val manifest = (args[2] as Map<*, *>)["artisan-module.yml"] as ByteArray
            assertEquals(ModuleFiles.MODULE_FILE, manifest.decodeToString())
            assertEquals(legacy, args[3])
            val migration = args[4] as ProjectMigration
            val previous = mapOf("data/config.yaml" to "my: settings")
            val edits = migration.migrate(previous).associateBy { it.path }
            assertEquals("my: settings", edits.getValue("settings/config.yaml").replacement?.decodeToString())
            assertNull(edits.getValue("data/config.yaml").replacement)
            assertTrue(migration.migrate(previous + ("settings/config.yaml" to "current")).isEmpty())
            "registered-auctions"
        } as ProjectContentApi
        assertEquals("registered-auctions", ModuleFiles.register(projects, root))
    }
}
