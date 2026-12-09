---
title: Changelog
description: The versions of Artisan Auctions, newest first.
sidebar:
  order: 6
---

## 0.1.0 (unreleased)

- Requires Artisan API 1.27.0: the Settings screen names its model, so the folder no longer holds
  `models/config.yaml` (an untouched copy goes at the next start).
- The settings are `settings/config.yaml` of the module's folder, where Artisan keeps a module's
  settings; a `data/config.yaml` from before moves there once at start, values kept.
- Fixed-price sales and timed auctions, with anti-sniping, optional buy-now price, listing fee and sale tax.
- Claims box, money owed paid on join, purge after `claims.retention`.
- Median price per item and currency, custom items recognised through Nexo, Oraxen, ItemsAdder or
  `median.custom_id_keys`.
- Import from zAuctionHouse v3 and v4.
- Menus, dialogs, texts and settings in `plugins/Artisan/modules/auctions/`, edited in the Artisan editor.
