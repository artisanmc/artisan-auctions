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
import java.util.logging.Level
import java.util.logging.Logger

/**
 * The add-on as Artisan sees it. Everything the editor shows (model, screen,
 * data sources, commands, the folder's files) is declared in [onEnable]: Artisan attributes what is
 * declared there to this module.
 */
class AuctionsModule(
    private val config: ConfigStore,
    private val currencies: Currencies,
    private val logger: Logger,
    private val ahCommand: () -> PlayerCommandDeclaration,
    private val house: (ArtisanAPI) -> AuctionHouse,
) : ArtisanModule {
    override fun getId(): String = ID
    override fun getSchemaVersion(): String = "auctions/v1"

    private var api: ArtisanAPI? = null

    override fun onEnable(api: ArtisanAPI) {
        this.api = api
        registerFiles(api)
        api.models.declare(ConfigModel.declaration())
        // The screen names the model (API 1.27.0): the folder needs no `models/config.yml`.
        api.screens.declare(SETTINGS_SCREEN, "Settings", SettingsFiles.table(CONFIG_ID), FOLDER, null, ConfigModel.ID)
        api.dataSources.register(SettingsSource.declaration { config.current })
        loadConfig(api)
        ModuleBindings.declare(api, house(api))
        // Declared here, so owned by the module: Artisan then knows `commands/ah.yml` of the
        // folder is this command's file and registers `/ah` from it alone. Declared outside a
        // module, the command had no owner and was registered a second time, refused as taken.
        api.playerCommands.register(ahCommand())
    }

    /** After each sync from the editor and `/artisan reload`. */
    override fun onReload() {
        api?.let(::loadConfig)
    }

    override fun onDisable() {
        api = null
    }

    /**
     * Artisan writes the missing ones off the game thread, after this start has read the config:
     * a first start runs on the defaults, which are what the shipped `settings/config.yml` holds.
     */
    private fun registerFiles(api: ArtisanAPI) {
        try {
            api.templates.register(ModuleFiles.template(javaClass.classLoader))
        } catch (e: RuntimeException) {
            logger.log(Level.WARNING, "[Auctions] the house's menus, dialogs and texts are not available", e)
        }
    }

    private fun loadConfig(api: ArtisanAPI) {
        // settings/, else data/ when the start could not move the file there.
        val yaml = api.project.read(FOLDER, CONFIG_PATH) ?: api.project.read(FOLDER, FORMER_CONFIG_PATH)
        if (!config.reload(yaml)) return
        val unknown = config.current.currencies.allowed.filterNot(currencies::has)
        if (unknown.isNotEmpty()) {
            logger.warning("[Auctions] currencies.allowed names currencies no plugin provides: " +
                "${unknown.joinToString()} (known: ${currencies.ids().sorted().joinToString().ifEmpty { "none" }})")
        }
    }

    companion object {
        const val ID = "auctions"
        /** The module's folder, `plugins/Artisan/modules/installed/auctions/`: the id Artisan's API reads its files by. */
        const val FOLDER = "auctions"
        /** Where the files lived before Artisan 2.8 gave modules their folder: moved from there once. */
        const val LEGACY_DIR = "editor"
        /** The settings' id: `settings/config.yml`, where Artisan keeps a module's settings (API 1.20.0). */
        const val CONFIG_ID = "config"
        const val CONFIG_PATH = "settings/$CONFIG_ID.yml"
        /** Their place before `settings/`, moved once at start ([AuctionsPlugin]). */
        const val FORMER_CONFIG_PATH = "data/$CONFIG_ID.yml"
        const val SETTINGS_SCREEN = "auctions:settings"
    }
}
