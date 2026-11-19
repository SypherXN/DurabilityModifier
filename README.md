# DurabilityModifier

Paper plugin for **Sakura 26.2** (Paper fork, Minecraft 26.2, Java 25) that caps and scales
armor durability loss, with per-item overrides for custom armor sets.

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
`build` and cover the compute order and probabilistic rounding without needing a server.

## Install

1. Drop the jar into the server's `plugins/` folder.
2. Start the server once to generate `plugins/DurabilityModifier/config.yml`.
3. Edit the config, then apply it with `/durabilitymodifier reload`.

The plugin uses `plugin.yml` rather than `paper-plugin.yml`. Both are valid on Paper 26.2;
`plugin.yml` is used because the commands are declared declaratively and it is accepted by
every Paper-derived fork, including Sakura.

## Core behaviour

- Listens to `PlayerItemDamageEvent` only.
- Acts only on armor **in the four armor slots**. Item damage to held tools, weapons and
  offhand items is ignored.
- Elytra (`skip-elytra`) and shields (`skip-shields`) are skipped by default.
- Vanilla fires the event once per damaged piece, so one hit can produce up to four events.
  Each piece is computed independently; there is no attempt to clamp a per-hit total.
- Creative and spectator players are ignored, and events with non-positive damage are
  ignored (vanilla does not fire the event for either case).

### Compute order

For each armor piece:

1. Start from `event.getDamage()`.
2. Cap it at `max-loss-per-hit` (or the per-item cap override). `<= 0` disables the cap.
3. Multiply by the global `multiplier`.
4. Multiply by the item multiplier. The item multiplier is the product of:
   - `durabilitymodifier:multiplier` from the item's PDC (if present), and
   - the multipliers of every matching config rule.
   Multipliers stack multiplicatively.
5. Apply `floor` (minimum value before rounding).
6. Re-apply the cap as a hard ceiling, so a multiplier above 1 cannot exceed
   `max-loss-per-hit` (a floor above the cap is also overruled by the cap).
7. Round probabilistically: `0.25` becomes `1` with 25% chance and `0` otherwise. The value
   is never floored to 0 by the rounding itself.
8. `event.setDamage(result)`.

`skip-chance` is evaluated before the compute order, per piece: with that probability the
event's damage is set to `0` (no wear on that piece for that hit).

Defaults: `max-loss-per-hit: 1`, `multiplier: 0.5`, `skip-chance: 0.0`, `floor: 0.0`.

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

- The cap and multipliers act on the amount that would actually be applied to the item after
  Unbreaking, which is exactly the wear the server sees. Scaling the pre-Unbreaking number with
  `getOriginalDamage()` would double-count Unbreaking.
- When Unbreaking fully absorbs a hit the event never fires, so there is nothing to modify.
- The compute order stays the same either way; only the starting value changes, and starting
  from the post-Unbreaking value is the sensible choice.

## PDC tags

Any plugin (or a `/give` command that supports components/PDC) can stamp these keys on an
item. DurabilityModifier reads them on every event, so no reload is needed after tagging.

| Key | Type | Meaning |
| --- | --- | --- |
| `durabilitymodifier:multiplier` | `DOUBLE` | Multiplied into the item multiplier. Negative values are treated as 0. |
| `durabilitymodifier:max_loss` | `INTEGER` | Per-item cap override, applied instead of `max-loss-per-hit`. `0` or negative disables the cap for that item. |

Stamping an item in game:

```
/durabilitymodifier tag 0.25
/durabilitymodifier tag 0.25 2
```

`tag` writes to the item in the main hand.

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
| `max-loss` | Optional per-item cap; when several caps apply the smallest wins |

All matching rules multiply together with the PDC tag. See the commented example in
`config.yml`.

## Commands and permissions

| Command | Description |
| --- | --- |
| `/durabilitymodifier reload` | Hot-reload `config.yml` |
| `/durabilitymodifier debug` | Toggle per-sender logging of every event's input and output |
| `/durabilitymodifier tag <multiplier> [max_loss]` | Stamp the PDC tag onto the held item |

Permission: `durabilitymodifier.admin` (default `op`).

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
    private final int originalDamage;   // post-Unbreaking input
    private double result;              // scaled, pre-rounding value
    // getters/setters and Cancellable
}
```

Other plugins could then adjust or cancel the result in Java. This is intentionally **not
implemented yet**; the config rules and PDC tags cover the current use cases.
