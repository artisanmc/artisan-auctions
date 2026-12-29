---
title: Changelog
description: The versions of Artisan Auctions, newest first.
sidebar:
  order: 6
---

## 1.0.0 (unreleased)

- Requires Artisan 2.0.0 or later. Edit menus, dialogs, texts and settings in the `auctions` project.
- The main menu includes Bedrock tap modes, a clear-search button and tap instructions.
  New projects use this menu on both clients. Upgrades keep any existing `bedrock` variant.
- The module ships `.yml` files. Settings move from `data/config.yml` to `settings/config.yml`
  at startup if the new file is missing. The Settings screen declares its own model.
- Runs on Paper, Folia and Spigot.
- Fixed-price sales and timed auctions, with anti-sniping, optional buy-now price, listing fee and sale tax.
- Claims box, money owed paid on join, purge after `claims.retention`.
- Median price per item and currency, custom items recognised through Nexo, Oraxen, ItemsAdder or
  `median.custom_id_keys`.
- Import from zAuctionHouse v3 and v4, AuctionHouse (Kiranhart) or an `auctions/1` file.
  Artisan records each batch and can undo the import while preserving player changes.
- English, French, German, Spanish, Brazilian Portuguese, Polish, Russian and Simplified Chinese.
- The Auctions tab in Statistics shows volume, sales, revenue, active listings, top items and latest sales.
