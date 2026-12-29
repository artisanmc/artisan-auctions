---
title: Install
description: Put the jar next to Artisan and Vault, start the server, and open the auction house.
sidebar:
  order: 1
---

1. Install [Artisan](../../artisan/getting-started/install-admin/) 2.0.0 or later, and Vault with an
   economy plugin.
2. Drop `ArtisanAuctions-<version>.jar` into `plugins/`.
3. Start the server. The console shows the module's database migrations on the first start:

   ```text
   [Auctions] database migrated to version 1 (…)
   ```

4. In game, type `/ah`: the auction house opens.

## Where to find the settings

Open the `auctions` project in the Artisan editor. The paths below are relative to that project unless they start with `plugins/`. Publish your changes to apply them.

| Path | Contents |
|---|---|
| `plugins/ArtisanAuctions/config.yml` | This server's id in the shared database ([config.yml](../configuration/config-yml/)) |
| `settings/config.yml` | The rules ([Settings](../configuration/settings/)) |
| `menus/` | `ah_main`, `ah_mine`, `ah_lot`, `ah_claims` |
| `dialogs/` | Sell, bid, search, confirm and price-warning dialogs |
| `lang/` | The texts, one `<code>.yml` per language (en, fr, es, pt, de, ru, pl, zh) |
| `commands/ah.yml` | The `/ah` command, written by Artisan |
| Tables `artisan_auctions_*` | Listings, claims, payments, sales history |

New projects use the same menus for Java and Bedrock. Artisan adds new files and merges updates
while preserving local edits and deletions.

## Upgrading

Artisan adopts the legacy module project on startup. If `settings/config.yml` is missing, ArtisanAuctions moves `data/config.yml` into its place before installing defaults. Keep `server-id` in the local plugin config on each server.

Upgrades leave existing variants in place. If Bedrock players still see the old menu, check
the project's `variants.yml` and the server's variant rules.

If the plugin disables itself with `ArtisanAuctions needs Artisan 2.0.0 or later`, update
Artisan.
