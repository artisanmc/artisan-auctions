package net.artisanmc.auctions.files

import net.artisanmc.modules.api.template.TemplateDeclaration
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The files the add-on ships for its folder `plugins/Artisan/modules/installed/auctions/`: menus, dialogs,
 * texts and settings, a system template Artisan keeps there (`TemplateDeclaration.system()`). A
 * missing file is written again, an untouched one follows each new version, an edited one stays
 * the admin's until Reset in the editor, and a file already on disk before (written by an
 * earlier version) counts as edited. Artisan writes them under `.yml`, whatever [ROOT] names them.
 *
 * Artisan writes `.artisan/` and the command files into the folder before the add-on starts: a
 * folder is never empty on a first start, which is why "write the defaults into an empty folder"
 * left Artisan 2 servers with `/ah` alone.
 */
object ModuleFiles {
    const val ROOT = "module"
    const val TEMPLATE = "auctions_files"
    /** Raise it whenever a file of [PATHS] changes: untouched copies follow, edited ones merge. */
    const val VERSION = 7

    val PATHS = listOf(
        "settings/config.yml",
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
        "menus/ah_claims.yml",
        "menus/ah_lot.yml",
        "menus/ah_main.yml",
        "menus/ah_mine.yml",
        "variants.yml",
        "variants/bedrock/menus/ah_main.yml",
    )

    fun template(loader: ClassLoader): TemplateDeclaration =
        TemplateDeclaration.fromResources(loader, ROOT, TEMPLATE, VERSION, PATHS)
            .title("Auction house")
            .system()
            .build()

    /** The module file under each name Artisan reads, the first one it looks for first. */
    private val MODULE_FILE_NAMES = listOf("artisan-module.yml", "manifest.yml", "manifest.yaml")

    const val MODULE_FILE = """schema: module/v1
default_lang: en
languages:
  - en
  - fr
  - es
  - pt
  - de
  - ru
  - pl
lore_max_width: 240
"""

    /**
     * The folder's languages and lore width (`artisan-module.yml`), which a template never
     * ships: written when the folder has no module file under any name. True when written.
     */
    fun writeModuleFile(dir: File): Boolean {
        if (MODULE_FILE_NAMES.any { File(dir, it).exists() }) return false
        dir.mkdirs()
        val target = File(dir, MODULE_FILE_NAMES.first())
        val tmp = File(dir, ".${target.name}.tmp")
        tmp.writeText(MODULE_FILE, Charsets.UTF_8)
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        return true
    }
}
