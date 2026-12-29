package net.artisanmc.auctions

import net.artisanmc.auctions.config.ConfigStore
import net.artisanmc.auctions.db.AuctionStore
import net.artisanmc.auctions.paper.AdminCommands
import net.artisanmc.auctions.paper.AhCommand
import net.artisanmc.auctions.paper.AuctionHouse
import net.artisanmc.auctions.paper.Currencies
import net.artisanmc.auctions.paper.Imports
import net.artisanmc.modules.api.ArtisanAPI
import net.artisanmc.modules.api.ModuleRegistry
import net.artisanmc.modules.api.command.CommandRegistry
import net.artisanmc.modules.api.datasource.DataSourceRegistry
import net.artisanmc.modules.api.event.ModuleEventBus
import net.artisanmc.modules.api.project.ProjectContentApi
import net.artisanmc.modules.api.schemas.SchemaRegistry
import net.artisanmc.modules.api.stats.StatEvent
import net.artisanmc.modules.api.stats.StatsApi
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.ServicesManager
import org.bukkit.plugin.java.JavaPlugin
import org.mockito.Mockito.*
import java.io.File
import java.util.logging.Logger
import javax.sql.DataSource
import kotlin.test.*

class AuctionsModuleTest {
    @Test fun `the installed project exposes its menus, settings, statistics and import sources together`() {
        val plugin = mock(Plugin::class.java)
        val logger = mock(Logger::class.java)
        `when`(plugin.logger).thenReturn(logger)
        `when`(plugin.dataFolder).thenReturn(File("plugins/ArtisanAuctions"))
        `when`(plugin.isEnabled).thenReturn(true)
        val modules = ModuleRegistry()
        val stats = mock(StatsApi::class.java)
        val api = ArtisanAPI.builder(
            mock(JavaPlugin::class.java), DataSourceRegistry(), CommandRegistry(), ModuleEventBus(), SchemaRegistry(), modules,
            "2.0.0", mock(ProjectContentApi::class.java),
        ).stats(stats).build()
        modules.bind(api) {}
        val config = ConfigStore(logger)
        val currencies = Currencies(mock(ServicesManager::class.java))
        val store = AuctionStore(mock(DataSource::class.java), "auctions_")
        val house = AuctionHouse(plugin, api, "market", "server", store, currencies) { config.current }
        val imports = Imports(plugin, house, currencies)
        val admin = AdminCommands(house, imports)
        val module = AuctionsModule(config, currencies, logger, house, imports) { AhCommand.declaration(house, admin) }

        try {
            modules.register(module)
            val command = assertNotNull(api.playerCommands.find("auctions:ah"))
            assertEquals("auctions", api.playerCommands.ownerOf(command.id))
            assertEquals(listOf("auctionhouse", "hdv"), command.aliases)
            assertEquals("market:ah_main", command.opensMenu)
            assertEquals("market:ah_mine", command.children.single { it.name == "mine" }.opensMenu)
            assertEquals("market:ah_claims", command.children.single { it.name == "claim" }.opensMenu)
            assertEquals(setOf("en", "fr", "es", "de", "pt", "pl", "ru", "zh"), command.description.keys)
            val settings = api.screens.declared().single()
            assertEquals("market", settings.projectId)
            assertEquals("settings/config", settings.table)
            assertEquals("auctions:config", settings.model)
            assertNotNull(api.editorBundles.find("auctions"))
            verify(stats, times(6)).declare(any(StatEvent::class.java))
            verify(stats).declareQuery(eq("auctions:market"), anyInt(), any())
            assertNotNull(house.statSink)
            assertEquals(
                setOf("auctions:auctionhouse", "auctions:zauctionhouse", "auctions:zauctionhouse-v3", "auctions:json"),
                api.imports.registered().map { it.id() }.toSet(),
            )
            assertTrue(assertNotNull(api.imports.find("auctions:json")).readsFile())
            assertTrue(modules.unregister("auctions"))
            assertTrue(api.imports.registered().isEmpty())
            assertNull(api.playerCommands.find("auctions:ah"))
            assertNull(api.editorBundles.find("auctions"))
            assertNull(house.statSink)
        } finally {
            house.stop()
        }
    }
}
