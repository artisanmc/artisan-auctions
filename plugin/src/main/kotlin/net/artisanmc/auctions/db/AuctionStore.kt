package net.artisanmc.auctions.db

import net.artisanmc.auctions.market.Claim
import net.artisanmc.auctions.market.ClaimKind
import net.artisanmc.auctions.market.Listing
import net.artisanmc.auctions.market.ListingStatus
import net.artisanmc.auctions.market.Payment
import net.artisanmc.auctions.market.PaymentState
import net.artisanmc.auctions.market.Sale
import java.math.BigDecimal
import java.sql.Connection
import java.util.UUID
import javax.sql.DataSource

/**
 * Auction transactions run on the database executor. Each state change of a listing is a
 * compare-and-swap on `status = 'active' AND row_version = ?`, so a listing is
 * sold, expired or cancelled exactly once, even with two servers on one database.
 * [prefix] is `api.database.tablePrefix(Schema.MODULE)`, such as `artisan_auctions_`.
 */
class AuctionStore(private val ds: DataSource, private val prefix: String) {

    private val mapper = AuctionRowMapper(prefix)

    fun insertListing(l: Listing) = tx { c -> mapper.insertListing(c, l) }

    fun activeListings(server: String): List<Listing> = read { c ->
        val rows = c.prepareStatement("SELECT * FROM ${prefix}listings WHERE server = ? AND status = 'active'").use { s ->
            s.setString(1, server)
            s.executeQuery().use { rs -> buildList { while (rs.next()) add(mapper.listingRow(rs)) } }
        }
        mapper.attachItems(c, rows)
    }

    fun listing(id: UUID): Listing? = read { c ->
        val row = c.prepareStatement("SELECT * FROM ${prefix}listings WHERE id = ?").use { s ->
            s.setString(1, id.toString())
            s.executeQuery().use { rs -> if (rs.next()) mapper.listingRow(rs) else null }
        } ?: return@read null
        mapper.attachItems(c, listOf(row)).single()
    }

    /**
     * Moves an active listing to [status] if nobody changed it since [expectedVersion],
     * and in the same transaction writes what that outcome owes: [claims], [sales],
     * and the settlement of [payment]. False (and nothing written) when the listing
     * was not active at that version anymore.
     */
    fun close(
        id: UUID, expectedVersion: Int, status: ListingStatus, now: Long,
        claims: List<Claim> = emptyList(), sales: List<Sale> = emptyList(), payment: UUID? = null,
        winner: UUID? = null,
        /** New state of the listing's `held` bids (`refunded`, `captured`), if any. */
        bids: String? = null,
    ): Boolean = tx { c ->
        val changed = c.prepareStatement(
            "UPDATE ${prefix}listings SET status = ?, closed_at = ?, row_version = row_version + 1" +
                (if (winner != null) ", current_bidder = ?" else "") +
                " WHERE id = ? AND status = 'active' AND row_version = ?",
        ).use { s ->
            var i = 0
            s.setString(++i, status.id); s.setLong(++i, now)
            if (winner != null) s.setString(++i, winner.toString())
            s.setString(++i, id.toString()); s.setInt(++i, expectedVersion)
            s.executeUpdate()
        }
        if (changed != 1) return@tx false
        mapper.insertClaims(c, claims)
        mapper.insertSales(c, sales)
        if (payment != null) setPaymentState(c, payment, PaymentState.SETTLED)
        if (bids != null) {
            c.prepareStatement("UPDATE ${prefix}bids SET state = ? WHERE listing_id = ? AND state = 'held'").use { s ->
                s.setString(1, bids); s.setString(2, id.toString()); s.executeUpdate()
            }
        }
        true
    }

    /**
     * Records a bid on an active auction still at [expectedVersion]: the listing
     * takes the new leader, end and bid count, the bid is held, the previous held
     * bid is released through [outbid] (its refund), and the bidder's [payment]
     * is settled. False (nothing written) when someone changed the listing first.
     */
    fun placeBid(
        id: UUID, expectedVersion: Int, bidId: UUID, bidder: UUID, currency: String, amount: BigDecimal,
        endsAt: Long, now: Long, outbid: Claim?, payment: UUID,
    ): Boolean = tx { c ->
        val changed = c.prepareStatement(
            "UPDATE ${prefix}listings SET current_bid = ?, current_bidder = ?, bid_count = bid_count + 1, ends_at = ?, " +
                "row_version = row_version + 1 WHERE id = ? AND status = 'active' AND row_version = ?",
        ).use { s ->
            s.setBigDecimal(1, amount); s.setString(2, bidder.toString()); s.setLong(3, endsAt)
            s.setString(4, id.toString()); s.setInt(5, expectedVersion)
            s.executeUpdate()
        }
        if (changed != 1) return@tx false
        c.prepareStatement("UPDATE ${prefix}bids SET state = 'refunded' WHERE listing_id = ? AND state = 'held'").use { s ->
            s.setString(1, id.toString()); s.executeUpdate()
        }
        c.prepareStatement(
            "INSERT INTO ${prefix}bids (id, listing_id, bidder_uuid, currency, amount, state, created_at) VALUES (?, ?, ?, ?, ?, 'held', ?)",
        ).use { s ->
            s.setString(1, bidId.toString()); s.setString(2, id.toString()); s.setString(3, bidder.toString())
            s.setString(4, currency); s.setBigDecimal(5, amount); s.setLong(6, now)
            s.executeUpdate()
        }
        if (outbid != null) mapper.insertClaims(c, listOf(outbid))
        setPaymentState(c, payment, PaymentState.SETTLED)
        true
    }

    /** Bids of a listing, newest first. */
    fun bids(listing: UUID): List<Triple<UUID, BigDecimal, String>> = read { c ->
        c.prepareStatement("SELECT bidder_uuid, amount, state FROM ${prefix}bids WHERE listing_id = ? ORDER BY created_at DESC").use { s ->
            s.setString(1, listing.toString())
            s.executeQuery().use { rs ->
                buildList { while (rs.next()) add(Triple(UUID.fromString(rs.getString(1)), rs.getBigDecimal(2), rs.getString(3))) }
            }
        }
    }

    // ── Imports ──────────────────────────────────────────────────────────────

    /** Source ids of [source] already imported. */
    fun importedIds(source: String): Set<String> = read { c ->
        c.prepareStatement("SELECT source_id FROM ${prefix}import_map WHERE source = ?").use { s ->
            s.setString(1, source)
            s.executeQuery().use { rs -> buildSet { while (rs.next()) add(rs.getString(1)) } }
        }
    }

    /**
     * Writes one imported record and its `{prefix}import_map` row in one transaction.
     * False when [sourceId] was already imported: replaying an import skips it.
     */
    fun importRecord(
        source: String, sourceId: String, target: UUID, now: Long,
        listing: Listing? = null, claims: List<Claim> = emptyList(), sales: List<Sale> = emptyList(),
        batch: String? = null,
    ): Boolean = tx { c ->
        val fresh = c.prepareStatement("SELECT 1 FROM ${prefix}import_map WHERE source = ? AND source_id = ?").use { s ->
            s.setString(1, source); s.setString(2, sourceId)
            s.executeQuery().use { rs -> !rs.next() }
        }
        if (!fresh) return@tx false
        // The primary key makes a concurrent replay fail here rather than write twice.
        c.prepareStatement("INSERT INTO ${prefix}import_map (source, source_id, target_id, imported_at, batch) VALUES (?, ?, ?, ?, ?)").use { s ->
            s.setString(1, source); s.setString(2, sourceId); s.setString(3, target.toString()); s.setLong(4, now); s.setString(5, batch)
            s.executeUpdate()
        }
        listing?.let { mapper.insertListing(c, it) }
        mapper.insertClaims(c, claims)
        mapper.insertSales(c, sales)
        true
    }

    /** The records [batch] imported: source id → target id. */
    fun importedInBatch(batch: String): List<Pair<String, UUID>> = read { c ->
        c.prepareStatement("SELECT source_id, target_id FROM ${prefix}import_map WHERE batch = ? ORDER BY source_id").use { s ->
            s.setString(1, batch)
            s.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString(1) to UUID.fromString(rs.getString(2))) } }
        }
    }

    enum class Undo { UNDONE, CHANGED, GONE }

    /**
     * Undoes one imported record if it is still as the import left it: its listing active at
     * version 0 (never bid on, bought or withdrawn), its claims not taken. Then the listing, its
     * items, its claims and its sales rows go, with its `import_map` row, in one transaction; the
     * same record can be imported again. [dryRun]: only tells.
     */
    fun undoImport(batch: String, sourceId: String, target: UUID, dryRun: Boolean): Undo = tx { c ->
        val id = target.toString()
        val mapped = c.prepareStatement("SELECT 1 FROM ${prefix}import_map WHERE batch = ? AND source_id = ? AND target_id = ?").use { s ->
            s.setString(1, batch); s.setString(2, sourceId); s.setString(3, id)
            s.executeQuery().use { it.next() }
        }
        if (!mapped) return@tx Undo.GONE
        val listing = c.prepareStatement("SELECT status, row_version FROM ${prefix}listings WHERE id = ?").use { s ->
            s.setString(1, id)
            s.executeQuery().use { rs -> if (rs.next()) rs.getString(1) to rs.getInt(2) else null }
        }
        if (listing != null && (listing.first != ListingStatus.ACTIVE.id || listing.second != 0)) return@tx Undo.CHANGED
        val taken = c.prepareStatement("SELECT COUNT(*) FROM ${prefix}claims WHERE listing_id = ? AND claimed_at IS NOT NULL").use { s ->
            s.setString(1, id)
            s.executeQuery().use { rs -> rs.next(); rs.getInt(1) }
        }
        if (taken > 0) return@tx Undo.CHANGED
        if (dryRun) return@tx Undo.UNDONE
        if (listing != null) {
            // The compare-and-swap of a purchase or a bid fails after this: nothing was sold.
            val gone = c.prepareStatement("DELETE FROM ${prefix}listings WHERE id = ? AND status = 'active' AND row_version = 0").use { s ->
                s.setString(1, id); s.executeUpdate()
            }
            if (gone != 1) { c.rollback(); return@tx Undo.CHANGED }
            c.prepareStatement("DELETE FROM ${prefix}listing_items WHERE listing_id = ?").use { s -> s.setString(1, id); s.executeUpdate() }
        }
        c.prepareStatement("DELETE FROM ${prefix}claims WHERE listing_id = ? AND claimed_at IS NULL").use { s ->
            s.setString(1, id); s.executeUpdate()
        }
        c.prepareStatement("SELECT COUNT(*) FROM ${prefix}claims WHERE listing_id = ?").use { s ->
            s.setString(1, id)
            s.executeQuery().use { rs -> rs.next(); if (rs.getInt(1) > 0) { c.rollback(); return@tx Undo.CHANGED } }
        }
        c.prepareStatement("DELETE FROM ${prefix}sales WHERE listing_id = ?").use { s -> s.setString(1, id); s.executeUpdate() }
        c.prepareStatement("DELETE FROM ${prefix}import_map WHERE batch = ? AND source_id = ?").use { s ->
            s.setString(1, batch); s.setString(2, sourceId); s.executeUpdate()
        }
        Undo.UNDONE
    }

    // ── Reindexing price keys ────────────────────────────────────────────────

    /** A page of this server's listings (any status) with their items, by id, after [afterId]. */
    fun listingsPage(server: String, afterId: String, limit: Int): List<Listing> = read { c ->
        val rows = c.prepareStatement("SELECT * FROM ${prefix}listings WHERE server = ? AND id > ? ORDER BY id LIMIT ?").use { s ->
            s.setString(1, server); s.setString(2, afterId); s.setInt(3, limit)
            s.executeQuery().use { rs -> buildList { while (rs.next()) add(mapper.listingRow(rs)) } }
        }
        mapper.attachItems(c, rows)
    }

    /** New keys of a listing's items and, when they all agree, of its sale rows. */
    fun updatePriceKeys(listing: UUID, keys: Map<Int, String>, saleKey: String?) = tx { c ->
        c.prepareStatement("UPDATE ${prefix}listing_items SET price_key = ? WHERE listing_id = ? AND slot_index = ?").use { s ->
            for ((slot, key) in keys) {
                s.setString(1, key); s.setString(2, listing.toString()); s.setInt(3, slot); s.addBatch()
            }
            s.executeBatch()
        }
        if (saleKey != null) {
            c.prepareStatement("UPDATE ${prefix}sales SET price_key = ? WHERE listing_id = ?").use { s ->
                s.setString(1, saleKey); s.setString(2, listing.toString()); s.executeUpdate()
            }
        }
    }

    // ── Claims ───────────────────────────────────────────────────────────────

    fun insertClaims(claims: List<Claim>) { if (claims.isNotEmpty()) tx { c -> mapper.insertClaims(c, claims) } }

    fun unclaimed(server: String, owner: UUID): List<Claim> = read { c ->
        c.prepareStatement(
            "SELECT * FROM ${prefix}claims WHERE server = ? AND owner_uuid = ? AND claimed_at IS NULL ORDER BY created_at",
        ).use { s ->
            s.setString(1, server); s.setString(2, owner.toString())
            s.executeQuery().use { rs -> buildList { while (rs.next()) add(mapper.claimRow(rs)) } }
        }
    }

    fun claim(id: UUID): Claim? = read { c ->
        c.prepareStatement("SELECT * FROM ${prefix}claims WHERE id = ? AND claimed_at IS NULL").use { s ->
            s.setString(1, id.toString())
            s.executeQuery().use { rs -> if (rs.next()) mapper.claimRow(rs) else null }
        }
    }

    /** True for the one caller that takes the claim. */
    fun markClaimed(id: UUID, now: Long): Boolean = tx { c ->
        c.prepareStatement("UPDATE ${prefix}claims SET claimed_at = ? WHERE id = ? AND claimed_at IS NULL").use { s ->
            s.setLong(1, now); s.setString(2, id.toString()); s.executeUpdate() == 1
        }
    }

    /** Puts back a claim whose delivery failed (full inventory, refused deposit). */
    fun reopenClaim(id: UUID) = tx { c ->
        c.prepareStatement("UPDATE ${prefix}claims SET claimed_at = NULL WHERE id = ?").use { s ->
            s.setString(1, id.toString()); s.executeUpdate()
        }
    }

    /** What waits in the claims boxes of [server]: item claims, and money per currency. */
    fun waitingClaims(server: String): Pair<Int, Map<String, BigDecimal>> = read { c ->
        c.prepareStatement(
            "SELECT claim_kind, currency, COUNT(*) AS n, SUM(amount) AS total FROM ${prefix}claims " +
                "WHERE server = ? AND claimed_at IS NULL GROUP BY claim_kind, currency",
        ).use { s ->
            s.setString(1, server)
            s.executeQuery().use { rs ->
                var items = 0
                val money = LinkedHashMap<String, BigDecimal>()
                while (rs.next()) {
                    when (ClaimKind.of(rs.getString("claim_kind"))) {
                        ClaimKind.ITEM -> items += rs.getInt("n")
                        ClaimKind.MONEY -> rs.getString("currency")?.let { money[it] = rs.getBigDecimal("total") ?: BigDecimal.ZERO }
                    }
                }
                items to money
            }
        }
    }

    /** Unclaimed claims created before [before]; [delete] removes them. */
    fun staleClaims(server: String, before: Long): List<Claim> = read { c ->
        c.prepareStatement("SELECT * FROM ${prefix}claims WHERE server = ? AND claimed_at IS NULL AND created_at < ?").use { s ->
            s.setString(1, server); s.setLong(2, before)
            s.executeQuery().use { rs -> buildList { while (rs.next()) add(mapper.claimRow(rs)) } }
        }
    }

    fun deleteClaim(id: UUID) = tx { c ->
        c.prepareStatement("DELETE FROM ${prefix}claims WHERE id = ? AND claimed_at IS NULL").use { s ->
            s.setString(1, id.toString()); s.executeUpdate()
        }
    }

    // ── Payments journal ─────────────────────────────────────────────────────

    fun insertPayment(p: Payment) = tx { c -> mapper.insertPayment(c, p) }

    /** The charge never happened (refused by the economy): forget the intent. */
    fun deletePayment(id: UUID) = tx { c ->
        c.prepareStatement("DELETE FROM ${prefix}payments WHERE id = ? AND state = 'pending'").use { s ->
            s.setString(1, id.toString()); s.executeUpdate()
        }
    }

    /** Settles a pending payment as a refund: the money goes to the claims box. False when no longer pending. */
    fun refundPayment(id: UUID, refund: Claim): Boolean = tx { c ->
        if (!setPaymentState(c, id, PaymentState.REFUNDED)) return@tx false
        mapper.insertClaims(c, listOf(refund))
        true
    }

    fun pendingPayments(server: String): List<Payment> = read { c ->
        c.prepareStatement("SELECT * FROM ${prefix}payments WHERE server = ? AND state = 'pending'").use { s ->
            s.setString(1, server)
            s.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) add(mapper.paymentRow(rs))
                }
            }
        }
    }

    // ── Sales history ────────────────────────────────────────────────────────

    fun insertSales(sales: List<Sale>) { if (sales.isNotEmpty()) tx { c -> mapper.insertSales(c, sales) } }

    /** Seller and unit price of the latest sales of a key, newest first. */
    fun recentSales(priceKey: String, currency: String, since: Long, limit: Int, types: Set<String>): List<Pair<UUID, BigDecimal>> =
        read { c ->
            c.prepareStatement(
                "SELECT seller_uuid, unit_price, listing_type FROM ${prefix}sales WHERE price_key = ? AND currency = ? AND sold_at >= ? " +
                    "ORDER BY sold_at DESC",
            ).use { s ->
                s.setString(1, priceKey); s.setString(2, currency); s.setLong(3, since)
                s.maxRows = limit * 2
                s.executeQuery().use { rs ->
                    buildList {
                        while (rs.next() && size < limit) {
                            if (rs.getString("listing_type") in types) {
                                add(UUID.fromString(rs.getString("seller_uuid")) to rs.getBigDecimal("unit_price"))
                            }
                        }
                    }
                }
            }
        }

    private fun setPaymentState(c: Connection, id: UUID, state: PaymentState): Boolean =
        c.prepareStatement("UPDATE ${prefix}payments SET state = ? WHERE id = ? AND state = 'pending'").use { s ->
            s.setString(1, state.id); s.setString(2, id.toString()); s.executeUpdate() == 1
        }

    // ── Transactions ─────────────────────────────────────────────────────────

    internal fun <T> tx(block: (Connection) -> T): T = ds.connection.use { c ->
        val auto = c.autoCommit
        c.autoCommit = false
        try {
            block(c).also { c.commit() }
        } catch (e: Throwable) {
            runCatching { c.rollback() }
            throw e
        } finally {
            runCatching { c.autoCommit = auto }
        }
    }

    internal fun <T> read(block: (Connection) -> T): T = ds.connection.use(block)
}
