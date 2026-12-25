#!/usr/bin/env python3
"""Safely decode RELEASE_KEYSTORE_BASE64 from the environment without printing secrets.

Supports standard and URL-safe base64, strips whitespace and accidental surrounding
quotes, repairs missing '=' padding, checks keystore container magic bytes (JKS,
JCEKS, or PKCS#12), and writes the decoded keystore with mode 0600.
"""

from __future__ import annotations

import base64
import binascii
import os
import re
import stat
import sys
from pathlib import Path

JKS_MAGIC = b"\xfe\xed\xfe\xed"
JCEKS_MAGIC = b"\xce\xce\xce\xce"
PKCS12_PREFIX = b"\x30"
BASE64_STD_RE = re.compile(r"^[A-Za-z0-9+/=_-]+$")


def fail(message: str) -> None:
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def detect_format(data: bytes) -> str:
    if len(data) < 32:
        return "too-short"
    if data[:4] == JKS_MAGIC:
        return "JKS"
    if data[:4] == JCEKS_MAGIC:
        return "JCEKS"
    # PKCS#12 files are DER-encoded ASN.1 SEQUENCE (tag 0x30).
    if data[:1] == PKCS12_PREFIX and (data[1] & 0x80 or data[1] >= 0x10):
        return "PKCS12"
    return "unknown"


def main() -> None:
    if len(sys.argv) != 2:
        fail("Usage: restore_release_keystore.py <output_keystore_path>")

    output_path = Path(sys.argv[1])
    raw = os.environ.get("RELEASE_KEYSTORE_BASE64", "")
    if not raw.strip():
        fail("Required secret RELEASE_KEYSTORE_BASE64 is missing or empty.")

    # Remove clipboard whitespace/newlines and accidental surrounding quotes.
    cleaned = "".join(raw.split())
    if len(cleaned) >= 2 and cleaned[0] == cleaned[-1] and cleaned[0] in ("'", '"'):
        cleaned = cleaned[1:-1]

    if not cleaned:
        fail("RELEASE_KEYSTORE_BASE64 contained only whitespace or quotes.")

    if not BASE64_STD_RE.match(cleaned):
        bad_chars = sorted({ch for ch in cleaned if not BASE64_STD_RE.match(ch)})
        # Report only character class summary, never secret content.
        has_spaces = any(ch.isspace() for ch in raw)
        has_pem = "BEGIN" in raw or "END" in raw
        hint = (
            " It looks like PEM text or headers were pasted instead of a base64-encoded keystore."
            if has_pem
            else ""
        )
        fail(
            f"RELEASE_KEYSTORE_BASE64 contains {len(bad_chars)} invalid base64 character type(s)"
            f" (input length {len(cleaned)}, contained whitespace={has_spaces}).{hint}"
            " Re-encode the binary .jks/.keystore file with: "
            "base64 < veil-release.jks | tr -d '\\n'"
        )

    # Normalize URL-safe alphabet and restore stripped '=' padding if needed.
    normalized = cleaned.replace("-", "+").replace("_", "/")
    pad = (-len(normalized)) % 4
    if pad == 1:
        fail(
            f"RELEASE_KEYSTORE_BASE64 appears truncated (length {len(cleaned)} mod 4 == 1). "
            "Re-encode and re-paste the complete base64 output."
        )
    if pad:
        normalized += "=" * pad

    try:
        decoded = base64.b64decode(normalized, validate=True)
    except (binascii.Error, ValueError) as exc:
        fail(f"RELEASE_KEYSTORE_BASE64 failed strict base64 decoding ({exc.__class__.__name__}).")

    fmt = detect_format(decoded)
    if fmt in ("too-short", "unknown"):
        fail(
            f"Decoded RELEASE_KEYSTORE_BASE64 ({len(decoded)} bytes) is not a recognized "
            f"JKS, JCEKS, or PKCS#12 keystore (detected format: {fmt}). "
            "Ensure you encoded the actual .jks/.p12 keystore file, not a password, text note, or double-encoded file."
        )

    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_bytes(decoded)
    os.chmod(output_path, stat.S_IRUSR | stat.S_IWUSR)
    print(f"Restored release keystore ({fmt}, {len(decoded)} bytes) to {output_path}")


if __name__ == "__main__":
    main()
