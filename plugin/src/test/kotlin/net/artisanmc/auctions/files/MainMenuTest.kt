package net.artisanmc.auctions.files

import org.yaml.snakeyaml.Yaml
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private typealias MenuRow = Map<String, Any?>

class MainMenuTest {
    private val files = ModuleFiles.template(javaClass.classLoader)

    private fun menu(): MenuRow = Yaml().load(files.getFile("menus/ah_main.yml")!!.decodeToString())

    private fun Map<*, *>.rows(key: String): List<MenuRow> {
        val list = get(key) ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        return list as List<MenuRow>
    }

    private fun MenuRow.clicks(): Map<*, *> = get("click") as Map<*, *>

    private fun MenuRow.onTap(action: String): Map<*, *> = clicks().rows("left").single()[action] as Map<*, *>

    @Test fun `every control and state has its own theme target`() {
        val elements = menu().rows("elements")
        fun checkIds(rows: List<MenuRow>) {
            val ids = rows.map { it["id"] as String }
            assertTrue(ids.all { it.matches(Regex("[a-z][a-z0-9_]{0,63}")) })
            assertEquals(ids.distinct(), ids)
        }
        checkIds(elements)
        for (element in elements) checkIds(element.rows("states"))
    }

    @Test fun `the standalone menu keeps every Bedrock slot, hint and action in the same order`() {
        val fallback = Yaml().load<MenuRow>(legacyFiles.getFile("variants/bedrock/menus/ah_main.yml")!!.decodeToString())
        val module = menu()
        assertEquals(fallback - "elements", module - "elements")
        val expected = fallback.rows("elements")
        val actual = module.rows("elements").map { it.forClient("bedrock") }
        assertEquals(expected.map { it["id"] }, actual.map { it["id"] })
        for ((before, after) in expected.zip(actual)) {
            val controls = if (before["id"].toString().startsWith("tab_")) {
                val (selected, available) = before.rows("states")
                val cycle = mapOf("arg" to "tab", "list" to "all,sale,auction")
                val updated = selected + mapOf(
                    "lore" to "{i18n:auctions.ah_main.filter.lore_bedrock}",
                    "click" to mapOf("left" to listOf(mapOf("set_arg_cycle_next" to cycle))),
                )
                before + ("states" to listOf(updated, available))
            } else before
            assertEquals(controls, after, before["id"].toString())
            for (look in after.rows("states") + listOf(after)) {
                if ("click" in look) assertEquals(setOf<Any?>("left"), look.clicks().keys, before["id"].toString())
            }
        }
    }

    @Test fun `Java players can cycle the active filter or select a different tab directly`() {
        val tabs = menu().rows("elements").associate { it["id"] to it.forClient("java") }
        val cycle = mapOf("arg" to "tab", "list" to "all,sale,auction")
        for (tab in listOf("all", "sale", "auction")) {
            val (selected, available) = tabs.getValue("tab_$tab").rows("states")
            assertEquals(cycle, selected.onTap("set_arg_cycle_next"))
            assertEquals(listOf(mapOf("set_arg_cycle_prev" to cycle)), selected.clicks()["right"])
            assertEquals(mapOf("arg" to "tab", "value" to tab), available.onTap("set_arg"))
        }
    }

    @Test fun `tapping view opens any lot and buy now requires another seller's auction`() {
        val touch = menu().rows("elements").associate { it["id"] to it.forClient("bedrock") }
        val mode = touch.getValue("mode")
        val cycle = mapOf("arg" to "mode", "list" to "view,buy_now,act")
        for (look in mode.rows("states") + listOf(mode)) {
            assertEquals(listOf(mapOf("set_arg_cycle_next" to cycle)), look.clicks()["left"])
        }
        val grid = touch.getValue("grid")
        val states = grid.rows("states")
        assertEquals(4, states.size)
        val (view, buyNow, own, auction) = states
        fun modeIs(value: String) = mapOf("placeholder_equals" to mapOf("placeholder" to "{mode}", "value" to value))
        assertEquals(listOf(modeIs("view")), view["if"])
        assertEquals("ah_lot", view.onTap("open_menu")["menu_id"])
        assertEquals(listOf(mapOf("expression" to "l.is_auction && l.buy_now && !l.own"), modeIs("buy_now")), buyNow["if"])
        val confirm = buyNow.onTap("open_dialog")
        assertEquals("ah_confirm_buy", confirm["dialog_id"])
        assertEquals("{l.buy_now_display}", (confirm["context"] as Map<*, *>)["price"])
        assertEquals(listOf(mapOf("expression" to "l.own")), own["if"])
        assertEquals(listOf(mapOf("run_command" to "auctions:cancel {l.id}")), own.clicks()["left"])
        assertEquals(listOf(mapOf("expression" to "l.is_auction")), auction["if"])
        assertEquals("ah_bid", auction.onTap("open_dialog")["dialog_id"])
        assertEquals("ah_confirm_buy", grid.onTap("open_dialog")["dialog_id"])
    }

    @Test fun `Java keeps both shortcuts for search and sort and glass in the two touch slots`() {
        val java = menu().rows("elements").associate { it["id"] to it.forClient("java") }
        val glass = java.getValue("border") - setOf("id", "positions")
        assertEquals(mapOf<String, Any?>("material" to "GRAY_STAINED_GLASS_PANE", "title" to " "), glass)
        for ((id, slot) in mapOf("clear_search" to 6, "mode" to 47)) {
            assertEquals(glass + mapOf("id" to id, "positions" to slot), java.getValue(id))
        }
        val search = java.getValue("search")
        assertEquals(1, search.rows("states").size)
        for (look in search.rows("states") + listOf(search)) {
            assertEquals(listOf(mapOf("open_dialog" to "ah_search")), look.clicks()["left"])
            assertEquals(listOf(mapOf("set_arg" to mapOf("arg" to "search", "value" to ""))), look.clicks()["right"])
            assertFalse(look["lore"].toString().contains("bedrock"))
        }
        val sort = java.getValue("sort")
        val cycle = mapOf("arg" to "sort", "list" to "newest,price_asc,price_desc,ending")
        assertEquals(3, sort.rows("states").size)
        for (look in sort.rows("states") + listOf(sort)) {
            assertEquals(listOf(mapOf("set_arg_cycle_next" to cycle)), look.clicks()["left"])
            assertEquals(listOf(mapOf("set_arg_cycle_prev" to cycle)), look.clicks()["right"])
            assertFalse(look["lore"].toString().contains("bedrock"))
        }
    }

    @Test fun `Java retains bid and buy now with ownership checked before auction type`() {
        val grid = menu().rows("elements").single { it["id"] == "grid" }.forClient("java")
        assertEquals(mapOf<String, Any?>("source" to "listings", "alias" to "l"), grid["iterates"])
        val states = grid.rows("states")
        assertEquals(listOf("l.own", "l.is_auction"), states.map { it.rows("if").single()["expression"] })
        val (own, auction) = states
        val lot = mapOf("menu_id" to "ah_lot", "context" to mapOf("id" to "{l.id}"))
        for (look in listOf(grid, own, auction)) {
            assertEquals(listOf(mapOf("open_menu" to lot)), look.clicks()["shift_right"])
            assertFalse(look["lore"].toString().contains("bedrock"))
        }
        assertFalse("left" in own.clicks())
        assertEquals(listOf(mapOf("run_command" to "auctions:cancel {l.id}")), own.clicks()["right"])
        fun dialog(actions: List<MenuRow>): Map<*, *> = actions.single()["open_dialog"] as Map<*, *>
        assertEquals("ah_confirm_buy", dialog(grid.clicks().rows("left"))["dialog_id"])
        val clicks = auction.clicks()
        assertEquals("ah_bid", dialog(clicks.rows("left"))["dialog_id"])
        val buyNow = clicks.rows("shift_left").single()
        assertEquals(listOf(mapOf("expression" to "l.buy_now")), buyNow["if"])
        val confirm = dialog(buyNow.rows("do"))
        assertEquals("ah_confirm_buy", confirm["dialog_id"])
        assertEquals("{l.buy_now_display}", (confirm["context"] as Map<*, *>)["price"])
    }

    /** Resolve just client_is. Leave every other condition, its priority and its complete look for comparison. */
    private fun MenuRow.forClient(client: String): MenuRow {
        val states = mutableListOf<MenuRow>()
        var base = this - "states"
        for (state in rows("states")) {
            val conditions = state.rows("if")
            if (conditions.any { "client_is" in it && it["client_is"] != client }) continue
            val remaining = conditions.filterNot { "client_is" in it }
            val look = state - setOf("id", "if")
            if (remaining.isEmpty()) {
                base = filterKeys { it in setOf("id", "positions", "iterates") } + look
                break
            }
            states += look + ("if" to remaining)
        }
        return if (states.isEmpty()) base else base + ("states" to states)
    }
}
