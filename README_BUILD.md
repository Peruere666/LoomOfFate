# LoomOfFate（命运织机）构建说明

本项目针对 **Minecraft Java 26.4.1**（原生去混淆、Java 25）与 **Fabric Loader 0.20.1 / Fabric API 0.170.1+26.4.1 / Fabric Loom 1.20.2**。

## 使用独立 JDK 25 构建（不修改系统环境变量）
如果本机全局 `JAVA_HOME` 仍指向旧版本 JDK，可在当前 PowerShell 会话临时指定 JDK 25 路径：

```powershell
Set-Location "<REPO_DIR>"
$env:JAVA_HOME = "<PATH_TO_JDK_25>"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat clean test build
```

Linux / macOS：

```bash
export JAVA_HOME="<PATH_TO_JDK_25>"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew clean test build
```

## 构建产物
- `build/libs/loomoffate-0.1.0.jar`

## 依赖配置说明
- Minecraft `26.4.1` 为原生去混淆（Unobfuscated）版本，无需配置 Yarn mappings。
- Fabric Loom `1.20.2` 下依赖使用标准 `implementation`（非旧版 `modImplementation`）。
