[CmdletBinding()]
param(
    [switch]$NoChinaMirrors,
    [switch]$SkipTests,
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'
$RepoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$DistDir = Join-Path $RepoRoot 'dist'
$CommonLangDir = Join-Path $RepoRoot 'common-lang'
$InitScript = Join-Path $RepoRoot 'gradle\init-mirrors.gradle'

function Find-JdkPath {
    param([string[]]$Candidates)
    foreach ($c in $Candidates) {
        if ($c -and (Test-Path (Join-Path $c 'bin\javac.exe'))) {
            return $c
        }
    }
    return $null
}

$Jdk8  = Find-JdkPath @($env:LOF_JDK8,  "$env:USERPROFILE\.jdks\temurin-8",  'C:\Program Files\Eclipse Adoptium\jdk-8*')
$Jdk17 = Find-JdkPath @($env:LOF_JDK17, 'C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot', "$env:USERPROFILE\.jdks\temurin-17")
$Jdk21 = Find-JdkPath @($env:LOF_JDK21, "$env:USERPROFILE\.jdks\temurin-21", 'C:\Program Files\Eclipse Adoptium\jdk-21*')
$Jdk25 = Find-JdkPath @($env:LOF_JDK25, "$env:USERPROFILE\.jdks\temurin-25")

if (-not $Jdk25) {
    throw 'JDK 25 is required to run Gradle 9.9.4 + Loom 1.20.2 / RFG 2.0.10. Set LOF_JDK25 or install to ~\.jdks\temurin-25.'
}

$InstallPaths = @($Jdk8, $Jdk17, $Jdk21, $Jdk25) | Where-Object { $_ }
$InstallPathsProp = "-Dorg.gradle.java.installations.paths=$($InstallPaths -join ',')"
$JavapExe = Join-Path $Jdk25 'bin\javap.exe'

$SavedJavaHome = $env:JAVA_HOME
$env:JAVA_HOME = $Jdk25

function Invoke-GradleBuild {
    param(
        [string]$ProjectDir,
        [string[]]$Tasks,
        [bool]$UseMirrors = $true,
        [bool]$UseOffline = $false
    )
    Write-Host "`n=== Building $(Split-Path -Leaf $ProjectDir) [$($Tasks -join ' ')] ===" -ForegroundColor Cyan
    $argsList = @()
    $argsList += $Tasks
    if ($UseOffline -or $Offline) {
        $argsList += '--offline'
    }
    if ($UseMirrors -and -not $NoChinaMirrors -and (Test-Path $InitScript)) {
        $argsList += @('--init-script', $InitScript)
    }
    $argsList += @('--no-daemon', $InstallPathsProp)

    Push-Location $ProjectDir
    try {
        & (Join-Path $ProjectDir 'gradlew.bat') @argsList
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle failed in $ProjectDir (exit $LASTEXITCODE)"
        }
    } finally {
        Pop-Location
    }
}

function Read-JsonKeys {
    param([string]$Text)
    $obj = $Text | ConvertFrom-Json
    return @($obj.PSObject.Properties.Name | Sort-Object)
}

function Read-LangKeys {
    param([string]$Text)
    $keys = @()
    foreach ($line in ($Text -split "`r?`n")) {
        $t = $line.Trim()
        if ($t -eq '' -or $t.StartsWith('#')) { continue }
        $idx = $t.IndexOf('=')
        if ($idx -gt 0) {
            $keys += $t.Substring(0, $idx)
        }
    }
    return @($keys | Sort-Object)
}

try {
    New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

    # 1. Build & test shared pure-Java 8 core
    $coreTasks = if ($SkipTests) { @('build', '-x', 'test') } else { @('test', 'build') }
    Invoke-GradleBuild -ProjectDir (Join-Path $RepoRoot 'core') -Tasks $coreTasks

    # 2. Build matrix
    $Targets = @(
        @{ Dir = 'versions\fabric-26.4.1';  Jar = 'loomoffate-0.2.0+mc26.4.1-fabric.jar';  LangExt = 'json'; ExpectMixin = $true;  IsForge112 = $false; UseMirrors = $false; UseOffline = $true  },
        @{ Dir = 'versions\fabric-1.21.11'; Jar = 'loomoffate-0.2.0+mc1.21.11-fabric.jar'; LangExt = 'json'; ExpectMixin = $true;  IsForge112 = $false; UseMirrors = $true;  UseOffline = $false },
        @{ Dir = 'versions\fabric-1.21.4';  Jar = 'loomoffate-0.2.0+mc1.21.4-fabric.jar';  LangExt = 'json'; ExpectMixin = $true;  IsForge112 = $false; UseMirrors = $true;  UseOffline = $false },
        @{ Dir = 'versions\fabric-1.21.1';  Jar = 'loomoffate-0.2.0+mc1.21.1-fabric.jar';  LangExt = 'json'; ExpectMixin = $true;  IsForge112 = $false; UseMirrors = $true;  UseOffline = $false },
        @{ Dir = 'versions\fabric-1.20.1';  Jar = 'loomoffate-0.2.0+mc1.20.1-fabric.jar';  LangExt = 'json'; ExpectMixin = $true;  IsForge112 = $false; UseMirrors = $true;  UseOffline = $false },
        @{ Dir = 'versions\forge-1.12.2';   Jar = 'loomoffate-0.2.0+mc1.12.2-forge.jar';   LangExt = 'lang'; ExpectMixin = $false; IsForge112 = $true;  UseMirrors = $true;  UseOffline = $false }
    )

    foreach ($t in $Targets) {
        $pDir = Join-Path $RepoRoot $t.Dir
        if ($t.IsForge112) {
            $tasks = if ($SkipTests) { @('build', 'reobfJar', '-x', 'test') } else { @('test', 'build', 'reobfJar') }
        } else {
            $tasks = if ($SkipTests) { @('build', '-x', 'test') } else { @('test', 'build') }
        }
        Invoke-GradleBuild -ProjectDir $pDir -Tasks $tasks -UseMirrors $t.UseMirrors -UseOffline $t.UseOffline

        $srcJar = Join-Path $pDir (Join-Path 'build\libs' $t.Jar)
        if (-not (Test-Path $srcJar)) {
            throw "Expected release JAR not found: $srcJar"
        }
        Copy-Item -Force $srcJar (Join-Path $DistDir $t.Jar)
    }

    # 3. Full 6-JAR audit
    Write-Host "`n=== Auditing all 6 release JARs ===" -ForegroundColor Cyan
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $RefLangKeys = Read-JsonKeys (Get-Content -Raw -Encoding UTF8 (Join-Path $CommonLangDir 'zh_cn.json'))
    $LangCodes = @('zh_cn', 'en_us', 'fr_fr', 'ru_ru')
    $Summary = @()

    foreach ($t in $Targets) {
        $jarPath = Join-Path $DistDir $t.Jar
        $zip = [System.IO.Compression.ZipFile]::OpenRead($jarPath)
        try {
            $entries = $zip.Entries.FullName
            $hasCore = $entries -contains 'com/loomoffate/rng/DropVelocitySolver.class'
            $hasGson = (@($entries | Where-Object { $_ -like 'com/google/gson/*' })).Count -gt 0
            $hasMixin = (@($entries | Where-Object { $_ -like '*mixin*' })).Count -gt 0
            $hasLicense = (@($entries | Where-Object { $_ -match '^LICENSE_' })).Count -gt 0
            $hasCopying = (@($entries | Where-Object { $_ -match '^COPYING_' })).Count -gt 0

            if (-not $hasCore) { throw "$($t.Jar): missing bundled :core classes" }
            if ($hasGson) { throw "$($t.Jar): forbidden bundled com/google/gson classes found" }
            if (-not $hasLicense -or -not $hasCopying) { throw "$($t.Jar): missing LICENSE/COPYING" }
            if ($t.IsForge112 -and $hasMixin) { throw "$($t.Jar): expected 0 mixin in Forge 1.12.2" }

            foreach ($code in $LangCodes) {
                $entryPath = "assets/loomoffate/lang/$code.$($t.LangExt)"
                $entry = $zip.GetEntry($entryPath)
                if (-not $entry) { throw "$($t.Jar): missing $entryPath" }
                $sr = New-Object System.IO.StreamReader($entry.Open(), [System.Text.Encoding]::UTF8)
                $raw = $sr.ReadToEnd()
                $sr.Dispose()
                $actualKeys = if ($t.LangExt -eq 'json') { Read-JsonKeys $raw } else { Read-LangKeys $raw }
                $diff = Compare-Object -ReferenceObject $RefLangKeys -DifferenceObject $actualKeys
                if ($diff) {
                    throw "$($t.Jar): lang key mismatch in $entryPath (expected $($RefLangKeys.Count), got $($actualKeys.Count))"
                }
            }

            if ($t.IsForge112) {
                if (-not ($entries -contains 'mcmod.info')) { throw "$($t.Jar): missing mcmod.info" }
                if (-not ($entries -contains 'pack.mcmeta')) { throw "$($t.Jar): missing pack.mcmeta" }
                $srgOut = & $JavapExe -cp $jarPath -c com.loomoffate.enchant.ForgeEnchantmentAdapter com.loomoffate.action.AutoDropExecutor 2>&1
                $srgHits = @($srgOut | Select-String -Pattern '(func_|field_)\d+_[a-zA-Z]+')
                if ($srgHits.Count -eq 0) {
                    throw "$($t.Jar): SRG reobfuscation check failed (no func_/field_ references found)"
                }
            }
        } finally {
            $zip.Dispose()
        }

        $info = Get-Item $jarPath
        $hash = (Get-FileHash -Algorithm SHA256 $jarPath).Hash.ToLowerInvariant()
        $Summary += [PSCustomObject]@{
            File   = $t.Jar
            Bytes  = $info.Length
            Core   = 'OK'
            Lang   = "4x$($RefLangKeys.Count)"
            Gson   = 0
            SHA256 = $hash
        }
    }

    Write-Host "`n=== ALL 6 RELEASE JARS VERIFIED ===" -ForegroundColor Green
    $Summary | Format-Table -AutoSize
} finally {
    $env:JAVA_HOME = $SavedJavaHome
}
