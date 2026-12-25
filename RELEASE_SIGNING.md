# VEIL Release Signing & Seamless Update Guide

## Current Signing Status (Audited December 2026)

Every publicly available VEIL APK inspected during the release audit is **debug-signed** (`CN=Android Debug, O=Android, C=US`), and **no production-signed APK has ever been published** by `.github/workflows/release.yml`:

| Channel | Version | `versionCode` | Package ID | Signer DN | Signing Cert SHA-256 |
|---|---|---|---|---|---|
| Website Google Drive link (`docs/index.html`) | `4.5.7` | `41` | `com.veil.privacy` | `CN=Android Debug, O=Android, C=US` | `c2c87b0adf24f45eb84d55f81017a58531e91fdf95acff437b78831cc544cbf1` |
| GitHub Release `appkart-latest` (`build-apk.yml`) | `4.5.8` | `42` | `com.veil.privacy` | `CN=Android Debug, O=Android, C=US` | `1285e7b501345b483f71d3744ac61f58bc09bcb0becd40c5c2ed549da57b4fc2` |
| GitHub Release `v4.5.9-rc.1` (prerelease) | `4.5.9` | `43` | `com.veil.privacy` | `CN=Android Debug, O=Android, C=US` | `1285e7b501345b483f71d3744ac61f58bc09bcb0becd40c5c2ed549da57b4fc2` |
| `docs/version.json` (stale manifest) | `4.5.5` | — | — | — | — |

### Why previous release runs failed
- All 10 historical runs of `.github/workflows/release.yml` (Oct 21 – Dec 18, 2026) failed in keystore restoration with `base64: error: invalid input` while decoding `RELEASE_KEYSTORE_BASE64`.
- `RELEASE_KEY_ALIAS` is not currently set in Actions Secrets, so the workflow falls back to `veil-release`.
- The cached debug keystore (`veil-debug-signing-key-v1` in `build-apk.yml`) is **volatile** (GitHub Actions evicts unused caches after 7 days) and is **not** a permanent production release key.

### Update compatibility impact
- Users on the website `4.5.7` APK (`c2c87b0a...`) **cannot** upgrade in place to `4.5.8`/`4.5.9-rc.1` (`1285e7b5...`) or to a newly generated production keystore without one-time reinstall, because Android strictly enforces matching signing certificates (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).
- Once VEIL switches to **one permanent release keystore** backed up offline and pinned via `EXPECTED_SIGNING_CERT_SHA256`, every subsequent release installs directly over the previous release while preserving all user data and settings.

## Maintainer Action Required: Configure the Permanent Release Key

1. **Recover or choose the permanent keystore (do NOT overwrite an existing production key):**
   - If you already hold VEIL's intended permanent `.jks`/`.p12` keystore locally, **reuse it**.
   - Only if you authorize retiring the debug keys and starting a permanent production identity, generate a new keystore on a trusted offline machine:
     ```bash
     keytool -genkeypair -v -keystore "$HOME/veil-release.jks" \
       -alias veil-release -keyalg RSA -keysize 4096 -validity 10000
     ```
   - Keep **at least two offline backups** of the keystore file and both passwords.

2. **Record the public SHA-256 certificate fingerprint (safe to share/pin):**
   ```bash
   keytool -list -v -keystore "$HOME/veil-release.jks" -alias veil-release | grep SHA256
   ```

3. **Encode cleanly and update GitHub Actions Secrets:**
   ```bash
   base64 < "$HOME/veil-release.jks" | tr -d '\n' > "$HOME/veil-release-keystore.base64"
   ```
   Under **Settings → Secrets and variables → Actions → Secrets**, set:
   - `RELEASE_KEYSTORE_BASE64`: exact single-line contents of `veil-release-keystore.base64`
   - `RELEASE_STORE_PASSWORD`: keystore password
   - `RELEASE_KEY_PASSWORD`: key password
   - `RELEASE_KEY_ALIAS`: key alias (e.g. `veil-release`)

   Securely delete `$HOME/veil-release-keystore.base64` afterward.

4. **Pin the certificate fingerprint (prevents accidental key drift forever):**
   Under **Settings → Secrets and variables → Actions → Variables** (not Secrets), add:
   - `EXPECTED_SIGNING_CERT_SHA256`: the lowercase/colon-stripped (or standard colon-separated) public SHA-256 fingerprint from step 2.

## Publishing Every Future Release

1. Update `app/build.gradle.kts`:
   - Keep `applicationId = "com.veil.privacy"` unchanged.
   - Increment `versionCode` strictly above the last released APK (e.g., `43` → `44`).
   - Set `versionName` using Semantic Versioning `MAJOR.MINOR.PATCH` (e.g., `4.5.10`).
2. Commit and push to `main`, then tag and push:
   ```bash
   git tag -a v4.5.10 -m "VEIL 4.5.10"
   git push origin v4.5.10
   ```
3. `.github/workflows/release.yml` will automatically:
   - Validate `versionName` matches the tag and follows SemVer, and check `versionCode` monotonicity.
   - Restore the keystore via `scripts/restore_release_keystore.py` (never logging secrets) and verify the alias and `EXPECTED_SIGNING_CERT_SHA256`.
   - Run `:app:testDebugUnitTest` and build `:app:assembleRelease`.
   - Verify the APK via `scripts/verify_apk_release.sh` (package ID, version, v1/v2/v3 signatures, rejects debug certs, verifies certificate pin).
   - Upload `VEIL-release-apk` workflow artifact + `.sha256` checksum.
   - Publish the GitHub Release and update `docs/VEIL.apk`, `docs/version.json`, and `docs/index.html` download links.
   - Delete the restored keystore from `$RUNNER_TEMP` in an `if: always()` step.

## Local Verification Command

```bash
bash scripts/verify_apk_release.sh app/build/outputs/apk/release/app-release.apk \
  --expected-package com.veil.privacy \
  --expected-version-name 4.5.8 \
  --expected-version-code 42 \
  --expected-cert-sha256 <PINNED_SHA256> \
  --previous-apk <PREVIOUS_RELEASE.apk>
```
