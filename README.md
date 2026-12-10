# DurabilityModifier

Paper plugin for **Sakura 26.2** (Paper fork, Minecraft 26.2, Java 25) that caps and scales
armor durability loss, with per-item settings for custom armor sets.

Vanilla charges `max(1, floor(damage / 4))` durability per armor piece per hit. On a PvP
factions server where Crazy Enchantments inflates damage numbers, that wears armor out far
too fast. DurabilityModifier intercepts `PlayerItemDamageEvent` and rewrites the per-piece
damage using a cap, a global multiplier, and optional per-item multipliers.

## Requirements

- Sakura/Paper 26.2 (API version `26.2`)
- Java 25

## Build

```bash
./gradlew build
```

The jar is written to `build/libs/DurabilityModifier-1.0.0.jar`. Unit tests run as part of
`build` and cover the compute order, probabilistic rounding, and config parsing without needing a server.

## Install

1. Drop the jar into the server's `plugins/` folder.
2. Start the server once to generate `plugins/DurabilityModifier/config.yml`.
3. Edit the config, then apply it with `/durabilitymodifier reload`.

The plugin uses `plugin.yml` rather than `paper-plugin.yml`. Both are valid on Paper 26.2;
`plugin.yml` is used because the commands are declared declaratively and it is accepted by
every Paper-derived fork, including Sakura.

## Core behaviour

- Listens to `PlayerItemDamageEvent` only.
- Matches damaged armor by material name (`_HELMET`, `_CHESTPLATE`, `_LEGGINGS`, `_BOOTS`,
  `TURTLE_HELMET`, and `ELYTRA` when `skip-elytra` is false) plus an `isSimilar` check against
  the four equipped armor slots. The event does not identify the source slot, so an identical
  copy outside the armor slots can also be classified as equipped, while `CARVED_PUMPKIN` and
  data-driven equippable items on non-armor materials are not scaled.
- Elytra are skipped by default (`skip-elytra`), and shields are never eligible (`skip-shields`
  has no effect).
- Vanilla fires the event once per damaged piece, so one hit can produce up to four events.
  Each piece is computed independently; there is no attempt to clamp a per-hit total.
- Creative and spectator players are ignored, and events with non-positive damage are
  ignored (vanilla does not fire the event for either case).

### Compute order

For each armor piece:

1. Start from `event.getDamage()`.
2. Cap it at the smallest enabled cap: `max-loss-per-hit`, any matching rule's `max-loss`,
   or the item's `durabilitymodifier:max_loss` tag. `-1` disables that source; `0` means no wear.
3. Multiply by the global `multiplier`.
4. Multiply by the item multiplier. The item multiplier is the product of:
   - `durabilitymodifier:multiplier` from the item's PDC (if present), and
   - the multipliers of every matching config rule.
   Multipliers stack multiplicatively.
5. Apply `floor` (minimum value before rounding).
6. Re-apply the same cap as a hard ceiling, even if a multiplier or the floor would exceed it.
7. Round probabilistically: `0.25` becomes `1` with 25% chance and `0` otherwise.
8. `event.setDamage(result)`.

`skip-chance` is evaluated before the compute order, per piece: with that probability the
event's damage is set to `0` (no wear on that piece for that hit).

Defaults: `max-loss-per-hit: 1`, `multiplier: 0.5`, `skip-chance: 0.0`, `floor: 0.0`.

`max-loss-per-hit` is the server-wide ceiling **per piece**, not a shared budget across a
player's armor. A rule's `max-loss` applies only to items matching that rule. With a global
cap of `3` and a matching rule cap of `1`, the matching piece can lose at most `1`; a rule
cap of `5` cannot raise the global cap of `3`.

Upgrading: if you previously used `0` to disable a cap, change it to `-1` in the config.
For an item already tagged with a cap of `0`, hold it and run
`/durabilitymodifier tag <multiplier> -1`, using its existing multiplier. A negative cap
disables only that source; any other enabled caps still apply.

## `PlayerItemDamageEvent` and Unbreaking (verified against 26.2)

Checked against Paper's `ver/26.2` server patch for
`net/minecraft/world/item/ItemStack.java`:

- `hurtAndBreak(...)` records `originalDamage = amount`, then calls
  `processDurabilityChange(...)`, which calls `EnchantmentHelper.processDurabilityChange(...)`.
  That is where Unbreaking is rolled and can reduce the amount to 0.
- Only after that does Paper construct `PlayerItemDamageEvent` and pass `newAmount` as the
  event damage and `originalDamage` as `event.getOriginalDamage()`.
- If Unbreaking reduces the amount to 0, no event is fired at all.
- The same file's second fire site (the `damage`-style path) also passes the already-processed
  amount as the event damage and the raw amount as `originalDamage`.

**Conclusion: `PlayerItemDamageEvent#getDamage()` is POST-Unbreaking; `getOriginalDamage()` is
PRE-Unbreaking.**

Consequences for this plugin:

- The cap and multipliers act on the wear remaining after Unbreaking. Starting from
  `getOriginalDamage()` instead would discard Unbreaking's reduction for that event.
- When Unbreaking fully absorbs a hit the event never fires, so there is nothing to modify.

## PDC tags

Any plugin (or a `/give` command that supports components/PDC) can stamp these keys on an
item. DurabilityModifier reads them on every event, so no reload is needed after tagging.

| Key | Type | Meaning |
| --- | --- | --- |
| `durabilitymodifier:multiplier` | `DOUBLE` | Multiplied into the item multiplier. Negative values are treated as 0. |
| `durabilitymodifier:max_loss` | `INTEGER` | Per-item cap. It can only tighten other enabled caps. `-1` disables this tag's cap; `0` means no wear. |

Stamping an item in game:

```
/durabilitymodifier tag 0.25
/durabilitymodifier tag 0.25 2
```

`tag` writes to the item in the main hand. Omitting `max_loss` removes any previous cap tag.

### Setting per-piece values from another plugin

Use the Bukkit API when creating or updating the actual item that will be equipped. There
is no DurabilityModifier Java dependency and no config reload is needed:

```java
item.editMeta(meta -> {
    var data = meta.getPersistentDataContainer();
    data.set(new NamespacedKey("durabilitymodifier", "multiplier"),
             PersistentDataType.DOUBLE, 0.25);
    data.set(new NamespacedKey("durabilitymodifier", "max_loss"),
             PersistentDataType.INTEGER, 2);
});
```

Import `org.bukkit.NamespacedKey` and `org.bukkit.persistence.PersistentDataType`. If `item`
is a copy, write it back to the inventory. The multiplier stacks with the global and rule
multipliers; the cap is combined with the global and rule caps by taking the smallest.

For a transient change, a plugin can also listen to `PlayerItemDamageEvent`. DurabilityModifier
runs at `NORMAL`: use `LOW` to adjust the input or `HIGH` to adjust the final integer after
DurabilityModifier. The plugin skips events already cancelled when its handler runs. A later
write can override its ceiling; avoid relying on ordering among handlers at the same priority.
The Bukkit event is not armor-specific: filter the items you intend to change.

## Config rules

Rules exist because custom items from Crazy Enchantments or CustomCrafting can lose their PDC
tags when those plugins build or refresh the item. A rule matches an item when **every field
it specifies** matches:

| Field | Meaning |
| --- | --- |
| `material` | Exact Bukkit material name, e.g. `NETHERITE_CHESTPLATE` |
| `lore-contains` | Case-insensitive substring in any lore line |
| `name-contains` | Case-insensitive substring in the display name |
| `custom-model-data` | Exact integer custom model data |
| `multiplier` | Required; multiplied into the item multiplier |
| `max-loss` | Optional cap for matching pieces; `-1` disables this rule's cap, `0` means no wear |

All matching rules multiply together with the PDC tag. See the commented example in
`config.yml`.

## Commands and permissions

| Command | Description |
| --- | --- |
| `/durabilitymodifier reload` | Hot-reload `config.yml` |
| `/durabilitymodifier debug` | Toggle per-sender logging of every event's input and output |
| `/durabilitymodifier tag <multiplier> [max_loss]` | Stamp the PDC tag onto the held item |

Permission: `durabilitymodifier.admin` (default `op`).

If `config.yml` fails to load or parse during `/durabilitymodifier reload`, the previous
settings are kept, the error is logged, and the sender receives a failure message (or a
warning with the skipped-rule count if any rules were invalid). On server startup, a broken
`config.yml` logs a warning and falls back to default settings.

## Compatibility notes

- **CrazyEnchantments 2.8.1 (custom fork) / CustomCrafting** — only `PlayerItemDamageEvent`'s
  damage value is modified. Custom items that drop PDC tags are handled by config rules.
- **SaberFactions / PvPManager / EssentialsX** — no shared state, no cancelled events, no
  scheduler use; no interaction.
- **WildStacker** — armor slots are not stacked, and armor is matched against the player's
  armor contents by type and meta, so stacked inventory items do not affect the check.
- The plugin never cancels `PlayerItemDamageEvent`, so other plugins still see and can react
  to the event; it only rewrites `setDamage()`.

## Future extension point: `ArmorDurabilityCalcEvent`

The listener marks the place where a cancellable Bukkit event would be fired, after the result
is computed and before `event.setDamage(result)`:

```java
// Extension point: a cancellable ArmorDurabilityCalcEvent would be fired
// here, after `result` is computed and before it is applied.
```

A future version would expose something like:

```java
public class ArmorDurabilityCalcEvent extends Event implements Cancellable {
    private final Player player;
    private final ItemStack item;
    private final int inputDamage;      // post-Unbreaking event input
    private int result;                 // scaled and rounded result
    // getters/setters and Cancellable
}
```

Other plugins could then adjust or cancel the result in Java. This is intentionally **not
implemented yet**; the config rules and PDC tags cover the current use cases.
