# Astral Workshop

The NeoForge 1.21.1 Storage Nexus has three toolbar buttons for autocrafting. **Craft preview** opens Plan, **Astral Library** opens Library, and **Queue & history** opens Orders. Press Escape to return to the same Nexus menu. These views require crafting access. Reviewing materials also requires withdrawal access.

## Plan a craft

Middle-click a taught product in the Nexus and open **Craft preview**. With no product selected, pick a tome in Library and click **Plan craft**.

![Planning eight oak fences with four logs and two stored planks](images/craft-plan.png)

| Control | Result |
| --- | --- |
| **Additional** | Request 1–4,096 new items. Existing final stock stays in storage. |
| **To total** | Subtract matching stock and open orders from the entered target. For a target of 64 with 20 stored and 12 already requested, the new order is 32. |
| **Max** | Search for the largest additional local batch the planner can resolve, up to 4,096 items. |
| **Refresh** or Enter | Recalculate without reserving materials. |
| **Craft** | Submit the order through the Nexus. The server checks the current network again. |

Scroll over the amount to adjust it by one, by ten with Shift, or by 100 with Ctrl. Scroll over the list to browse up to 128 rows. Click a branch to fold or expand it. Shared inputs appear once with totals across the plan. When space permits, short plans show an animated diagram linking each ingredient to the products that use it.

**Use** counts ingredients taken from stock. **Make** counts planned output, including batch surplus. Hover a row for recipe IDs, alternatives or shortages. Native machine and Mekanism adapters can also supply byproduct ranges per operation.

The estimate uses local recipes and available processes. It excludes external provider internals. Work time adds recipe durations before parallelism, travel and waiting. Machines still need fuel, power and their normal setup. Chance outputs can require additional attempts. The [regular Nexus controls](crafting.md) can queue a request that has to wait for ingredients.

## Organize Recipe Tomes

Library lists inscribed tomes in connected Chiseled Bookshelves. Search by product, recipe ID or collection name. Rows give shelf coordinates and slot number. Hover for the dimension, collection and recipe. Refine a search that exceeds 128 results.

![Tome locations and duplicate volumes in the Astral Library](images/astral-library.png)

- **Trace shelf** closes the Nexus and highlights the selected shelf in the world. The shelf must be in your current dimension.
- **Duplicate** copies a selected volume's product, recipe, collection, preference and exclusions into a blank Recipe Tome in your inventory.
- **Bulk inscribe** searches the network recipe catalogue. Select up to 16 recipes, optionally enter a collection name, then click **Inscribe**. Each selection needs its own blank inventory tome. Put the resulting books on connected shelves to teach their products.
- **Prefer** in the held Recipe Tome editor marks the displayed recipe as first choice for its inscribed product. Click **First** to restore automatic selection. Other allowed recipes remain available if the preferred route fails.

**Duplicate** marks multiple volumes teaching the same exact product. **Conflict** flags differing exclusions or competing preferred choices. Exclusions combine across all matching tomes and take precedence. The first preferred volume in shelf and slot order supplies the preference.

## Manage orders

Orders shows your active requests and your entries from the live network's last 16 terminal requests. History resets when the network service is replaced. Select an entry and click **Plan again** to review its quantity before resubmitting.

**First** and **Last** reorder your own local scheduling slots. They leave other players' positions, active machine operations and external orders alone. **Alerts on** shows completed crafts above your hotbar. Cancel an individual job from the Nexus job list.
