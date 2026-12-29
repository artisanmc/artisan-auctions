package net.artisanmc.auctions.db

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import net.artisanmc.auctions.api.ListingType
import net.artisanmc.auctions.market.Claim
import net.artisanmc.auctions.market.ClaimKind
import net.artisanmc.auctions.market.ClaimReason
import net.artisanmc.auctions.market.Listing
import net.artisanmc.auctions.market.ListingItem
import net.artisanmc.auctions.market.ListingStatus
import net.artisanmc.auctions.market.Payment
import net.artisanmc.auctions.market.PaymentState
import net.artisanmc.auctions.market.Sale
import java.math.BigDecimal
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types
import java.util.UUID

internal class AuctionRowMapper(private val prefix: String) {
    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, Any?>>() {}.type

    fun insertListing(c: Connection, l: Listing) {
        c.prepareStatement(
            "INSERT INTO ${prefix}listings (id, server, listing_type, status, seller_uuid, seller_name, currency, price, " +
                "start_price, current_bid, current_bidder, bid_count, created_at, ends_at, row_version) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).use { s ->
            s.setString(1, l.id.toString()); s.setString(2, l.server); s.setString(3, l.type.id())
            s.setString(4, l.status.id); s.setString(5, l.sellerUuid.toString()); s.setString(6, l.sellerName)
            s.setString(7, l.currency); s.setAmount(8, l.price); s.setAmount(9, l.startPrice)
            s.setAmount(10, l.currentBid); s.setString(11, l.currentBidder?.toString()); s.setInt(12, l.bidCount)
            s.setLong(13, l.createdAt); s.setLong(14, l.endsAt); s.setInt(15, l.rowVersion)
            s.executeUpdate()
        }
        c.prepareStatement(
            "INSERT INTO ${prefix}listing_items (listing_id, slot_index, item_blob, item_display, price_key, quantity) VALUES (?, ?, ?, ?, ?, ?)",
        ).use { s ->
            for (item in l.items) {
                s.setString(1, l.id.toString()); s.setInt(2, item.slot); s.setString(3, item.blob)
                s.setString(4, gson.toJson(item.display)); s.setString(5, item.priceKey); s.setInt(6, item.quantity)
                s.addBatch()
            }
            s.executeBatch()
        }
    }

    fun listingRow(rs: ResultSet) = Listing(
        id = UUID.fromString(rs.getString("id")),
        server = rs.getString("server"),
        type = ListingType.valueOf(rs.getString("listing_type").uppercase()),
        status = ListingStatus.of(rs.getString("status")),
        sellerUuid = UUID.fromString(rs.getString("seller_uuid")),
        sellerName = rs.getString("seller_name"),
        currency = rs.getString("currency"),
        price = rs.getBigDecimal("price"),
        startPrice = rs.getBigDecimal("start_price"),
        currentBid = rs.getBigDecimal("current_bid"),
        currentBidder = rs.getString("current_bidder")?.let(UUID::fromString),
        bidCount = rs.getInt("bid_count"),
        createdAt = rs.getLong("created_at"),
        endsAt = rs.getLong("ends_at"),
        rowVersion = rs.getInt("row_version"),
        items = emptyList(),
    )

    fun attachItems(c: Connection, listings: List<Listing>): List<Listing> {
        if (listings.isEmpty()) return listings
        val byId = HashMap<String, MutableList<ListingItem>>()
        // Chunked IN lists: H2 and MySQL both cap the statement size.
        for (chunk in listings.chunked(500)) {
            val marks = chunk.joinToString(",") { "?" }
            c.prepareStatement("SELECT * FROM ${prefix}listing_items WHERE listing_id IN ($marks)").use { s ->
                chunk.forEachIndexed { i, l -> s.setString(i + 1, l.id.toString()) }
                s.executeQuery().use { rs ->
                    while (rs.next()) {
                        byId.getOrPut(rs.getString("listing_id")) { mutableListOf() } += ListingItem(
                            slot = rs.getInt("slot_index"),
                            blob = rs.getString("item_blob"),
                            display = gson.fromJson(rs.getString("item_display"), mapType) ?: emptyMap(),
                            priceKey = rs.getString("price_key"),
                            quantity = rs.getInt("quantity"),
                        )
                    }
                }
            }
        }
        return listings.map { l -> l.copy(items = byId[l.id.toString()].orEmpty().sortedBy { it.slot }) }
    }

    fun claimRow(rs: ResultSet) = Claim(
        id = UUID.fromString(rs.getString("id")),
        server = rs.getString("server"),
        owner = UUID.fromString(rs.getString("owner_uuid")),
        kind = ClaimKind.of(rs.getString("claim_kind")),
        itemBlob = rs.getString("item_blob"),
        currency = rs.getString("currency"),
        amount = rs.getBigDecimal("amount"),
        reason = ClaimReason.of(rs.getString("reason")),
        listingId = rs.getString("listing_id")?.let(UUID::fromString),
        createdAt = rs.getLong("created_at"),
    )

    fun insertClaims(c: Connection, claims: List<Claim>) {
        if (claims.isEmpty()) return
        c.prepareStatement(
            "INSERT INTO ${prefix}claims (id, server, owner_uuid, claim_kind, item_blob, currency, amount, reason, listing_id, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).use { s ->
            for (cl in claims) {
                s.setString(1, cl.id.toString()); s.setString(2, cl.server); s.setString(3, cl.owner.toString())
                s.setString(4, cl.kind.id); s.setString(5, cl.itemBlob); s.setString(6, cl.currency)
                s.setAmount(7, cl.amount); s.setString(8, cl.reason.id); s.setString(9, cl.listingId?.toString())
                s.setLong(10, cl.createdAt)
                s.addBatch()
            }
            s.executeBatch()
        }
    }

    fun insertSales(c: Connection, sales: List<Sale>) {
        if (sales.isEmpty()) return
        c.prepareStatement(
            "INSERT INTO ${prefix}sales (id, listing_id, server, listing_type, price_key, currency, quantity, total, unit_price, " +
                "seller_uuid, buyer_uuid, sold_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).use { s ->
            for (sale in sales) {
                s.setString(1, sale.id.toString()); s.setString(2, sale.listingId.toString()); s.setString(3, sale.server)
                s.setString(4, sale.type.id()); s.setString(5, sale.priceKey); s.setString(6, sale.currency)
                s.setInt(7, sale.quantity); s.setAmount(8, sale.total); s.setAmount(9, sale.unitPrice)
                s.setString(10, sale.seller.toString()); s.setString(11, sale.buyer?.toString()); s.setLong(12, sale.soldAt)
                s.addBatch()
            }
            s.executeBatch()
        }
    }

    fun insertPayment(c: Connection, p: Payment) {
        c.prepareStatement(
            "INSERT INTO ${prefix}payments (id, server, player_uuid, listing_id, currency, amount, purpose, state, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).use { s ->
            s.setString(1, p.id.toString()); s.setString(2, p.server); s.setString(3, p.player.toString())
            s.setString(4, p.listingId.toString()); s.setString(5, p.currency); s.setAmount(6, p.amount)
            s.setString(7, p.purpose); s.setString(8, PaymentState.PENDING.id); s.setLong(9, p.createdAt)
            s.executeUpdate()
        }
    }

    fun paymentRow(rs: ResultSet) = Payment(
        UUID.fromString(rs.getString("id")), rs.getString("server"), UUID.fromString(rs.getString("player_uuid")),
        UUID.fromString(rs.getString("listing_id")), rs.getString("currency"), rs.getBigDecimal("amount"),
        rs.getString("purpose"), rs.getLong("created_at"),
    )

    private fun PreparedStatement.setAmount(i: Int, v: BigDecimal?) {
        if (v == null) setNull(i, Types.DECIMAL) else setBigDecimal(i, v)
    }
}
