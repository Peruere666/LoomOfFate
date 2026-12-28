# LoomOfFate（命运的织机）

**简体中文** | [English](README_EN.md) | [Français](README_FR.md) | [Русский](README_RU.md)

> [!NOTE]
> 本项目名称灵感源自《原神》（Genshin Impact）。除简体中文外，其余语言的介绍与本地化文本均由 AI 翻译生成且未经人工复核，如有错漏欢迎提 Issue 或 PR 指正，非常感谢！

面向 **Minecraft Java 1.12.2 → 26.4.1** 的跨世代纯客户端附魔台 RNG 求解、预测与安全自动丢物助手。

- **作者**：`Peruere666`
- **运行环境**：纯客户端（Client-side only，无需服务端安装）
- **核心架构**：纯 Java 8 共享核心库 `core/` + 4 国语言单一真源 `common-lang/`（121 键）+ 各世代独立适配层 `versions/`
- **开源协议**：[LGPL-3.0-or-later](LICENSE)（配套完整 GPLv3 文本见 [COPYING](COPYING)）

---

## 支持版本矩阵

| Minecraft 版本 | 加载器 | 发行包 | Java | 速度编码 / 三角表 | `xpSeed` 同步 | 关键实现 |
| :--- | :--- | :--- | :---: | :--- | :--- | :--- |
| **26.4.1** | Fabric (`0.170.1+26.4.1`) | `loomoffate-0.2.0+mc26.4.1-fabric.jar` | 25 | `LP_VEC3` + `MODERN_DOUBLE_ROUND` | 低 16 位 | 原生去混淆、`GuiGraphicsExtractor`、延迟 Tooltip |
| **1.21.11** | Fabric (`0.141.7+1.21.11`) | `loomoffate-0.2.0+mc1.21.11-fabric.jar` | 21 | `LP_VEC3` + `MODERN_DOUBLE_TRUNC` | 低 16 位 | 精准匹配 1.21.11 截断版正弦查表、延迟 Tooltip |
| **1.21.4** | Fabric (`0.119.4+1.21.4`) | `loomoffate-0.2.0+mc1.21.4-fabric.jar` | 21 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 低 16 位 | `DataComponents`、即时 Tooltip 分层 |
| **1.21.1** | Fabric (`0.116.19+1.21.1`) | `loomoffate-0.2.0+mc1.21.1-fabric.jar` | 21 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 低 16 位 | `Item.getEnchantmentValue()`、3 参 `Rot` 包 |
| **1.20.1** | Fabric (`0.92.13+1.20.1`) | `loomoffate-0.2.0+mc1.20.1-fabric.jar` | 17 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 低 16 位 | 经典 `Enchantment` 与 NBT 贵重保护 |
| **1.12.2** | **Forge** (`14.23.5.x`) | `loomoffate-0.2.0+mc1.12.2-forge.jar` | 8 | `SHORT_8000` + `CLASSIC_FLOAT_TRUNC` | 低 4 位清零掩码 + 短整型截断 | **0 Mixin 零反射**（Netty 管线嗅探 + Forge 事件 + `ForgeHooks.getEnchantPower`） |

---

## 核心特性

- **零第三方依赖自研 48-bit LCG RNG 求解器**
  - 不依赖 `latticg` 等外部破解库；纯 Java 8 核心完整覆盖 `LP_VEC3` 与 `SHORT_8000` 双向编解码器、`MODERN_DOUBLE_ROUND` / `MODERN_DOUBLE_TRUNC` / `CLASSIC_FLOAT_TRUNC` 三世代正弦查表，以及 `BigInteger` FP-LLL + 双向 Schnorr-Euchner 球枚举求解器。
  - `26.4.1`/`1.21.11` 默认仅需 **3 次**垂直丢物，`1.12.2`–`1.21.4` 默认 **4 次**即可锁定 48-bit 玩家随机数状态，并支持自动补丢至 5–6 次。
  - 显式 5 态影子状态机（未同步 / 求解中 / 已同步 / 待复验 / 已失步），遭遇疾跑、进食、经验球、受伤、涉水等风险时仅降级为待复验而不盲猜步数。
- **附魔台原生可折叠交互侧边栏**
  - 采用星夜深蓝主题配色，支持折叠为紧凑的 `LoF +` 徽章，防止点击侧边栏时误丢手持物品。
  - 增强 Tooltip 展示槽位全部隐藏词条，命中目标槽位后自动绘制金色/翠绿脉动星标高亮。
- **零假阳性实时可行性诊断**
  - 在纯 Java 核心实时判定互斥冲突、附魔力区间不交与书架/槽位不足，支持逐级费用数组（精准对齐 `1.12.2` / `1.20.1`），并单独列出「仅铁砧/宝藏」不可直出词条。
- **双相位多线程异步搜索**
  - 分块并行搜索未来丢物步数，支持可选「先垫 1 次低级附魔 + 丢物」（`4d+1` / `4d+2`）组合显著减少所需丢物次数。
- **生存服友好的安全防误丢自动化**
  - 全程通过 `SWAP` 将主背包安全杂物补给至快捷栏后原地丢弃；支持少杂物分批循环自动捡回续丢。
  - 内置现代（24 项）与 `1.12.2` 扁平化前（15 项）默认安全杂物白名单，以及重命名、附魔、附魔书、容器、耐久损伤、无法破坏等贵重物品保护。
  - 实时监测位移、开屏、受伤、涉水、疾跑与失步并安全急停，结束时自动恢复原俯仰角与快捷栏槽位。
  - 提供客户端快捷指令：`/loomoffate junk add | remove | reset | list`。

---

## 目录结构

- `core/`：纯 Java 8 共享核心库（零 MC / Fabric / Forge / Gson 运行时依赖）
- `common-lang/`：4 国语言单一真源（`zh_cn.json`、`en_us.json`、`fr_fr.json`、`ru_ru.json`，各 121 键；`1.12.2` 构建时自动转为 `.lang`）
- `versions/`：6 个目标版本的薄适配层（`fabric-26.4.1`、`fabric-1.21.11`、`fabric-1.21.4`、`fabric-1.21.1`、`fabric-1.20.1`、`forge-1.12.2`）
- `gradle/init-mirrors.gradle`：统一镜像与本地缓存初始化脚本
- `build-all.ps1`：一键全量构建、测试、归档与 6 包审计脚本
- `dist/`：经审计归档的 6 个发行 JAR

---

## 快速上手与构建

1. 从 [GitHub Releases](https://github.com/Peruere666/LoomOfFate/releases) 选择对应 Minecraft 版本与加载器的 JAR 放入 `.minecraft/mods/`（Fabric 版本需安装对应版本 Fabric API；`1.12.2` Forge 版为纯单端 0-Mixin Mod，无需前置）。
2. 携带至少 3–4 件安全杂物，站在远离经验球的位置并保持静止。
3. 打开附魔台，放入可附魔物品或书，点击 **「一键求解种子」**。
4. 同步完成后勾选想要/排除词条与槽位，点击 **「搜索目标」**，命中后点击 **「自动丢物推进」** 即可。

从源码一键构建全部 6 个版本并校验，请参阅 [README_BUILD.md](README_BUILD.md)。

---

## 多人服务器公平性声明（Multiplayer Fair-Play Disclaimer）

`LoomOfFate` 属于客户端随机数（RNG）预测与自动化辅助工具，**不修改服务端，也不绕过反作弊或网络权限控制**。在多人服务器使用前，请务必确认是否符合该服务器的规则与管理员要求；因违反服务器规定导致的处罚由使用者自行承担。

---

## 致谢与独立实现声明（Acknowledgments & Prior Art）

感谢 Minecraft 技术社区以及 **Earthcomputer**（`EnchantmentCracker` / `clientcommands`）早期对 Minecraft 玩家 LCG 与 `xpSeed` 附魔机制的公开研究与科普。

`LoomOfFate` 为**独立净室实现（clean-room implementation）**：未复制或引用任何上游 RNG 破解 Mod 源码，也不依赖 `latticg` 等第三方求解库。

---

## 开源协议（License）

Copyright (c) 2026 `Peruere666`

本项目采用 **GNU Lesser General Public License v3.0 or later (`LGPL-3.0-or-later`)** 开源：
- [LICENSE](LICENSE) — GNU LGPL v3.0 完整文本
- [COPYING](COPYING) — GNU GPL v3.0 完整伴随文本（LGPL v3.0 附加条款引用）
