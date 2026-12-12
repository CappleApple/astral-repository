# Constellations

Open a Storage Nexus and click the orbit at the left of the toolbar. Ctrl-click a stored item instead to highlight every surveyed location holding that exact stack. Gold labels give the count at each site.

![Storage connections and copper counts in the Nexus map](images/constellations.png)

## Sky

Drag to orbit, right-drag to pan and scroll to zoom. Click a star or use the arrows to select a site. **Reset** restores the starting view. The projection compresses distances and separates overlapping stars. Use the coordinates in the details pane for placement.

- Select a Relay Crystal to see how many sites depend on it. A site counts if every surveyed path to this Nexus uses that relay. Another crystal may take over coverage after you move it.
- **Trace in world** closes the Nexus and marks the route and destination in your current dimension for 30 seconds. The highlighted route follows graph links. Live transfers can take a different path.
- **Lock pickup** restricts manual withdrawal from a storage position to the placer of the Nexus that set the lock and server operators. This does not change automation, other mods or direct chest access. Use a [Blocking Rune](player-guide.md#filter-runes) to exclude a container from Astral storage.

The map shows up to 160 loaded sites. Saved links with missing endpoints and nearby obstructions can appear in pink. Sight checks cover the first 12 anchors and at most 32 blocks around each. Distant and unloaded crystals can be absent. Partial surveys omit the dependent site count. A moving gold spark follows a nearby transfer when its visual packet reaches the player and both endpoints are on the map.

## Flow and reserves

Select a recent item or Ctrl-click it in the Nexus and open **Flow**. Switch between 15 seconds, one minute and five minutes. Hover a column to inspect its item counts. Aqua shows arrivals and purple shows withdrawals. The table estimates hourly rates from the observed interval. The depletion estimate assumes the current net rate continues.

![A minute of arrivals and withdrawals for copper ingots](images/flow.png)

The ledger tracks confirmed item movements through indexed storage. Moving an item between stores can count on both sides. Direct edits inside a chest and initial discovery do not count. The network keeps 512 recent item identities in memory, with the 20 most recently moved shown in the table. Rebuilding the component resets this history.

To protect a supply of iron, Ctrl-click an iron ingot, open **Flow**, enter 64 and click **Set**. With 80 ingots in storage, local autocrafting and network withdrawals by automation can use 16. Manual withdrawals can use the reserve. Enter 0 to remove the rule.

- Add a project name as a reminder or enter `@PlayerName` to reserve manual access to the protected quantity for an online player. The player still needs withdrawal rights.
- **Guard enchanted** keeps enchanted items out of the available automation stock.
- Each Nexus can store 128 exact item reserves. The highest connected floor applies. A direct transfer between two containers bypasses the network reserve.

## Workshop access

The player who placed the Nexus and level 2 operators can edit its rules. Existing Nexuses without a placer require an operator. Select a crystal in **Sky** and use **Rename** in **Access** to label it. The open Nexus gives the workshop its name.

Leave the player field blank for visitors or enter an online name or UUID for a member. Select permissions individually or use a preset, then click **Set rights**. **Private** grants no visitor rights. **Drop-off** permits deposits. **Requests** permits crafting. **Shared** grants deposit, withdrawal and crafting. **Manage** covers rune edits and supply programs. **Set limit** applies a separate cap of 1–48 active orders.

New networks start open. A player must satisfy every loaded Nexus in the component. Each Nexus keeps its own rules. Breaking or unloading the block removes its contribution. Network rules govern Astral interactions. They do not protect blocks against breaking or restrict access through vanilla inventories.

## Storage shortcuts

| Control | Action |
| --- | --- |
| Ctrl-right-click a storage entry | Pin or unpin it. Up to 24 exact items stay at the top even when empty. |
| Right-click the bookmark | Save or remove the current search. |
| Click the bookmark | Cycle through up to 12 saved searches and an unfiltered view. |
| Click the down arrow | Deposit matching stacks from the main inventory, leaving the hotbar alone. |
| Ctrl-Shift-click a storage entry | Open [Supplies & couriers](supplies.md) with the item selected. |

See also [Astral Workshop](craft-desk.md) and [Rune logic and projections](rune-programs.md).
