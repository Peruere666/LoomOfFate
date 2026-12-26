# LoomOfFate

[简体中文](README.md) | **English** | [Français](README_FR.md) | [Русский](README_RU.md)

> [!NOTE]
> The name of this project is inspired by *Genshin Impact*. All documentation and localization outside Simplified Chinese were translated by AI without human review—if you spot any errors or awkward phrasing, feedback and corrections are very welcome. Thank you!

A client-side enchantment table RNG solver, predictor, and safe auto-drop helper for **Minecraft Java 26.4.1 (Fabric)**.

- **Minecraft**: `26.4.1` (Unobfuscated)
- **Loader**: Fabric Loader `>=0.20.1` + Fabric API (`0.170.1+26.4.1`)
- **Java**: `25`
- **Environment**: Client-side only
- **Author**: `Peruere666`
- **License**: [LGPL-3.0-or-later](LICENSE) (companion full GPLv3 text in [COPYING](COPYING))

---

## Key Features

- **Zero-Dependency Custom `LpVec3` 48-bit RNG Solver**
  - No external cracking libraries such as `latticg` are required; implements a pure-Java MC 26.4.1 `LpVec3` bidirectional codec, `VanillaDropPhysics` (with the 65536-entry sine lookup table), and a `BigInteger` FP-LLL + bidirectional Schnorr-Euchner sphere-enumeration solver.
  - Combines three per-drop constraints—horizontal radius (`u2`), zero-crossing-safe 4-corner bounding-box angle (`u1`), and vertical velocity difference (`u3 - u4`)—to lock the 48-bit player RNG in just **3** straight-down drops by default, with stray-step gap fallback and automatic retry up to 4–5 drops.
  - Explicit 5-state shadow RNG manager (Unsynced / Solving / Synced / Reverify / Desynced): risk events (sprinting, eating, XP orbs, damage, water) downgrade to `Reverify` instead of guessing step counts.
- **Native Collapsible Enchanting Table Sidebar**
  - Starry-night deep-blue theme rendered with MC 26.4.1's native `GuiGraphicsExtractor`; collapses into a compact `LoF +` badge and prevents accidental cursor-item drops when clicking the sidebar.
  - Augmented tooltips reveal all hidden enchantments for every slot, while ready target slots are highlighted with a pulsing gold/emerald star frame.
- **Zero-False-Positive Live Feasibility Diagnostics**
  - Uses the server-synced `IN_ENCHANTING_TABLE` tag snapshot in pure Java to detect mutually exclusive enchantments, disjoint enchanting-power ranges, and insufficient bookshelves/slots in real time, with cached per-row compatibility previews and a dedicated **Anvil / Treasure only** section.
- **Multi-Threaded Dual-Phase Async Search**
  - Searches future drop counts in parallel (`CHUNK_SIZE = 256`), optionally evaluating **1 low-level pad enchant + drops** (`4d+1` / `4d+2`) combos to significantly reduce the required drops.
- **Survival-Friendly Safe Auto-Drop Automation**
  - Never sends direct inventory `THROW` clicks; refills the hotbar from the main inventory via `ContainerInput.SWAP` before dropping straight down, and supports multi-batch auto-pickup recycling when carrying fewer junk items than needed.
  - Includes a 24-item default safe junk whitelist and 8-point `DataComponents` protection (custom name, enchantments, stored enchantments, container contents, bundle contents, armor trims, damage, unbreakable).
  - Monitors movement, opened screens, damage, water, sprinting, and desyncs for instant safe abort, restoring your original pitch and hotbar slot afterwards.
  - Client command for whitelist management: `/loomoffate junk add | remove | reset | list`.

---

## Requirements & Installation

1. Install **Minecraft 26.4.1**, **Java 25**, and **Fabric Loader `>=0.20.1`**.
2. Install **Fabric API** for MC 26.4.1 (tested with `0.170.1+26.4.1`).
3. Place `loomoffate-0.1.0.jar` into your `.minecraft/mods/` folder and launch the game.

## Quick Start

1. Carry at least 3 safe junk items (e.g., cobblestone or dirt; editable via the sidebar **Safe Junk** manager or `/loomoffate junk`), stay still, and keep away from XP orbs.
2. Open an enchanting table, place an enchantable item or book inside, and click **Solve Seed**.
3. Once synced, pick desired/excluded enchantments, allowed slots, max drop limit, and whether to enable **Pad** combos, then click **Search**.
4. When a plan is found, click **Auto-Drop**, reopen the table when done, and enchant the highlighted target slot.

---

## Building from Source

Requires **JDK 25**:

```powershell
# Windows (PowerShell)
.\gradlew.bat clean test build
```

```bash
# Linux / macOS
./gradlew clean test build
```

The built JAR is written to `build/libs/loomoffate-0.1.0.jar`. For using a standalone portable JDK 25 without modifying system environment variables, see [README_BUILD.md](README_BUILD.md).

---

## Multiplayer Fair-Play Disclaimer

`LoomOfFate` is a client-side RNG prediction and automation helper. It **does not modify the server or bypass anti-cheat/permission controls**. Before using it on any multiplayer server, confirm that such tools are allowed by the server rules and administrators. Any penalties resulting from rule violations are solely the user's responsibility.

---

## Acknowledgments & Prior Art

Special thanks to the Minecraft technical community and **Earthcomputer** (`EnchantmentCracker` / `clientcommands`) for early public research and documentation of Minecraft's player LCG and `xpSeed` mechanics.

`LoomOfFate` is an **independent clean-room implementation** built for **Minecraft 26.4.1**: it does not copy or derive code from upstream RNG-cracking mods, and it does not depend on third-party solver libraries such as `latticg`.

---

## License

Copyright (c) 2026 `Peruere666`

Licensed under the **GNU Lesser General Public License v3.0 or later (`LGPL-3.0-or-later`)**:
- [LICENSE](LICENSE) — full GNU LGPL v3.0 text
- [COPYING](COPYING) — companion GNU GPL v3.0 text referenced by LGPL v3.0
