---
title: Changelog
description: The versions of Artisan Auctions, newest first.
sidebar:
  order: 6
---

## 0.1.0 (unreleased)

- Requires Artisan 2.0.0 or later. Edit menus, dialogs, texts and settings in the `auctions` project.
- The main menu includes Bedrock tap modes, a clear-search button and tap instructions.
  New projects use this menu on both clients. Upgrades keep any existing `bedrock` variant.
- The module ships `.yml` files. Settings move from `data/config.yml` to `settings/config.yml`
  at startup if the new file is missing. The Settings screen declares its own model.
- Fixed-price sales and timed auctions, with anti-sniping, optional buy-now price, listing fee and sale tax.
- Claims box, money owed paid on join, purge after `claims.retention`.
- Median price per item and currency, custom items recognised through Nexo, Oraxen, ItemsAdder or
  `median.custom_id_keys`.
- Import from zAuctionHouse v3 and v4.
