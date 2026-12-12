# Authenticode-signs ORPHIX Windows files (SHA-256 + RFC 3161 timestamp) and verifies them.
#
#   powershell -File scripts\sign-windows.ps1 -Files <file or folder> [...]
#
# The certificate is never stored in this repository. Pick ONE way to provide it with
# environment variables (GitHub: repository secrets):
#
#   A) PFX file (OV certificate exported with its key)
#        ORPHIX_SIGN_PFX           path to the .pfx file
#        ORPHIX_SIGN_PFX_PASSWORD  its password
#   B) Certificate in the Windows certificate store / hardware token (EV certificates)
#        ORPHIX_SIGN_THUMBPRINT    SHA-1 thumbprint of the certificate
#   C) Azure Trusted Signing (managed signing service, key never leaves Azure)
#        ORPHIX_TS_DLIB            path to Azure.CodeSigning.Dlib.dll
#        ORPHIX_TS_METADATA        path to metadata.json (endpoint, account, certificate profile)
#        + Azure credentials in the environment (AZURE_CLIENT_ID / AZURE_TENANT_ID / AZURE_CLIENT_SECRET)
#
# Optional:
#   ORPHIX_TIMESTAMP_URL     RFC 3161 server (default http://timestamp.digicert.com)
#   ORPHIX_REQUIRE_SIGNING=1 fail instead of producing an unsigned build
#
# Without any of A/B/C the build stays UNSIGNED (Windows shows "Unknown publisher").
param([Parameter(Mandatory = $true)][string[]]$Files)
$ErrorActionPreference = 'Stop'

function Find-SignTool {
    $cmd = Get-Command signtool.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $kits = "${env:ProgramFiles(x86)}\Windows Kits\10\bin"
    if (Test-Path $kits) {
        $found = Get-ChildItem $kits -Recurse -Filter signtool.exe -ErrorAction SilentlyContinue |
            Where-Object { $_.FullName -match '\\x64\\' } | Sort-Object FullName -Descending | Select-Object -First 1
        if ($found) { return $found.FullName }
    }
    return $null
}

$mode = if ($env:ORPHIX_TS_DLIB -and $env:ORPHIX_TS_METADATA) { 'azure' }
        elseif ($env:ORPHIX_SIGN_THUMBPRINT) { 'store' }
        elseif ($env:ORPHIX_SIGN_PFX) { 'pfx' }
        else { $null }

if (-not $mode) {
    $msg = 'No code-signing certificate configured: the build is UNSIGNED (Windows will show "Unknown publisher").'
    if ($env:ORPHIX_REQUIRE_SIGNING -eq '1') { throw $msg }
    Write-Warning $msg
    return
}
$signtool = Find-SignTool
if (-not $signtool) { throw 'signtool.exe not found. Install the Windows SDK (Signing Tools for Desktop Apps).' }
$ts = if ($env:ORPHIX_TIMESTAMP_URL) { $env:ORPHIX_TIMESTAMP_URL } else { 'http://timestamp.digicert.com' }

# every .exe / .dll in the given files and folders
$targets = foreach ($f in $Files) {
    if (Test-Path $f -PathType Container) {
        Get-ChildItem $f -Recurse -File -Include *.exe, *.dll
    } elseif (Test-Path $f) { Get-Item $f }
}
$targets = $targets | Sort-Object FullName -Unique

$common = @('sign', '/fd', 'SHA256', '/tr', $ts, '/td', 'SHA256', '/d', 'ORPHIX Client', '/du', 'https://orphix.bond')
switch ($mode) {
    'pfx'   { $common += @('/f', $env:ORPHIX_SIGN_PFX, '/p', $env:ORPHIX_SIGN_PFX_PASSWORD) }
    'store' { $common += @('/sha1', $env:ORPHIX_SIGN_THUMBPRINT) }
    'azure' { $common += @('/dlib', $env:ORPHIX_TS_DLIB, '/dmdf', $env:ORPHIX_TS_METADATA) }
}

$signed = 0; $kept = 0
foreach ($t in $targets) {
    # third-party files that are already validly signed (e.g. the Java runtime from Eclipse
    # Adoptium) keep their original publisher's signature
    $sig = Get-AuthenticodeSignature $t.FullName
    if ($sig.Status -eq 'Valid' -and $t.Name -ne 'ORPHIX Launcher.exe' -and $t.Name -notlike 'ORPHIX-*') { $kept++; continue }
    & $signtool @common $t.FullName | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "signing failed: $($t.FullName)" }
    $signed++
}

# verification: every file must now carry a valid, timestamped signature
$bad = @()
foreach ($t in $targets) {
    & $signtool verify /pa /q $t.FullName | Out-Null
    if ($LASTEXITCODE -ne 0) { $bad += $t.FullName }
}
if ($bad.Count) { throw "signature verification failed:`n$($bad -join "`n")" }
$main = $targets | Where-Object { $_.Name -like 'ORPHIX*' } | Select-Object -First 1
if ($main) {
    $s = Get-AuthenticodeSignature $main.FullName
    Write-Host "Signed $signed file(s), kept $kept existing signature(s). Publisher: $($s.SignerCertificate.Subject)"
}
