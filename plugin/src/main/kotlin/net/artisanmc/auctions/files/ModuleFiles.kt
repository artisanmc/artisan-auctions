package net.artisanmc.auctions.files

import net.artisanmc.auctions.AuctionsModule
import net.artisanmc.modules.api.project.ProjectContentApi
import net.artisanmc.modules.api.project.ProjectEdit
import net.artisanmc.modules.api.project.SettingsFiles
import net.artisanmc.modules.api.template.TemplateDeclaration
import java.io.File

/** The project manifest is seeded once. Versioned system templates keep admin edits on upgrade. */
object ModuleFiles {
    const val ROOT = "module"
    const val TEMPLATE = "auctions_files"
    /** Raise it whenever a file of [PATHS] changes: untouched copies follow, edited ones merge. */
    const val VERSION = 10
    private const val SETTINGS = "settings/config.yml"

    val PATHS = listOf(
        SETTINGS,
        "dialogs/ah_bid.yml",
        "dialogs/ah_confirm_buy.yml",
        "dialogs/ah_price_warning.yml",
        "dialogs/ah_search.yml",
        "dialogs/ah_sell_auction.yml",
        "dialogs/ah_sell_fixed.yml",
        "dialogs/ah_sell_type.yml",
        "lang/de.yml",
        "lang/en.yml",
        "lang/es.yml",
        "lang/fr.yml",
        "lang/pl.yml",
        "lang/pt.yml",
        "lang/ru.yml",
        "lang/zh.yml",
        "menus/ah_claims.yml",
        "menus/ah_lot.yml",
        "menus/ah_main.yml",
        "menus/ah_mine.yml",
    )

    fun template(loader: ClassLoader): TemplateDeclaration =
        TemplateDeclaration.fromResources(loader, ROOT, TEMPLATE, VERSION, PATHS)
            .title("Auction house")
            .system()
            .build()

    class Settings(private val projects: ProjectContentApi, private val project: String, template: TemplateDeclaration?) {
        // Reload can precede the first template installation. Once installed, a missing file is a deletion.
        private var pending = template?.getFile(SETTINGS)?.decodeToString()

        fun read(): String? {
            if (pending != null && projects.read(project, "artisan-shipped.yml") != null) pending = null
            val current = SettingsFiles.read(projects, project, AuctionsModule.CONFIG_ID)
            if (current != null) pending = null
            return current ?: pending
        }
    }

    const val MODULE_FILE = """schema: module/v1
source_lang: en
lore_max_width: 240
"""

    private val shippedManifests = setOf(
        "schema: module/v1\ndefault_lang: en\nlanguages:\n  - en\n  - fr\nlore_max_width: 240\n",
        "schema: module/v1\ndefault_lang: en\nlanguages:\n  - en\n  - fr\n  - de\n  - es\nlore_max_width: 240\n",
    )

    internal fun migrate(files: Map<String, String>): List<ProjectEdit> {
        val changes = SettingsFiles.migrate(files, AuctionsModule.CONFIG_ID)
        val manifest = files["artisan-module.yml"]
        if (manifest !in shippedManifests) return changes
        return changes + ProjectEdit.text("artisan-module.yml", manifest, MODULE_FILE)
    }

    fun register(projects: ProjectContentApi, pluginDir: File): String {
        val legacy = pluginDir.resolve("artisan_module").takeIf { it.isDirectory }
            ?: pluginDir.resolve("editor").takeIf { it.isDirectory }
        val defaults = mapOf("artisan-module.yml" to MODULE_FILE.toByteArray())
        return projects.registerModuleProject(AuctionsModule.ID, AuctionsModule.ID, defaults, legacy, ::migrate)
    }
}
