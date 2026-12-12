# Supplies and couriers

Open **Supplies & couriers** on a Storage Nexus. Choose an exact item from **Pack** or **Nexus**. The Nexus picker uses the current search window, so search before opening the panel. Click an icon to select a sample without moving it. Counts accept 1–4,096. Scroll a field to adjust it, holding Shift for tens, Ctrl for hundreds or both for thousands.

## Keep stock

In **Stock**, choose a [taught product](crafting.md), enter **Start** and **Target**, then click **Set target**. With Start at 16 and Target at 64, 15 items trigger a request for 49. If 20 are already on order, the request is for 29. Stockkeeping stays active until stock reaches 64 and waits for another dip below 16.

Each player has one list of up to 18 stock targets tied to a Nexus. Right-click a rule to remove it. Clear the list before moving it to a different Nexus. Managing stock requires management and crafting permissions.

For a visible count and additional triggers, place a [Stockkeeping Rune](rune-programs.md#stockkeeping-rune) on a container.

## Supply a building site

![A courier carrying a diamond between two barrels](images/courier-flight.png)

1. Craft an **Astral Manifest** with an Astral Gem in the center, paper on the left and right, and sticks above and below.
2. Sneak and use the manifest on a barrel or other item store inside network coverage. Keep the manifest in your main inventory or hotbar.
3. At the Storage Nexus, open **Manifest**. Select an item, enter its count, and choose **Add line**. Repeat for up to 18 different items. Adding the same exact item replaces its count. Right-click a line to remove it.
4. Choose **Fill once** or open **Courier** to change the mode, color and crafting option. **Dispatch** copies the list and destination. Edits to the book apply to the next dispatch.

For example, request 256 stone bricks and 32 lanterns. If the barrel holds 64 bricks, the courier needs 192 more. **Craft on** requests taught shortages through the normal crafting queue. Use **Craft off** to draw only from storage.

| Courier mode | Behavior |
| --- | --- |
| Fill once | Account for existing contents and stop after delivering the outstanding quantities. Taking items out does not repeat a finished order. |
| Maintain | Keep refilling the destination up to each listed count. |
| Redstone | Run one fill when the destination becomes powered. A sustained signal does not repeat it. |
| Collect | Move listed items from the bound store to other accepting stores, up to the listed amount per visit. |
| Reshelve | Collect only listed items rejected by the bound store's current insertion filters. |
| Balance | Move listed items from a fuller store to a less stocked one, up to half the difference. This uses the network and needs no bound destination. |
| Overflow | Leave the listed amount of available stock outside the bound store and route excess there. |
| Sweep | Gather matching loose items within three blocks of the bound store, up to the listed amount per visit. |

Sweep considers up to 16 eligible drops per visit. It skips pickup delays, player tosses and death drops, items with an owner or thrower, and inputs or outputs claimed by native crafting. Player-drop protection follows vanilla stack merges. The courier glow and trail identify a transfer. The flying model carries no separate inventory.

Couriers need management, deposit and withdrawal permissions. They use loaded routes, storage filters and available stock after reserves. A full or unreachable destination can leave a dispatch waiting. **Stop courier** ends it without cancelling crafts already queued.

## Personal deliveries and loadouts

In **Loadouts**, select an item and choose **Deliver** for an additional quantity. For a reusable kit, arrange your inventory, select one of three kits and choose **Save pack**. **Refill kit** tops up matching stacks and restores empty slots. A different item in a saved slot blocks that line until you clear the slot or stop delivery.

Kits cover the 36 main inventory and hotbar slots. They skip handheld Astral Nexuses and manifests. Personal delivery requires withdrawal access and a reachable Nexus. Carry a bound [Astral Nexus](player-guide.md) to receive supplies remotely.

## Builder's Attunement

Craft the upgrade with a diamond in the center, gold ingots on the left and right, and Astral Gems above and below. Use it in your main hand with the handheld Astral Nexus in your offhand. Survival consumes one upgrade.

Open **Builder** at the bound Nexus. Set the target, then click each occupied hotbar slot to pin its exact item. Click again to release it. Targets stop at one normal stack. **Return excess** sends surplus matching items back to storage. **Craft on** allows taught replacements. Pin an undamaged tool to request that exact replacement when its slot empties. A different tool or a changed item stays in place.

Builder supply requires the upgraded orb in your inventory or offhand and follows the normal range and dimensional access rules.

## Scheduling and limits

Programs run while their owner is online and the relevant chunks are loaded. Each program checks one line per automatic logistics interval, normally 20 ticks. Each physical delivery moves at most one stack per visit. A player can run stockkeeping, hotbar supply, one courier and one personal delivery concurrently.

Item components participate in matching. Manifests cannot contain other manifests. The sample size limit is 2,048 bytes of estimated NBT memory per saved item. Crafting requires permission, a taught output and the normal workstations. See [Craft planning and processing](crafting.md) for shortages and cancellation.
