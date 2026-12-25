#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage: verify_apk_release.sh <apk_path> [options]

Options:
  --expected-package <id>         Expected Android applicationId (default: com.veil.privacy)
  --expected-version-name <ver>   Expected versionName (must be SemVer MAJOR.MINOR.PATCH)
  --expected-version-code <code>  Expected versionCode (integer)
  --min-version-code <code>       Require versionCode strictly greater than <code>
  --allow-equal-version-code      Allow versionCode equal to --min-version-code
  --expected-cert-sha256 <hex>    Require signing cert SHA-256 to match (colons/case ignored)
  --previous-apk <path>           Compare package ID, versionCode, and cert SHA-256 against previous APK
  --allow-debug-cert              Allow CN=Android Debug certificate (for local dry runs only)
  --github-env <path>             Write verified APK_SHA256, CERT_SHA256, APK_VERSION_NAME, APK_VERSION_CODE
EOF
}

if [ $# -lt 1 ]; then
  usage >&2
  exit 1
fi

APK_PATH="$1"
shift

EXPECTED_PACKAGE="com.veil.privacy"
EXPECTED_VERSION_NAME=""
EXPECTED_VERSION_CODE=""
MIN_VERSION_CODE=""
ALLOW_EQUAL_CODE=0
EXPECTED_CERT_SHA256=""
PREVIOUS_APK=""
ALLOW_DEBUG_CERT=0
GITHUB_ENV_OUT=""

while [ $# -gt 0 ]; do
  case "$1" in
    --expected-package) EXPECTED_PACKAGE="$2"; shift 2 ;;
    --expected-version-name) EXPECTED_VERSION_NAME="$2"; shift 2 ;;
    --expected-version-code) EXPECTED_VERSION_CODE="$2"; shift 2 ;;
    --min-version-code) MIN_VERSION_CODE="$2"; shift 2 ;;
    --allow-equal-version-code) ALLOW_EQUAL_CODE=1; shift ;;
    --expected-cert-sha256) EXPECTED_CERT_SHA256="$2"; shift 2 ;;
    --previous-apk) PREVIOUS_APK="$2"; shift 2 ;;
    --allow-debug-cert) ALLOW_DEBUG_CERT=1; shift ;;
    --github-env) GITHUB_ENV_OUT="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1" >&2; usage >&2; exit 1 ;;
  esac
done

if [ ! -s "$APK_PATH" ]; then
  echo "ERROR: APK file not found or empty: $APK_PATH" >&2
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
find_build_tool() {
  local name="$1"
  if command -v "$name" >/dev/null 2>&1; then
    command -v "$name"
    return 0
  fi
  if [ -n "$SDK_ROOT" ] && [ -d "$SDK_ROOT/build-tools" ]; then
    local found
    found="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name "$name" | sort -V | tail -n 1)"
    if [ -n "$found" ]; then
      echo "$found"
      return 0
    fi
  fi
  echo "ERROR: Android build tool not found: $name" >&2
  exit 1
}

APKSIGNER="$(find_build_tool apksigner)"
AAPT2="$(find_build_tool aapt2)"

normalize_hex() {
  printf '%s' "$1" | tr -d '[:space:]:' | tr '[:upper:]' '[:lower:]'
}

parse_badging() {
  local apk="$1"
  "$AAPT2" dump badging "$apk"
}

get_cert_field() {
  local verify_out="$1"
  local field="$2"
  printf '%s\n' "$verify_out" | sed -n "s/^Signer #1 certificate ${field}: //p" | head -n 1
}

BADGING="$(parse_badging "$APK_PATH")"
PKG_LINE="$(printf '%s\n' "$BADGING" | grep -m 1 '^package: ')"
PKG_NAME="$(printf '%s\n' "$PKG_LINE" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
VERSION_CODE="$(printf '%s\n' "$PKG_LINE" | sed -n "s/.* versionCode='\([^']*\)'.*/\1/p")"
VERSION_NAME="$(printf '%s\n' "$PKG_LINE" | sed -n "s/.* versionName='\([^']*\)'.*/\1/p")"
MIN_SDK="$(printf '%s\n' "$BADGING" | sed -n "s/^\(minSdkVersion\|sdkVersion\):'\([^']*\)'.*/\2/p" | head -n 1)"
TARGET_SDK="$(printf '%s\n' "$BADGING" | sed -n "s/^targetSdkVersion:'\([^']*\)'.*/\1/p" | head -n 1)"

VERIFY_OUT="$("$APKSIGNER" verify --verbose --print-certs "$APK_PATH")"
SIGNER_DN="$(get_cert_field "$VERIFY_OUT" "DN")"
CERT_SHA256="$(normalize_hex "$(get_cert_field "$VERIFY_OUT" "SHA-256 digest")")"
APK_SHA256="$(sha256sum "$APK_PATH" | awk '{print $1}')"

if [ -z "$PKG_NAME" ] || [ -z "$VERSION_CODE" ] || [ -z "$VERSION_NAME" ] || [ -z "$CERT_SHA256" ]; then
  echo "ERROR: Failed to parse APK metadata or certificate details." >&2
  exit 1
fi

echo "=== APK Verification ==="
echo "File:          $APK_PATH"
echo "Package ID:    $PKG_NAME"
echo "Version:       $VERSION_NAME (versionCode=$VERSION_CODE)"
echo "SDK:           minSdk=$MIN_SDK targetSdk=$TARGET_SDK"
echo "APK SHA-256:   $APK_SHA256"
echo "Signer DN:     $SIGNER_DN"
echo "Cert SHA-256:  $CERT_SHA256"
printf '%s\n' "$VERIFY_OUT" | grep -E '^Verified using v[0-9]' || true

FAILED=0

if [ "$PKG_NAME" != "$EXPECTED_PACKAGE" ]; then
  echo "FAIL: Package ID mismatch (expected '$EXPECTED_PACKAGE', got '$PKG_NAME')" >&2
  FAILED=1
fi

if ! [[ "$VERSION_NAME" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "FAIL: versionName '$VERSION_NAME' does not follow SemVer MAJOR.MINOR.PATCH" >&2
  FAILED=1
fi

if [ -n "$EXPECTED_VERSION_NAME" ] && [ "$VERSION_NAME" != "$EXPECTED_VERSION_NAME" ]; then
  echo "FAIL: versionName mismatch (expected '$EXPECTED_VERSION_NAME', got '$VERSION_NAME')" >&2
  FAILED=1
fi

if [ -n "$EXPECTED_VERSION_CODE" ] && [ "$VERSION_CODE" != "$EXPECTED_VERSION_CODE" ]; then
  echo "FAIL: versionCode mismatch (expected '$EXPECTED_VERSION_CODE', got '$VERSION_CODE')" >&2
  FAILED=1
fi

if [ -n "$MIN_VERSION_CODE" ]; then
  if [ "$ALLOW_EQUAL_CODE" -eq 1 ]; then
    if [ "$VERSION_CODE" -lt "$MIN_VERSION_CODE" ]; then
      echo "FAIL: versionCode $VERSION_CODE is lower than minimum $MIN_VERSION_CODE" >&2
      FAILED=1
    fi
  else
    if [ "$VERSION_CODE" -le "$MIN_VERSION_CODE" ]; then
      echo "FAIL: versionCode $VERSION_CODE must be strictly greater than previous versionCode $MIN_VERSION_CODE" >&2
      FAILED=1
    fi
  fi
fi

if [ "$ALLOW_DEBUG_CERT" -eq 0 ] && [[ "$SIGNER_DN" == *"CN=Android Debug"* ]]; then
  echo "FAIL: APK is signed with a debug certificate ($SIGNER_DN). Refusing to treat as production release." >&2
  FAILED=1
fi

if [ -n "$EXPECTED_CERT_SHA256" ]; then
  NORM_EXPECTED="$(normalize_hex "$EXPECTED_CERT_SHA256")"
  if [ "$CERT_SHA256" != "$NORM_EXPECTED" ]; then
    echo "FAIL: Signing certificate SHA-256 mismatch!" >&2
    echo "  expected: $NORM_EXPECTED" >&2
    echo "  actual:   $CERT_SHA256" >&2
    FAILED=1
  else
    echo "OK: Signing certificate matches pinned SHA-256."
  fi
fi

if [ -n "$PREVIOUS_APK" ]; then
  if [ ! -s "$PREVIOUS_APK" ]; then
    echo "FAIL: Previous APK not found: $PREVIOUS_APK" >&2
    FAILED=1
  else
    PREV_BADGING="$(parse_badging "$PREVIOUS_APK")"
    PREV_PKG_LINE="$(printf '%s\n' "$PREV_BADGING" | grep -m 1 '^package: ')"
    PREV_PKG="$(printf '%s\n' "$PREV_PKG_LINE" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
    PREV_CODE="$(printf '%s\n' "$PREV_PKG_LINE" | sed -n "s/.* versionCode='\([^']*\)'.*/\1/p")"
    PREV_VER="$(printf '%s\n' "$PREV_PKG_LINE" | sed -n "s/.* versionName='\([^']*\)'.*/\1/p")"
    PREV_VERIFY="$("$APKSIGNER" verify --print-certs "$PREVIOUS_APK")"
    PREV_CERT="$(normalize_hex "$(get_cert_field "$PREV_VERIFY" "SHA-256 digest")")"

    echo "--- Upgrade Compatibility vs $PREVIOUS_APK ---"
    echo "Previous:      $PREV_PKG $PREV_VER (versionCode=$PREV_CODE)"
    echo "Prev Cert:     $PREV_CERT"

    if [ "$PREV_PKG" != "$PKG_NAME" ]; then
      echo "FAIL: Package ID changed ($PREV_PKG -> $PKG_NAME); cannot update in place." >&2
      FAILED=1
    fi
    if [ "$PREV_CERT" != "$CERT_SHA256" ]; then
      echo "FAIL: Signing certificate changed; Android will reject in-place upgrade (INSTALL_FAILED_UPDATE_INCOMPATIBLE)." >&2
      FAILED=1
    else
      echo "OK: Signing certificate matches previous APK."
    fi
    if [ "$VERSION_CODE" -le "$PREV_CODE" ]; then
      echo "FAIL: versionCode did not increase ($PREV_CODE -> $VERSION_CODE); Android will reject downgrade/same-code update." >&2
      FAILED=1
    else
      echo "OK: versionCode increased ($PREV_CODE -> $VERSION_CODE)."
    fi
  fi
fi

if [ -n "$GITHUB_ENV_OUT" ]; then
  {
    echo "APK_SHA256=$APK_SHA256"
    echo "CERT_SHA256=$CERT_SHA256"
    echo "APK_VERSION_NAME=$VERSION_NAME"
    echo "APK_VERSION_CODE=$VERSION_CODE"
    echo "APK_SIGNER_DN=$SIGNER_DN"
  } >> "$GITHUB_ENV_OUT"
fi

if [ "$FAILED" -ne 0 ]; then
  exit 1
fi

echo "RESULT: PASS"
