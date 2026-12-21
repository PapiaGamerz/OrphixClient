# Builds the Windows app: "ORPHIX Launcher\ORPHIX Launcher.exe" with its own Java runtime
# (players do not need Java installed), plus ORPHIX-Launcher-<version>-windows.zip and .sha256
# for GitHub Releases (the launcher's auto-updater downloads that zip).
#
#   powershell -ExecutionPolicy Bypass -File scripts\package-windows.ps1 [-Out D:\orphix-dev\dist]
#
# Needs JDK 21+ (with jpackage) and Maven on PATH.
param(
    [string]$Out = (Join-Path $PSScriptRoot '..\dist'),
    # launcher version; defaults to the version in pom.xml
    [string]$Version = ''
)
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..')
$Out = [System.IO.Path]::GetFullPath($Out)
$build = Join-Path $Out 'build'
New-Item -ItemType Directory -Force $Out | Out-Null

[xml]$pom = Get-Content (Join-Path $root 'pom.xml')
$jarVersion = $pom.project.version          # name of the jar Maven builds
$version = if ($Version) { $Version } else { $jarVersion }
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw "Version must look like 2.0.5 (got '$version')" }
Write-Host "ORPHIX Launcher $version"

# 1) fat jar
Push-Location $root
mvn -q package -DskipTests "-Dorphix.buildDir=$build" "-Dorphix.version=$version"
if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }
Pop-Location

$inDir = Join-Path $Out 'input'
if (Test-Path $inDir) { Remove-Item $inDir -Recurse -Force }
New-Item -ItemType Directory $inDir | Out-Null
Copy-Item (Join-Path $build "orphix-client-$jarVersion.jar") $inDir

# 2) app image with a trimmed Java runtime
$appName = 'Orfix Launcher'
$image = Join-Path $Out $appName
if (Test-Path $image) { Remove-Item $image -Recurse -Force }
$modules = 'java.base,java.desktop,java.naming,java.net.http,java.scripting,java.security.jgss,java.sql,' +
           'jdk.httpserver,jdk.jfr,jdk.jsobject,jdk.management,jdk.unsupported,jdk.xml.dom,' +
           'jdk.crypto.ec,jdk.naming.dns,jdk.charsets,jdk.localedata,jdk.zipfs'
jpackage --type app-image `
    --name $appName `
    --app-version $version `
    --vendor 'PapiaGamerzYT' `
    --copyright 'Copyright (c) PapiaGamerzYT' `
    --description 'ORPHIX Launcher for Minecraft' `
    --icon (Join-Path $root 'src\main\packaging\orphix.ico') `
    --input $inDir `
    --main-jar "orphix-client-$jarVersion.jar" `
    --main-class com.papia.Main `
    --add-launcher "ORPHIX Launcher=$(Join-Path $root 'scripts\orphix-compat-launcher.properties')" `
    --add-modules $modules `
    --jlink-options '--strip-debug --no-header-files --no-man-pages --compress=zip-6' `
    --java-options '-Xms64m' `
    --java-options '-XX:+UseSerialGC' `
    --java-options '-XX:TieredStopAtLevel=1' `
    --java-options '-XX:+AutoCreateSharedArchive' `
    --java-options '-XX:SharedArchiveFile=$APPDIR/orphix-launcher.jsa' `
    --java-options '-Dfile.encoding=UTF-8' `
    --dest $Out
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed' }

# 2b) Authenticode signing of the app (launcher exe + unsigned DLLs) before it is zipped.
#     Unsigned when no certificate is configured; see scripts\sign-windows.ps1.
& (Join-Path $PSScriptRoot 'sign-windows.ps1') -Files $image

# 3) zip + checksum for GitHub Releases
$zip = Join-Path $Out "ORPHIX-Launcher-$version-windows.zip"
if (Test-Path $zip) { Remove-Item $zip -Force }
Compress-Archive -Path $image -DestinationPath $zip -CompressionLevel Optimal
$hash = (Get-FileHash $zip -Algorithm SHA256).Hash.ToLower()
"$hash  ORPHIX-Launcher-$version-windows.zip" | Out-File -Encoding ascii "$zip.sha256"

Remove-Item $inDir -Recurse -Force

# 4) ORPHIX-Client-Setup.exe: small web installer (one file) that downloads the newest release
#    zip from GitHub, verifies it and opens the Setup wizard built into ORPHIX Launcher.exe.
#    Compiled with the C# compiler that ships with Windows (.NET Framework 4.x).
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$setup = Join-Path $Out 'ORPHIX-Client-Setup.exe'
& $csc /nologo /target:winexe /optimize+ "/win32icon:$(Join-Path $root 'src\main\packaging\orphix.ico')" "/out:$setup" `
    /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll `
    (Join-Path $root 'scripts\bootstrapper\OrphixSetup.cs')
if ($LASTEXITCODE -ne 0) { throw 'Building ORPHIX-Client-Setup.exe failed' }

# 5) ORPHIX-Launcher-Setup.exe: offline Setup, one file with the whole app inside (like Prism
#    Launcher's Setup.exe). Click it -> install wizard; no zip, no download.
$offline = Join-Path $Out 'ORPHIX-Launcher-Setup.exe'
& $csc /nologo /target:winexe /optimize+ "/win32icon:$(Join-Path $root 'src\main\packaging\orphix.ico')" `
    "/resource:$zip,payload.zip" "/out:$offline" `
    /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll `
    (Join-Path $root 'scripts\bootstrapper\OrphixSetup.cs')
if ($LASTEXITCODE -ne 0) { throw 'Building ORPHIX-Launcher-Setup.exe failed' }

# 6) sign both Setup programs (after the signed app was embedded in the offline Setup)
& (Join-Path $PSScriptRoot 'sign-windows.ps1') -Files $setup, $offline

Write-Host ""
Write-Host "App:  $image\$appName.exe"
Write-Host "Zip:  $zip"
Write-Host "SHA:  $hash"
Write-Host "Offline Setup: $offline  (one file, everything inside)"
Write-Host "Web Setup:     $setup  (small, downloads the newest release)"
