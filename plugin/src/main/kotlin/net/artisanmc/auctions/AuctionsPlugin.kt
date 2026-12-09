package net.artisanmc.auctions

import net.artisanmc.auctions.api.AuctionsService
import net.artisanmc.auctions.config.ConfigStore
import net.artisanmc.auctions.db.AuctionStore
import net.artisanmc.auctions.db.Migrations
import net.artisanmc.auctions.db.Schema
import net.artisanmc.auctions.paper.AdminCommands
import net.artisanmc.auctions.paper.AhCommand
import net.artisanmc.auctions.paper.AuctionHouse
import net.artisanmc.auctions.paper.Currencies
import net.artisanmc.auctions.paper.Imports
import net.artisanmc.auctions.paper.PlayerListener
import net.artisanmc.auctions.files.ModuleFiles
import net.artisanmc.modules.api.ArtisanAPI
import net.artisanmc.modules.api.project.SettingsFiles
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.util.UUID
import javax.sql.DataSource

class AuctionsPlugin : JavaPlugin() {

    lateinit var serverId: String
        private set
    lateinit var dataSource: DataSource
        private set
    /** `artisan_auctions_` by default: Artisan's `database.table-prefix` + `auctions_`. */
    lateinit var tablePrefix: String
        private set
    private val configStore by lazy { ConfigStore(logger) }
    private var house: AuctionHouse? = null

    override fun onEnable() {
        val api = server.servicesManager.getRegistration(ArtisanAPI::class.java)?.provider
        if (api == null || !api.isCompatibleWith(MIN_CORE_API)) {
            logger.severe("ArtisanAuctions needs Artisan with the API $MIN_CORE_API or newer (found: ${api?.apiVersion ?: "no Artisan"})")
            server.pluginManager.disablePlugin(this)
            return
        }
        serverId = loadServerId()

        try {
            dataSource = api.database.dataSource(this)
            tablePrefix = api.database.tablePrefix(Schema.MODULE)
            Migrations(dataSource, logger, tablePrefix).run()
        } catch (e: Exception) {
            logger.severe("Database unavailable, ArtisanAuctions is disabled: ${e.message}")
            server.pluginManager.disablePlugin(this)
            return
        }

        // plugins/Artisan/modules/auctions/: menus, dialogs, texts and settings, edited in the editor.
        // Claimed before the module registers its files there (AuctionsModule.onEnable).
        val legacy = File(dataFolder, AuctionsModule.LEGACY_DIR).takeIf { it.isDirectory }
        val folder = api.projectRoots.moduleFolder(AuctionsModule.FOLDER, AuctionsModule.ID, legacy)
        // The settings live in settings/ (API 1.20.0, ADR module-settings-folder): data/config.yaml
        // of an earlier version moves there before the module registers its files, which then
        // keep the admin's values instead of shipping a fresh copy beside them.
        try {
            if (SettingsFiles.migrate(folder, AuctionsModule.CONFIG_ID)) {
                logger.info("data/config.yaml moved to ${AuctionsModule.CONFIG_PATH}, where Artisan now keeps a module's settings")
            }
        } catch (e: java.io.IOException) {
            logger.log(java.util.logging.Level.WARNING, "Could not move data/config.yaml to settings/: it is still read from data/", e)
        }
        if (ModuleFiles.writeModuleFile(folder)) {
            api.project.reload()
            logger.info("Module file written to ${folder.path}")
        }

        val currencies = Currencies(server.servicesManager)
        val house = AuctionHouse(this, api, serverId, AuctionStore(dataSource, tablePrefix), currencies) { configStore.current }
        this.house = house
        val admin = AdminCommands(house, Imports(this, house, currencies))
        api.modules.register(AuctionsModule(configStore, currencies, logger, { AhCommand.declaration(house, admin) }) { house })
        server.servicesManager.register(AuctionsService::class.java, AuctionsServiceImpl(configStore, house), this, ServicePriority.Normal)

        server.pluginManager.registerEvents(PlayerListener(house), this)
        house.start()
        server.scheduler.runTaskTimer(this, Runnable { house.tick() }, EXPIRY_TICKS, EXPIRY_TICKS)
        server.scheduler.runTaskTimer(this, Runnable { house.purgeStaleClaims() }, PURGE_TICKS, PURGE_TICKS)
    }

    override fun onDisable() {
        server.scheduler.cancelTasks(this)
        house?.stop()
        house = null
        server.servicesManager.unregisterAll(this)
    }

    /**
     * Rows are tagged with this id so two servers sharing the suite's database
     * keep separate houses. Generated once, kept in `config.yml`.
     */
    private fun loadServerId(): String {
        saveDefaultConfig()
        val current = config.getString("server-id").orEmpty().trim()
        if (current.isNotEmpty()) return current
        val generated = "srv-" + UUID.randomUUID().toString().take(8)
        config.set("server-id", generated)
        saveConfig()
        return generated
    }

    companion object {
        /**
         * Artisan's API restarted at 1.0.0 (2026-11-02), which holds everything this plugin uses:
         * `project.read` of either YAML extension, system templates, the table prefix, module
         * folders and player commands (2.7.0 to 2.15.0 before the renumbering). A core 1.x refuses
         * a minimum of 2.x, so the old value no longer loaded. 1.20.0: `SettingsFiles`, the settings in
         * `settings/config.yaml`, which an older editor cannot open in their screen. 1.27.0: the
         * Settings screen names its model (`auctions:config`), no `models/config.yaml` shipped.
         */
        const val MIN_CORE_API = "1.27.0"
        /** Ends due listings every 5 s. */
        const val EXPIRY_TICKS = 100L
        /** Purges claims past their retention every hour. */
        const val PURGE_TICKS = 72_000L
    }
}
