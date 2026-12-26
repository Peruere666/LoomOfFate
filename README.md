# LoomOfFate（命运织机）

**简体中文** | [English](README_EN.md) | [Français](README_FR.md) | [Русский](README_RU.md)

> [!NOTE]
> 本项目名称灵感源自《原神》（Genshin Impact）。除简体中文外，其余语言的介绍与本地化文本均由 AI 翻译生成且未经人工复核，如有错漏欢迎提 Issue 或 PR 指正，非常感谢！

面向 **Minecraft Java 26.4.1 (Fabric)** 的纯客户端附魔台 RNG 求解、预测与安全自动丢物助手。

- **Minecraft**: `26.4.1`（原生去混淆 / Unobfuscated）
- **Loader**: Fabric Loader `>=0.20.1` + Fabric API（`0.170.1+26.4.1`）
- **Java**: `25`
- **Environment**: Client-side only（纯客户端）
- **Author**: `Peruere666`
- **License**: [LGPL-3.0-or-later](LICENSE)（配套完整 GPLv3 文本见 [COPYING](COPYING)）

---

## 核心特性

- **零第三方依赖自研 `LpVec3` 48-bit RNG 求解器**
  - 不依赖 `latticg` 等外部破解库；纯 Java 实现 MC 26.4.1 `LpVec3` 双向编解码器、`VanillaDropPhysics`（含 65536 正弦查表）与 `BigInteger` FP-LLL + 双向 Schnorr-Euchner 球枚举求解器。
  - 融合丢物水平半径（`u2`）、四角包围盒跨零安全角度（`u1`）与垂直速度差（`u3 - u4`）三类约束，默认仅需 **3 次**垂直丢物即可锁定 48-bit 玩家随机数状态，并支持游离步回退与自动补丢至 4/5 次。
  - 显式 5 态影子状态机（未同步 / 求解中 / 已同步 / 待复验 / 已失步），遭遇疾跑、进食、经验球、受伤、涉水等风险时仅降级为待复验而不盲猜步数。
- **附魔台原生可折叠交互侧边栏**
  - 采用星夜深蓝主题配色，使用 MC 26.4.1 原生 `GuiGraphicsExtractor` 绘制，支持折叠为紧凑的 `LoF +` 徽章，并防止点击侧边栏时误丢手持物品。
  - 增强 Tooltip 展示槽位全部隐藏词条，命中目标槽位后自动绘制金色/翠绿脉动星标高亮。
- **零假阳性实时可行性诊断**
  - 基于服务端同步的 `IN_ENCHANTING_TABLE` 标签快照，在纯 Java 层实时判定互斥冲突、附魔力区间不交与书架/槽位不足，提供逐行预判缓存，并单独列出「仅铁砧/宝藏」不可直出词条。
- **双相位多线程异步搜索**
  - 按 `CHUNK_SIZE = 256` 分块并行搜索未来丢物步数，支持可选「先垫 1 次低级附魔 + 丢物」（`4d+1` / `4d+2`）组合以显著减少所需丢物次数。
- **生存服友好的安全防误丢自动化**
  - 禁用背包直接 `THROW`，全程通过 `ContainerInput.SWAP` 将主背包安全杂物补给至快捷栏后原地丢弃；支持少杂物分批循环自动捡回续丢。
  - 内置 24 项默认杂物白名单与 8 重贵重物品 `DataComponents` 元数据保护（重命名、附魔、附魔书、容器、收纳袋、纹饰、耐久损伤、无法破坏）。
  - 实时监测位移、开屏、受伤、涉水、疾跑与失步并安全急停，结束时自动恢复原俯仰角与快捷栏槽位。
  - 提供客户端管理指令：`/loomoffate junk add | remove | reset | list`。

---

## 环境要求与安装

1. 安装 **Minecraft 26.4.1**、**Java 25** 与 **Fabric Loader `>=0.20.1`**。
2. 安装对应版本的 **Fabric API**（开发/测试版本：`0.170.1+26.4.1`）。
3. 将 `loomoffate-0.1.0.jar` 放入 `.minecraft/mods/` 目录后启动游戏。

## 快速上手

1. 携带至少 3 件安全杂物（如圆石、泥土等，可在附魔台侧边栏「安全杂物」管理面板或 `/loomoffate junk` 调整白名单），站在远离经验球的位置并保持静止。
2. 打开附魔台，放入可附魔物品或书，点击侧边栏 **「一键求解种子」**。
3. 求解同步后，勾选「想要」/「排除」词条、允许槽位、最大丢物上限与是否开启「垫附魔」，点击 **「搜索目标」**。
4. 命中方案后点击 **「自动丢物推进」**，完成后打开附魔台按脉动星标高亮槽位附魔即可。

---

## 从源码构建

需要 **JDK 25**：

```powershell
# Windows (PowerShell)
.\gradlew.bat clean test build
```

```bash
# Linux / macOS
./gradlew clean test build
```

构建产物位于 `build/libs/loomoffate-0.1.0.jar`。如需指定独立 JDK 25 路径（不修改系统环境变量），请参阅 [README_BUILD.md](README_BUILD.md)。

---

## 多人服务器公平性声明（Multiplayer Fair-Play Disclaimer）

`LoomOfFate` 属于客户端随机数（RNG）预测与自动化辅助工具，**不修改服务端，也不绕过反作弊或网络权限控制**。在多人服务器使用前，请务必确认是否符合该服务器的规则与管理员要求；因违反服务器规定导致的处罚由使用者自行承担。

---

## 致谢与独立实现声明（Acknowledgments & Prior Art）

感谢 Minecraft 技术社区以及 **Earthcomputer**（`EnchantmentCracker` / `clientcommands`）早期对 Minecraft 玩家 LCG 与 `xpSeed` 附魔机制的公开研究与科普。

`LoomOfFate` 为面向 **Minecraft 26.4.1** 的**独立净室实现（clean-room implementation）**：未复制或引用任何上游 RNG 破解 Mod 源码，也不依赖 `latticg` 等第三方求解库。

---

## 开源协议（License）

Copyright (c) 2026 `Peruere666`

本项目采用 **GNU Lesser General Public License v3.0 or later (`LGPL-3.0-or-later`)** 开源：
- [LICENSE](LICENSE) — GNU LGPL v3.0 完整文本
- [COPYING](COPYING) — GNU GPL v3.0 完整伴随文本（LGPL v3.0 附加条款引用）
