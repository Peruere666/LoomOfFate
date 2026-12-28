# LoomOfFate（命运的织机）多版本构建说明

本仓库统一管理 **1 个共享核心库（`core/`）+ 6 个跨全世代版本（5 个 Fabric + 1 个 Forge 1.12.2 0-Mixin）**。

## JDK 与运行环境要求

所有 7 个 Gradle 工程均统一由 **Gradle `9.9.4` + JDK 25** 作为 Runner 启动（满足 Fabric Loom `1.20.2` 与 RetroFuturaGradle `2.0.10` 的字节码要求），各目标版本通过 Gradle `java.toolchain` 自动使用对应 JDK 编译（**无需修改系统全局 `JAVA_HOME` 或 `PATH`**）：

| 目标模块 | 所需编译 JDK Toolchain |
| :--- | :---: |
| `core/` | JDK 8（`options.release = 8`） |
| `versions/fabric-26.4.1/` | JDK 25 |
| `versions/fabric-1.21.11/` | JDK 21 |
| `versions/fabric-1.21.4/` | JDK 21 |
| `versions/fabric-1.21.1/` | JDK 21 |
| `versions/fabric-1.20.1/` | JDK 17 |
| `versions/forge-1.12.2/` | JDK 8（`source/target = 1.8`） |

`build-all.ps1` 会自动探测以下常见隔离目录（也可通过环境变量 `LOF_JDK8`、`LOF_JDK17`、`LOF_JDK21`、`LOF_JDK25` 覆盖）：
- `~\.jdks\temurin-8`
- `C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`
- `~\.jdks\temurin-21`
- `~\.jdks\temurin-25`

## 一键全量构建、测试、归档与审计

在仓库根目录执行（Windows PowerShell 5.1，使用 `-ExecutionPolicy Bypass` 无需修改系统策略）：

```powershell
Set-Location "<path-to-LoomOfFate>"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build-all.ps1
```

可选参数：
- `-NoChinaMirrors`：跳过 `gradle/init-mirrors.gradle` 阿里云镜像初始化脚本
- `-Offline`：对所有子工程强制追加 `--offline`
- `-SkipTests`：跳过 JUnit 5 测试以快速打包

## 自动化审计内容

`build-all.ps1` 构建完成后会对 [dist/](dist/) 中全部 6 个 JAR 自动校验：
1. 已内嵌 `:core` 类（`com/loomoffate/rng/DropVelocitySolver.class`）
2. **零** `com/google/gson/` 泄漏
3. 均包含 `LICENSE_*` 与 `COPYING_*`
4. 全部 4 国语言文件（Fabric 为 `.json`，Forge 1.12.2 为自动转换的 `.lang`）与 `common-lang/zh_cn.json` **121 键逐键零差异**
5. `forge-1.12.2` 包内 **0 Mixin**、含 `mcmod.info` / `pack.mcmeta`，并通过 `javap -c` 核验原版调用已正确重混淆为 SRG（`func_*` / `field_*`）
6. 输出每个发行包的字节数与完整 SHA-256 哈希

## 单版本构建备忘

- `versions/fabric-26.4.1/`：原生去混淆版本，离线缓存绑定 `repo.maven.apache.org`，单构建时建议不传 `init-mirrors.gradle` 并使用 `--offline`。
- `versions/fabric-1.21.11` / `1.21.4` / `1.21.1` / `1.20.1` 与 `versions/forge-1.12.2`：传入 `--init-script '..\..\gradle\init-mirrors.gradle'` 可自动挂载 `~/.gradle/lof-maven` 本地缓存与阿里云中央仓库镜像。
- `versions/forge-1.12.2`：发布产物必须取 `reobfJar` 输出的 `loomoffate-0.2.0+mc1.12.2-forge.jar`（切勿使用 `-dev.jar`）。
