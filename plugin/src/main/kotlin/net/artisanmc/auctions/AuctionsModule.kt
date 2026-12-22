package net.artisanmc.auctions

import net.artisanmc.auctions.config.ConfigModel
import net.artisanmc.auctions.config.ConfigStore
import net.artisanmc.auctions.files.ModuleFiles
import net.artisanmc.auctions.paper.AuctionHouse
import net.artisanmc.auctions.paper.Currencies
import net.artisanmc.auctions.paper.ModuleBindings
import net.artisanmc.auctions.sources.SettingsSource
import net.artisanmc.modules.api.ArtisanAPI
import net.artisanmc.modules.api.ArtisanModule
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
    private val ahCommand: () -> PlayerCommandDeclaration,
) : ArtisanModule {
    override fun getId(): String = ID
    override fun getSchemaVersion(): String = "auctions/v1"
    override fun getCommandTemplateVersion(): Int = 3

    private var settings: ModuleFiles.Settings? = null

    override fun onEnable(api: ArtisanAPI) {
        val source = ModuleFiles.Settings(api.project, house.project, registerFiles(api))
        settings = source
        api.models.declare(ConfigModel.declaration())
        api.screens.declare(SETTINGS_SCREEN, "Settings", SettingsFiles.table(CONFIG_ID), house.project, null, ConfigModel.ID)
        api.dataSources.register(SettingsSource.declaration { config.current })
        loadConfig(source)
        ModuleBindings.declare(api, house)
        // Register with this module so Artisan associates commands/ah.yml with /ah.
        api.playerCommands.register(ahCommand())
    }

    /** After each sync from the editor and `/artisan reload`. */
    override fun onReload() {
        settings?.let(::loadConfig)
    }

    override fun onDisable() {
        settings = null
    }

    private fun registerFiles(api: ArtisanAPI): TemplateDeclaration? {
        return try {
            ModuleFiles.template(javaClass.classLoader).also(api.templates::register)
        } catch (e: RuntimeException) {
            logger.log(Level.WARNING, "[Auctions] the house's menus, dialogs and texts are not available", e)
            null
        }
    }

    private fun loadConfig(source: ModuleFiles.Settings) {
        if (!config.reload(source.read())) return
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
    }
}
