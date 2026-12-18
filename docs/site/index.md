---
title: Artisan Auctions
description: An auction house with fixed-price sales, timed auctions, or both, edited in Artisan.
sidebar:
  order: 0
---

Players use `/ah` to sell items at a fixed price or bid in timed auctions.

Listings show the median price. Players collect purchases and winnings from their claims box.

## Requirements

| Requirement | Details |
|---|---|
| Server | Paper 1.21 or newer (not Folia) |
| Java | 21 |
| Artisan | API 1.0.0 or newer (Artisan 1.0.0) |
| Optional | Vault and an economy plugin, for the `vault` currency |

Artisan provides the menus, the dialogs, the editor and the database (H2, MySQL or MariaDB, set in
`plugins/Artisan/environment.yml`).

## Set up the module

- [Install the module](install/).
- [The rules: sales, auctions, fees, median](configuration/settings/), and
  [the local config.yml](configuration/config-yml/).
- [Commands and permissions](commands/).

## Examples

- [Auctions only](recipes/auctions-only/)
- [VIP listing limits](recipes/vip-limits/)
- [Move from zAuctionHouse](recipes/zauctionhouse-import/)
