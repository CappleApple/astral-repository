# Rune logic and projections

In the NeoForge 1.21.1 edition, select **Projection Rune** in the Attunement Wand library and place it on a barrel. The floating gauge counts iron ingots in that barrel. Add 64 ingots to fill the ring. The **Signal Rune** preset uses the same threshold to power a redstone lamp placed against the inscribed face.

![Three projections showing live counts for gold ingots, diamonds and amethyst shards](images/rune-projection.png)

## Configure a placed rune

Right-click the glyph. The spyglass opens the filter catalogue. Search by name, ID, `#tag` or `@mod`. Click a result to include it or right-click to exclude it. The wand's **Rules** tab also searches the catalogue when you type. An empty search there shows your inventory.

Select the amethyst shard beside the filter grid to open **Rune logic**.

| Mode | Effect |
| --- | --- |
| Gate | Run the original Push, Pull or Filter action when the conditions pass. With no conditions, use normal rune behavior. |
| Project | Display the readings in the world. |
| Signal | Emit weak redstone power at level 15 toward the inscribed side when the conditions pass. |
| Both | Display the readings and emit power. |
| Stock | Project readings and request a taught item when the conditions pass. |

Only **Gate** runs the original action. The other modes retain the settings and links for later use. Use a separate glyph if the container still needs a transfer or insertion filter.

1. Select **+ Add row**. Click a source or comparison to cycle forward, or right-click to cycle back.
2. For a resource reading, click its icon to choose a numbered filter entry. The number refers to its position in the filter grid. Check these numbers after removing entries. The reading counts matches for that entry independently of the whitelist or blacklist.
3. Enter the threshold. **NOT** inverts that row. Choose **AND** to require all rows or **OR** to accept any row. A glyph supports up to four rows.
4. Select **Apply**. Escape discards changes in the logic panel.

![A glyph checking both the diamond count and a redstone input](images/rune-logic.png)

For example, to start a farm when stored logs fall below 128, add `#minecraft:logs` to a glyph on a container in network coverage. Choose **Signal**, **Stock**, the logs entry and `< 128`. The signal stops at 128. If the network is unavailable the comparison fails, even with **NOT**.

## Stockkeeping Rune

Place the **Stockkeeping Rune** preset on a container in Nexus coverage. Teach the network to make torches. When fewer than 16 are in storage, the rune orders enough to reach 64. The floating ring shows stock against the trigger threshold. An order stays queued after the trigger turns off.

To change the product, put a single item or an exact sample in the first whitelist slot. Set **Target** to 1–4,096 in the main editor. Set the trigger in **Rune logic**. Tags and fluids can drive conditions but cannot be ordered. An unset target (`-1`) leaves ordering off.

The rune checks once per second while loaded. Its author must be online with management and crafting access. Orders account for matching work already queued. Use [Supplies](supplies.md#keep-stock) for a list of targets without placing glyphs.

## Reading sources

| Source | Value |
| --- | --- |
| Stock / Host | Matching items or fluid mB in the covering network or on the container's inscribed side. Host works without a network. |
| Fill | Estimated percentage of network item capacity used. Accuracy depends on providers reporting capacity. |
| Added/h / Used/h | Confirmed incoming or outgoing item transfers extrapolated from up to 60 seconds of recent activity. |
| Jobs / Progress | Active job count or percentage of operations completed for the first active job with a known total. |
| Finished / Stalled | Newly observed completions since the previous sample or the number of jobs waiting for resources or processors. |
| Stations | Discovered workstations without a crafting reservation. |
| Day tick | Local time from 0 through 23,999. |
| Redstone / Peer | Strongest adjacent signal from 0 to 15, or 1 when another glyph on this face emits a signal and 0 otherwise. |

Loaded runes sample every five server ticks. Short input pulses can fall between samples. Projections rotate through readings every 70 ticks within 24 blocks. Aqua marks a passing row, gold a failing row. Percentage meters use the full 0–100 scale. Other rings fill toward the row's threshold.

## Copy and reuse

The writable book beside the editor copies the design, rules, conditions, cadence and targets. Open another glyph and select the written book to paste while keeping its links. Shift-click the written book to replace links as well. If any copied target fails validation, the paste is rejected.

**Save Preset** keeps the design and program for future placements. Assign targets separately. The server creates `projection.json`, `signal.json` and `stockkeeping.json` in `config/astral_repository/rune_presets/`. Existing files are preserved.

See the [player guide](player-guide.md) for placement, targeting and filter controls.
