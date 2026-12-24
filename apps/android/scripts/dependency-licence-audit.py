#!/usr/bin/env python3
"""Mechanical dependency-licence audit (RECHECK F2).

Parses the version catalog (gradle/libs.versions.toml) and
the file dependencies in app/build.gradle.kts, maps every
declared dependency to its licence from the curated table
below, and writes DEPENDENCY-LICENCES.md at the repo root.

The audit FAILS (exit 1) when:
  - a declared dependency has no licence mapping (a new
    dependency must be licence-reviewed and added here), or
  - a mapped licence is copyleft (GPL/LGPL/AGPL) — this
    wallet ships zero GPL code (the Upstream licence gate).

Licences are the upstream projects' published licences for
the pinned versions (checked against each project's
repository/Maven metadata when the mapping was added).
Transitive dependencies are not enumerated here; the
direct set is what the build declares and pins.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# coordinate (group:name) -> (licence, note)
LICENCES = {
    "androidx.core:core-ktx": ("Apache-2.0", "AndroidX"),
    "androidx.activity:activity-compose": ("Apache-2.0", "AndroidX"),
    "androidx.compose:compose-bom": ("Apache-2.0", "AndroidX BOM"),
    "androidx.compose.material3:material3": ("Apache-2.0", "AndroidX"),
    "androidx.compose.material:material-icons-extended": ("Apache-2.0", "AndroidX"),
    "androidx.compose.ui:ui": ("Apache-2.0", "AndroidX"),
    "androidx.compose.ui:ui-tooling-preview": ("Apache-2.0", "AndroidX"),
    "androidx.compose.ui:ui-tooling": ("Apache-2.0", "AndroidX, debug only"),
    "androidx.compose.ui:ui-test-junit4": ("Apache-2.0", "AndroidX, androidTest only"),
    "androidx.compose.ui:ui-test-manifest": ("Apache-2.0", "AndroidX, debug only"),
    "io.coil-kt:coil-compose": ("Apache-2.0", "Coil"),
    "org.jetbrains.kotlinx:kotlinx-coroutines-android": ("Apache-2.0", "JetBrains"),
    "org.jetbrains.kotlinx:kotlinx-serialization-json": ("Apache-2.0", "JetBrains"),
    "com.squareup.okhttp3:okhttp": ("Apache-2.0", "Square"),
    "com.squareup.okhttp3:mockwebserver": ("Apache-2.0", "Square, test only"),
    "com.google.protobuf:protobuf-javalite": ("BSD-3-Clause", "Google"),
    "org.bouncycastle:bcprov-jdk18on": ("MIT-style (Bouncy Castle Licence)", "Bouncy Castle"),
    "androidx.room:room-runtime": ("Apache-2.0", "AndroidX"),
    "androidx.room:room-ktx": ("Apache-2.0", "AndroidX"),
    "androidx.room:room-compiler": ("Apache-2.0", "AndroidX, KSP processor"),
    "androidx.room:room-testing": ("Apache-2.0", "AndroidX, androidTest only"),
    "androidx.work:work-runtime-ktx": ("Apache-2.0", "AndroidX"),
    "com.google.zxing:core": ("Apache-2.0", "ZXing"),
    # MIT verified in-tree: THIRD-PARTY-LICENSES.md and the
    # bundled app/src/main/assets/licences/qrcode-kotlin-MIT.txt
    # (LicencesPolicy) carry the upstream MIT text for 4.5.0.
    "io.github.g0dkar:qrcode-kotlin-android": ("MIT", "g0dkar/qrcode-kotlin"),
    "junit:junit": ("EPL-1.0", "JUnit, test only"),
    "org.robolectric:robolectric": ("MIT", "Robolectric, test only"),
    "androidx.test:core": ("Apache-2.0", "AndroidX, test only"),
    "androidx.test.ext:junit": ("Apache-2.0", "AndroidX, androidTest only"),
    "androidx.test:runner": ("Apache-2.0", "AndroidX, androidTest only"),
    "androidx.test.espresso:espresso-core": ("Apache-2.0", "AndroidX, androidTest only"),
    "androidx.biometric:biometric": ("Apache-2.0", "AndroidX"),
    "androidx.fragment:fragment-ktx": ("Apache-2.0", "AndroidX"),
    "androidx.camera:camera-core": ("Apache-2.0", "AndroidX CameraX"),
    "androidx.camera:camera-camera2": ("Apache-2.0", "AndroidX CameraX"),
    "androidx.camera:camera-lifecycle": ("Apache-2.0", "AndroidX CameraX"),
    "androidx.camera:camera-view": ("Apache-2.0", "AndroidX CameraX"),
    "com.google.mlkit:barcode-scanning": (
        "ML Kit Terms of Service (proprietary SDK, on-device)",
        "Google ML Kit — bundled model, no data leaves the device for scanning",
    ),
    "androidx.profileinstaller:profileinstaller": ("Apache-2.0", "AndroidX"),
    # File dependencies (app/libs), built from source, SHA-256 pinned.
    "libs/wallet-core-4.8.4.aar": (
        "Apache-2.0",
        "Trust Wallet Core, built from source (libs/PROVENANCE.md)",
    ),
    "libs/wallet-core-proto-4.8.4.jar": (
        "Apache-2.0",
        "Trust Wallet Core proto, built from source (libs/PROVENANCE.md)",
    ),
}

COPYLEFT = ("GPL", "LGPL", "AGPL")


def catalog_dependencies():
    text = (ROOT / "gradle/libs.versions.toml").read_text()
    # Version keys may be hyphenated (qrcode-kotlin = "4.5.0");
    # \w+ alone dropped those and misreported them BOM-managed.
    versions = dict(re.findall(r'^([\w-]+) = "([^"]+)"', text, re.M))
    deps = []
    for alias, group, name, ref in re.findall(
        r'^([\w-]+) = \{ group = "([^"]+)", name = "([^"]+)"'
        r'(?:, version\.ref = "([^"]+)")? \}',
        text,
        re.M,
    ):
        version = versions.get(ref, "BOM-managed") if ref else "BOM-managed"
        deps.append((f"{group}:{name}", version))
    return deps


def file_dependencies():
    text = (ROOT / "app/build.gradle.kts").read_text()
    return [(path, "pinned file") for path in re.findall(r'files\("([^"]+)"\)', text)]


USAGE = """Usage: python3 scripts/dependency-licence-audit.py [--help]

Parses gradle/libs.versions.toml + app/build.gradle.kts file
dependencies, maps each to its licence, and (re)writes
DEPENDENCY-LICENCES.md at the repo root. Exits 1 on an
unmapped or copyleft dependency. Takes no other arguments:
--help prints this text and writes nothing."""


def main(argv):
    if argv in (["--help"], ["-h"]):
        print(USAGE)
        return 0
    if argv:
        print(f"unknown argument(s): {' '.join(argv)}\n\n{USAGE}", file=sys.stderr)
        return 2
    deps = sorted(set(catalog_dependencies() + file_dependencies()))
    rows = []
    problems = []
    for coordinate, version in deps:
        entry = LICENCES.get(coordinate)
        if entry is None:
            problems.append(f"UNMAPPED dependency (licence review required): {coordinate}")
            rows.append((coordinate, version, "UNKNOWN", ""))
            continue
        licence, note = entry
        if any(token in licence for token in COPYLEFT):
            problems.append(f"COPYLEFT licence not allowed: {coordinate} ({licence})")
        rows.append((coordinate, version, licence, note))

    lines = [
        "# Dependency licence audit",
        "",
        "Generated by `scripts/dependency-licence-audit.py` — do not edit by hand.",
        "Every dependency declared in `gradle/libs.versions.toml` and the file",
        "dependencies in `app/build.gradle.kts`, mapped to its upstream licence.",
        "The audit fails on an unmapped dependency or any copyleft (GPL/LGPL/AGPL)",
        "licence: this wallet ships zero GPL code.",
        "",
        f"Dependencies audited: {len(rows)}",
        "",
        "| Dependency | Version | Licence | Note |",
        "|---|---|---|---|",
    ]
    for coordinate, version, licence, note in rows:
        lines.append(f"| {coordinate} | {version} | {licence} | {note} |")
    lines += [
        "",
        "Result: " + ("FAIL — " + "; ".join(problems) if problems else
                      "PASS — every declared dependency is licence-mapped, none copyleft."),
        "",
    ]
    (ROOT / "DEPENDENCY-LICENCES.md").write_text("\n".join(lines))
    print(f"audited {len(rows)} dependencies -> DEPENDENCY-LICENCES.md")
    if problems:
        for problem in problems:
            print(problem, file=sys.stderr)
        return 1
    print("PASS: all mapped, none copyleft")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
