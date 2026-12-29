package net.artisanmc.auctions

import net.artisanmc.auctions.config.ConfigModel
import net.artisanmc.auctions.config.ConfigStore
import net.artisanmc.auctions.files.ModuleFiles
import net.artisanmc.auctions.paper.ArtisanImports
import net.artisanmc.auctions.paper.ArtisanStats
import net.artisanmc.auctions.paper.AuctionHouse
import net.artisanmc.auctions.paper.Currencies
import net.artisanmc.auctions.paper.Imports
import net.artisanmc.auctions.paper.ModuleBindings
import net.artisanmc.auctions.sources.SettingsSource
import net.artisanmc.modules.api.ArtisanAPI
import net.artisanmc.modules.api.ArtisanModule
import net.artisanmc.modules.api.editor.EditorBundleDeclaration
import net.artisanmc.modules.api.playercommand.PlayerCommandDeclaration
import net.artisanmc.modules.api.project.SettingsFiles
import net.artisanmc.modules.api.template.TemplateDeclaration
import java.util.logging.Level
import java.util.logging.Logger

/**
 * The add-on as Artisan sees it. Everything the editor shows (model, screen,
 * data sources, commands, the project files) is declared in [onEnable]: Artisan attributes what is
 * declared there to this module.
 */
class AuctionsModule(
    private val config: ConfigStore,
    private val currencies: Currencies,
    private val logger: Logger,
    private val house: AuctionHouse,
    private val imports: Imports,
    private val ahCommand: () -> PlayerCommandDeclaration,
) : ArtisanModule {
    override fun getId(): String = ID
    override fun getSchemaVersion(): String = "auctions/v1"
    override fun getCommandTemplateVersion(): Int = 4

    private var settings: ModuleFiles.Settings? = null
    @Volatile private var started = false

    override fun onEnable(api: ArtisanAPI) {
        val source = ModuleFiles.Settings(api.project, house.project, registerFiles(api))
        settings = source
        api.models.declare(ConfigModel.declaration())
        api.screens.declare(SETTINGS_SCREEN, "Settings", SettingsFiles.table(CONFIG_ID), house.project, null, ConfigModel.ID)
        api.dataSources.register(SettingsSource.declaration { config.current })
        loadConfig(source)
        ModuleBindings.declare(api, house)
        statistics(api)
        // A plugin enabled later in this tick may still register its currency.
        house.threads.main {
            started = true
            warnUnknownCurrencies()
        }
        api.playerCommands.register(ahCommand())
        ArtisanImports.register(api, imports)
    }

    /** After each sync from the editor and `/artisan reload`. */
    override fun onReload() {
        settings?.let(::loadConfig)
    }

    override fun onDisable() {
        settings = null
        house.statSink = null
        started = false
    }

    private fun registerFiles(api: ArtisanAPI): TemplateDeclaration? {
        return try {
            ModuleFiles.template(javaClass.classLoader).also(api.templates::register)
        } catch (e: RuntimeException) {
            logger.log(Level.WARNING, "[Auctions] the house's menus, dialogs and texts are not available", e)
            null
        }
    }

    private fun statistics(api: ArtisanAPI) {
        house.statSink = ArtisanStats.install(api, house, logger) ?: return
        try {
            api.editorBundles.register(EditorBundleDeclaration.fromResource(javaClass.classLoader, EDITOR_BUNDLE, EDITOR_SDK))
        } catch (e: RuntimeException) {
            logger.log(Level.WARNING, "[Auctions] the editor's Auctions tab is not available", e)
        }
    }

    private fun loadConfig(source: ModuleFiles.Settings) {
        if (config.reload(source.read()) && started) warnUnknownCurrencies()
    }

    private fun warnUnknownCurrencies() {
        val unknown = config.current.currencies.allowed.filterNot(currencies::has)
        if (unknown.isNotEmpty()) {
            logger.warning("[Auctions] currencies.allowed names currencies no plugin provides: " +
                "${unknown.joinToString()} (known: ${currencies.ids().sorted().joinToString().ifEmpty { "none" }})")
        }
    }

    companion object {
        const val ID = "auctions"
        const val CONFIG_ID = "config"
        const val SETTINGS_SCREEN = "auctions:settings"
        /** The editor's Auctions tab, built by `editor/` (`npm run build`). */
        const val EDITOR_BUNDLE = "artisan-editor/ui.js"
        /** The editor SDK `editor/` builds against (the version `npm run build` prints). */
        const val EDITOR_SDK = "1.23.0"
    }
}
