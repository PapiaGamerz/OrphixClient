# Code signing ORPHIX (Windows Authenticode)

Windows shows **"Unknown publisher"** for every unsigned program. The fix is a code-signing
certificate issued by a public certificate authority after it has verified who you are.
The signing pipeline is already in this repository; it only needs the certificate.

## What gets signed

`scripts/package-windows.ps1` calls `scripts/sign-windows.ps1`:

1. The app folder before it is zipped: `ORPHIX Launcher.exe` (also the updater and the
   uninstaller: both are the same exe, started with `--uninstall` or by the update helper)
   and every DLL that is not already signed. The Java runtime files from Eclipse Adoptium
   keep their own valid signatures.
2. `ORPHIX-Launcher-Setup.exe` (offline Setup) and `ORPHIX-Client-Setup.exe` (web Setup).

Every file is signed with SHA-256 and an RFC 3161 timestamp
(`/fd SHA256 /tr <server> /td SHA256`) and then checked with `signtool verify /pa`.
The build fails if any signature does not verify.

The auto-updater also checks signatures: once the installed launcher is signed, it only
installs an update whose exe is validly signed by the same publisher.

## What name Windows shows

Windows shows the name **the certificate authority verified**, taken from the certificate.
You cannot choose a different name, and the scripts never fake one.

- **Individual (you as a person):** the CA verifies your ID, and Windows shows **your legal
  name** (as on your ID), not "Papia Gamerz".
- **"Papia Gamerz":** Windows can only show this when "Papia Gamerz" is a **registered
  organisation** (a company or a registered business name) and the CA verifies it with
  business documents.

## Options

| Option | Who | Notes |
|---|---|---|
| **Azure Trusted Signing** (Microsoft) | individuals and organisations | Low monthly cost, no hardware token, key stays in Azure. Check availability for your country. |
| **OV code-signing certificate** (Sectigo, DigiCert, SSL.com, Certum...) | individuals and organisations | Since 2023 the private key must live on a hardware token or a cloud HSM. |
| **EV code-signing certificate** | organisations only | Most trusted, hardware token, needs a registered company. |

A self-signed certificate does **not** remove "Unknown publisher" for other people, so it is
never used for public builds.

**SmartScreen:** signing shows the verified publisher immediately, but SmartScreen's
"Windows protected your PC" warning can continue for a new publisher until enough people have
downloaded the signed file. No setting removes this.

## Turning it on

Give the certificate to the build through environment variables or GitHub repository
secrets. Never commit it to this repository.

- **PFX file:** `ORPHIX_SIGN_PFX` (path) and `ORPHIX_SIGN_PFX_PASSWORD`.
  On GitHub, add the secrets `ORPHIX_SIGN_PFX_BASE64` (the .pfx, base64-encoded) and
  `ORPHIX_SIGN_PFX_PASSWORD`. The release workflow then signs automatically.
- **Hardware token or Windows certificate store:** `ORPHIX_SIGN_THUMBPRINT`.
- **Azure Trusted Signing:** `ORPHIX_TS_DLIB`, `ORPHIX_TS_METADATA` and the Azure
  credentials (`AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_CLIENT_SECRET`).
- Optional: `ORPHIX_TIMESTAMP_URL` (default `http://timestamp.digicert.com`), and
  `ORPHIX_REQUIRE_SIGNING=1` to fail instead of building unsigned.

To check a signed file: right-click → Properties → **Digital Signatures**, or run
`signtool verify /pa /v "ORPHIX-Launcher-Setup.exe"`.
