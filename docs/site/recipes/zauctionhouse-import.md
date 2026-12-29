---
title: Move from zAuctionHouse
description: Import listings, unclaimed items, money owed and the sales history from zAuctionHouse.
sidebar:
  order: 3
---

Import active listings, unclaimed items, seller balances and sales history.
Check the preview for unsupported pre-1.20.5 NBT items before confirming.

1. Stop the server. Remove the zAuctionHouse jar from `plugins/` and keep its folder: the import reads
   its `config.yml` for the connection (SQLite, MySQL or MariaDB; v3 also JSON), read-only.
2. Start the server with Artisan Auctions.
3. From the console, a dry run:

   ```text
   artisan import auctions:zauctionhouse
   ```

   Use `auctions:zauctionhouse-v3` for a v3 install. If zAuctionHouse already migrated your v3 data into v4,
   import `auctions:zauctionhouse` only. The report lists what would be imported and what stays in
   zAuctionHouse, and why.
4. A currency the report calls unknown goes in `import.currency_map` of the Settings:

   ```yaml
   import:
     currency_map:
       VAULT: vault
   ```

5. Import:

   ```text
   artisan import auctions:zauctionhouse confirm
   ```

The report includes a batch ID. Run `artisan import rollback <batch>` to undo that batch.
Listings bought or bid on and claims already collected stay in place. The **Imports** tab in
the Artisan editor offers the same preview, confirmation and rollback from history.

Re-running the import skips existing entries. Unsupported items stay in zAuctionHouse.
The shortcut `ah admin import zauctionhouse [confirm]` forwards to Artisan and requires
`artisan.admin.import`.
