# Deploys the ORPHIX backend to Cloudflare.
#
# Run this file instead of typing wrangler commands. wrangler does not need to be installed:
# npx fetches it, which is why "wrangler" on its own says "not recognized".
#
#   cd orphix-backend\cloudflare
#   .\deploy.ps1

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

Write-Host ""
Write-Host "ORPHIX backend -> Cloudflare" -ForegroundColor Magenta
Write-Host "Running from $PSScriptRoot"
Write-Host ""

# 1. Node, which npx comes with.
try {
    $nodeVersion = (node --version)
    Write-Host "Node $nodeVersion found." -ForegroundColor Green
} catch {
    Write-Host "Node.js is not installed. Install it from https://nodejs.org and run this again." -ForegroundColor Red
    exit 1
}

# 2. Sign in. This opens a browser; it is the one step that needs your Cloudflare account.
Write-Host ""
Write-Host "Step 1/4  Signing in to Cloudflare (a browser window opens)..." -ForegroundColor Cyan
npx --yes wrangler login
if ($LASTEXITCODE -ne 0) { Write-Host "Sign-in failed." -ForegroundColor Red; exit 1 }

# 3. The KV namespace holds accounts, sessions and cape grants.
Write-Host ""
Write-Host "Step 2/4  Creating the KV namespace..." -ForegroundColor Cyan
$kvOutput = npx --yes wrangler kv namespace create ORPHIX_KV 2>&1 | Out-String
Write-Host $kvOutput

# wrangler prints the id in the block it tells you to paste; pull it out rather than making
# you copy it by hand.
$kvId = $null
if ($kvOutput -match 'id\s*=\s*"([a-f0-9]{32})"') { $kvId = $Matches[1] }
elseif ($kvOutput -match '"id":\s*"([a-f0-9]{32})"') { $kvId = $Matches[1] }

if ($kvId) {
    Write-Host "KV namespace id: $kvId" -ForegroundColor Green
    $toml = Get-Content wrangler.toml -Raw
    $toml = $toml -replace 'id = "PASTE_THE_ID_FROM_wrangler_kv_namespace_create"', "id = `"$kvId`""
    Set-Content wrangler.toml -Value $toml -Encoding utf8 -NoNewline
    Write-Host "wrangler.toml updated." -ForegroundColor Green
} else {
    Write-Host "Could not read the id automatically." -ForegroundColor Yellow
    Write-Host "If the namespace already exists that is fine - check wrangler.toml has a real id." -ForegroundColor Yellow
}

# 4. The Discord client secret. Stored by Cloudflare, never written into any file here.
Write-Host ""
Write-Host "Step 3/4  Setting the Discord client secret." -ForegroundColor Cyan
Write-Host "Paste the DISCORD_CLIENT_SECRET value from your .env when asked."
Write-Host "It is sent straight to Cloudflare and is not saved on this machine."
npx --yes wrangler secret put DISCORD_CLIENT_SECRET
if ($LASTEXITCODE -ne 0) { Write-Host "Setting the secret failed." -ForegroundColor Red; exit 1 }

# 5. Deploy.
Write-Host ""
Write-Host "Step 4/4  Deploying..." -ForegroundColor Cyan
npx --yes wrangler deploy
if ($LASTEXITCODE -ne 0) { Write-Host "Deploy failed." -ForegroundColor Red; exit 1 }

# 6. Prove it, rather than assuming it worked.
Write-Host ""
Write-Host "Checking https://orphix.bond/v1/health ..." -ForegroundColor Cyan
Start-Sleep -Seconds 5
try {
    $health = Invoke-WebRequest -Uri "https://orphix.bond/v1/health" -UseBasicParsing -TimeoutSec 30
    if ($health.StatusCode -eq 200) {
        Write-Host ""
        Write-Host "HTTP 200  $($health.Content)" -ForegroundColor Green
        Write-Host "The backend is live. Connect to Discord will now work in the launcher." -ForegroundColor Green
    } else {
        Write-Host "Unexpected status $($health.StatusCode)." -ForegroundColor Yellow
    }
} catch {
    Write-Host "Could not reach it yet: $($_.Exception.Message)" -ForegroundColor Yellow
    Write-Host "Cloudflare routes can take a minute. Try again:" -ForegroundColor Yellow
    Write-Host "  curl https://orphix.bond/v1/health"
}

Write-Host ""
Write-Host "One thing left, in the Discord developer portal:" -ForegroundColor Magenta
Write-Host "  OAuth2 -> Redirects -> add exactly:"
Write-Host "  https://orphix.bond/v1/auth/discord/callback"
Write-Host ""
