# LoomOfFate

[简体中文](README.md) | **English** | [Français](README_FR.md) | [Русский](README_RU.md)

> [!NOTE]
> The name of this project is inspired by *Genshin Impact*. All documentation and localization outside Simplified Chinese were translated by AI without human review—if you spot any errors or awkward phrasing, feedback and corrections are very welcome. Thank you!

A cross-generation, client-side enchantment table RNG solver, predictor, and safe auto-drop helper for **Minecraft Java 1.12.2 → 26.4.1**.

- **Author**: `Peruere666`
- **Environment**: Client-side only (no server installation required)
- **Architecture**: Shared pure-Java 8 `core/` library + 4-language single source of truth `common-lang/` (121 keys) + thin per-version adapters in `versions/`
- **License**: [LGPL-3.0-or-later](LICENSE) (companion full GPLv3 text in [COPYING](COPYING))

---

## Supported Version Matrix

| Minecraft | Loader | Release JAR | Java | Velocity / Trig Mode | `xpSeed` Sync | Highlights |
| :--- | :--- | :--- | :---: | :--- | :--- | :--- |
| **26.4.1** | Fabric (`0.170.1+26.4.1`) | `loomoffate-0.2.0+mc26.4.1-fabric.jar` | 25 | `LP_VEC3` + `MODERN_DOUBLE_ROUND` | Low 16 bits | Unobfuscated, `GuiGraphicsExtractor`, deferred tooltips |
| **1.21.11** | Fabric (`0.141.7+1.21.11`) | `loomoffate-0.2.0+mc1.21.11-fabric.jar` | 21 | `LP_VEC3` + `MODERN_DOUBLE_TRUNC` | Low 16 bits | Matches 1.21.11 truncated double sine table, deferred tooltips |
| **1.21.4** | Fabric (`0.119.4+1.21.4`) | `loomoffate-0.2.0+mc1.21.4-fabric.jar` | 21 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | Low 16 bits | `DataComponents`, immediate tooltip layering |
| **1.21.1** | Fabric (`0.116.19+1.21.1`) | `loomoffate-0.2.0+mc1.21.1-fabric.jar` | 21 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | Low 16 bits | `Item.getEnchantmentValue()`, 3-arg `Rot` packet |
| **1.20.1** | Fabric (`0.92.13+1.20.1`) | `loomoffate-0.2.0+mc1.20.1-fabric.jar` | 17 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | Low 16 bits | Classic `Enchantment` & NBT value protection |
| **1.12.2** | **Forge** (`14.23.5.x`) | `loomoffate-0.2.0+mc1.12.2-forge.jar` | 8 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | Masked low-4 zero + short truncation | **0-Mixin, 0-reflection** (Netty pipeline sniffer + Forge events + `ForgeHooks.getEnchantPower`) |

---

## Key Features

- **Zero-Dependency Custom 48-bit LCG RNG Solver**: Pure-Java 8 implementation supporting both `LP_VEC3` and `SHORT_8000` codecs, all three vanilla trig tables (`MODERN_DOUBLE_ROUND`, `MODERN_DOUBLE_TRUNC`, `CLASSIC_FLOAT_TRUNC`), and `BigInteger` FP-LLL + bidirectional Schnorr-Euchner enumeration. Locks the RNG in **3** drops on `26.4.1`/`1.21.11` or **4** drops on `1.12.2`–`1.21.4` by default (auto-retrying up to 5–6 drops).
- **Explicit 5-State Shadow RNG Tracker**: Risk events (sprinting, eating, XP orbs, damage, water) downgrade status to `Reverify` rather than guessing steps.
- **Collapsible Starry-Night Sidebar & Full Tooltips**: Shows all hidden enchantments on hover, highlights ready target slots with a pulsing gold/emerald star frame, and prevents accidental cursor-item drops.
- **Zero-False-Positive Live Diagnostics**: Detects mutually exclusive enchantments, disjoint power ranges, and insufficient bookshelves in real time (supporting explicit per-level cost tables for `1.12.2` / `1.20.1`), plus a dedicated **Anvil / Treasure only** section.
- **Multi-Threaded Dual-Phase Async Search & Safe Auto-Drop**: Parallel search with optional 1-pad-enchant combo (`4d+1`/`4d+2`), `SWAP`-only hotbar refill, multi-batch auto-recycling, modern (24) & legacy 1.12.2 (15) safe-junk defaults, metadata protection, instant hazard abort, and `/loomoffate junk add | remove | reset | list`.

---

## Repository Layout

- `core/`: Shared pure-Java 8 library (zero MC / Fabric / Forge / Gson runtime dependencies)
- `common-lang/`: 4-language single source of truth (`zh_cn`, `en_us`, `fr_fr`, `ru_ru`, 121 keys each; auto-converted to `.lang` for `1.12.2`)
- `versions/`: Thin adapter modules for all 6 supported MC versions
- `gradle/init-mirrors.gradle`: Unified mirror & local Maven cache init script
- `build-all.ps1`: One-click build, test, archive, and 6-JAR audit script
- `dist/`: Verified release JARs

---

## Quick Start & Building

1. Drop the matching JAR from [GitHub Releases](https://github.com/Peruere666/LoomOfFate/releases) into `.minecraft/mods/` (Fabric builds require the matching Fabric API; Forge `1.12.2` is standalone with 0 Mixins).
2. Carry at least 3–4 safe junk items, stay still away from XP orbs, open an enchanting table, and click **Solve Seed**.
3. Pick desired/excluded enchantments, click **Search**, then **Auto-Drop** when a plan is found.

For building all 6 versions from source via `build-all.ps1`, see [README_BUILD.md](README_BUILD.md).

---

## Multiplayer Fair-Play Disclaimer

`LoomOfFate` is a client-side RNG prediction and automation helper. It **does not modify the server or bypass anti-cheat/permission controls**. Before using it on any multiplayer server, confirm that such tools are allowed by the server rules and administrators. Any penalties resulting from rule violations are solely the user's responsibility.

---

## Acknowledgments & Prior Art

Special thanks to the Minecraft technical community and **Earthcomputer** (`EnchantmentCracker` / `clientcommands`) for early public research and documentation of Minecraft's player LCG and `xpSeed` mechanics.

`LoomOfFate` is an **independent clean-room implementation**: it does not copy or derive code from upstream RNG-cracking mods, and it does not depend on third-party solver libraries such as `latticg`.

---

## License

Copyright (c) 2026 `Peruere666`

Licensed under the **GNU Lesser General Public License v3.0 or later (`LGPL-3.0-or-later`)**:
- [LICENSE](LICENSE) — full GNU LGPL v3.0 text
- [COPYING](COPYING) — companion GNU GPL v3.0 text referenced by LGPL v3.0
