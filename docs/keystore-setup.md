# Android Release Keystore Setup

> ⚠️ **Never commit your `.jks` file or any passwords to Git.**  
> This guide explains how to generate a keystore and store it safely as GitHub Actions secrets.

## 1. Generate the keystore

Run the following command on your machine (requires JDK installed):

```bash
keytool -genkeypair \
  -alias pakgrab-release \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -keystore pakgrab-release.jks
```

You will be prompted for:
- **Store password** — choose a strong password and save it somewhere secure.
- **Key alias password** — can be the same as the store password.
- **Distinguished Name** — your name, organisation, city, country.

This produces `pakgrab-release.jks`. Keep it in a safe location **off the repository**.

## 2. Encode the keystore as Base64

**Linux / macOS:**
```bash
base64 -w 0 pakgrab-release.jks > pakgrab-release.jks.b64
```

**Windows (PowerShell):**
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('pakgrab-release.jks')) | Set-Content pakgrab-release.jks.b64 -NoNewline
```

## 3. Add GitHub Actions secrets

1. Open your repository on GitHub.
2. Go to **Settings → Secrets and variables → Actions**.
3. Click **New repository secret** and add each of the following:

| Secret name | Value |
|---|---|
| `KEYSTORE_BASE64` | Contents of `pakgrab-release.jks.b64` |
| `KEY_ALIAS` | `pakgrab-release` (or whatever alias you chose) |
| `KEY_PASSWORD` | The key alias password you set |
| `STORE_PASSWORD` | The store password you set |

## 4. How the CI workflow uses them

The `android.yml` workflow (`.github/workflows/android.yml`) does the following on a `v*` tag push:

1. **Decodes** the base64 secret back into a `.jks` file:
   ```bash
   echo "${{secrets.KEYSTORE_BASE64}}" | base64 --decode > app/release.jks
   ```
2. **Passes** the keystore path, alias, and passwords to Gradle as `-P` flags.
3. **Builds** the release APK and **uploads** it as a workflow artifact.

The `.jks` file exists only in the ephemeral runner environment and is discarded after the job.

## 5. Security reminders

- The `.gitignore` already excludes `*.jks` and `*.keystore`.
- Delete `pakgrab-release.jks.b64` after adding the secret.
- Rotate secrets immediately if they are ever exposed.
- Back up your keystore safely — Google Play will refuse an update signed with a different key.
