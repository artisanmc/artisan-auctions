package net.artisanmc.auctions.paper

import net.artisanmc.auctions.config.AuctionsConfig
import net.artisanmc.auctions.config.formatDuration
import net.artisanmc.auctions.db.AuctionStore
import net.artisanmc.auctions.market.ClaimDelivery
import net.artisanmc.auctions.market.ClaimKind
import net.artisanmc.auctions.market.ListingCache
import net.artisanmc.auctions.market.Threads
import net.artisanmc.auctions.median.MedianCache
import net.artisanmc.auctions.median.PriceKeys
import java.util.logging.Level
import java.util.logging.Logger

internal class AuctionMaintenance(
    private val server: String,
    private val store: AuctionStore,
    private val threads: Threads,
    private val cache: ListingCache,
    private val medians: MedianCache,
    private val delivery: ClaimDelivery,
    private val config: () -> AuctionsConfig,
    private val logger: Logger,
) {
    /**
     * Recomputes every price key from the stored items, after a change of the
     * median settings. Runs in the background; [report] gets progress lines.
     */
    fun reindex(report: (String) -> Unit) {
        val median = config().median
        threads.async {
            var after = ""
            var listings = 0
            var changed = 0
            var unreadable = 0
            while (true) {
                val page = runCatching { store.listingsPage(server, after, 200) }.getOrElse {
                    logger.log(Level.WARNING, "[Auctions] reindex stopped", it)
                    threads.main { report("Reindex stopped: ${it.message}") }
                    return@async
                }
                if (page.isEmpty()) break
                for (l in page) {
                    val keys = l.items.associate { item ->
                        val stack = PaperItems.decodeOrNull(item.blob)
                        if (stack == null) unreadable++
                        item.slot to (stack?.let { PriceKeys.of(PaperFacts.of(it), median) } ?: item.priceKey)
                    }
                    if (keys.any { (slot, key) -> l.items.first { it.slot == slot }.priceKey != key }) {
                        runCatching { store.updatePriceKeys(l.id, keys, keys.values.distinct().singleOrNull()) }
                            .onFailure { e -> logger.log(Level.WARNING, "[Auctions] reindex of ${l.id} failed", e) }
                            .onSuccess { changed++ }
                    }
                }
                listings += page.size
                after = page.last().id.toString()
            }
            val active = runCatching { store.activeListings(server) }.getOrNull()
            threads.main {
                active?.let(cache::replaceAll)
                medians.clear()
                report("Reindexed $listings listing(s): $changed changed, $unreadable unreadable item(s) kept their key")
            }
        }
    }

    /** Items unclaimed past the retention are logged, then dropped; money is paid out. */
    fun purgeStaleClaims() {
        val cutoff = System.currentTimeMillis() - config().claims.retention.toMillis()
        threads.async {
            val stale = runCatching { store.staleClaims(server, cutoff) }.getOrElse {
                logger.log(Level.WARNING, "[Auctions] stale claims could not be read", it); return@async
            }
            if (stale.isEmpty()) return@async
            val (money, items) = stale.partition { it.kind == ClaimKind.MONEY }
            for (c in items) {
                logger.warning("[Auctions] unclaimed item of ${c.owner} purged after ${formatDuration(config().claims.retention)}: ${c.itemBlob}")
                runCatching { store.deleteClaim(c.id) }
            }
            if (money.isNotEmpty()) threads.main { delivery.deliver(money, items = false) }
        }
    }
}
