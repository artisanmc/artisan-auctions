# Architecture — the map

ArtisanAuctions: An auction house: fixed-price sales and timed auctions. One page: the parts, the patterns, where new code goes.
The developer's detail is in `README.md`; size rules are in `AGENTS.md`.

## The parts

```
api/                               what other plugins may call (Java): AuctionsService, AuctionListing, the events
plugin/                            the Paper, Folia and Spigot plugin (Kotlin)
editor/                            the Statistics tab bundled in artisan-editor/ui.js
e2e/                               the Paper and Folia server harness and bots
plugin/src/main/resources/module/  standalone menus, dialogs, translations and settings in ModuleFiles.PATHS
plugin/src/test/resources/legacy/  Bedrock variant for upgrade tests only
```

## Patterns, and what enforces them

| Pattern | What it means here | Enforced by |
|---|---|---|
| Add-on of Artisan | From Artisan, the plugin imports `net.artisanmc.modules.api.*` only. Artisan provides the database, the menus, the translations and the editor. | The `compileOnly` dependency on `artisan-core-api` |
| Composition root | `AuctionsPlugin` builds every object at start and hands each its dependencies. No global state elsewhere. | Review |
| Ports and adapters | `market` holds the rules and declares what it needs from the game as interfaces (`Ports`). `paper` implements them (`PaperPorts`). `market` never imports Bukkit. | Review |
| Public API | Other plugins use the `api` Gradle module (Java) and nothing else. | A separate Gradle module |

## Packages

Packages of `plugin/` (`net.artisanmc.auctions`):

| Package | Holds |
|---|---|
| (root) | `AuctionsPlugin` (start, wiring), `AuctionsModule` (the Artisan module), `AuctionsServiceImpl` |
| `market` | The rules, without Bukkit: `Market`, `SellRules`, `Fees`, `ClaimDelivery`, `ListingCache`, the `Ports` |
| `paper` | Everything Bukkit: `/ah`, the menus' bindings, items, currencies, the claims box |
| `db` | SQL: schema, migrations, `AuctionStore` and `AuctionRowMapper` |
| `config` | The settings file read into `AuctionsConfig` |
| `median` | The median price per item |
| `sources` | The rows the menus list |
| `importer` | Import from zAuctionHouse, AuctionHouse (Kiranhart) and JSON files |
| `stats` | Market events and the figures shown in the editor |
| `files` | The files of the module's project |

## Where does new code go?

| You are adding… | Put it in |
|---|---|
| A rule on listings, bids, fees | `market` |
| Something that touches a player or an item | `paper`, behind a port of `market` |
| A column or a query | `db` |
| A setting | `config` |
| Something another plugin must call | the `api` module |

## Tests

`src/test/`, in the same package as the class tested. `./gradlew build` runs them.
