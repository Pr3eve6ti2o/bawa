#!/usr/bin/env python3
"""Check path citations in the current instruction docs.

Iteration 29 (2026-12-16). tools/check-links.py already verifies
Markdown links and verifiable backticked citations across the
whole tree. This checker covers the gap the iteration 28 audit
named: the current instruction docs (the ones a new reader or
agent is told to follow today) must not quietly gain

  - machine-absolute paths (/home/..., ~/workspace/..., /opt/...)
    beyond the allowlisted environment notes below, or
  - backticked repo-root paths (apps/..., docs/..., scripts/...,
    tools/..., registry/..., templates/..., tests/...,
    .github/...) that do not exist.

Historical records (DECISIONS, CREATE-THIS-SPEC, CHANGELOG,
archive) are deliberately out of scope: their citations are
provenance and rot as files move. Every allowlist entry names
why the path is allowed; adding one is a reviewed decision,
not a way to silence the checker.

Run from the repository root: `python3 tools/check-doc-paths.py`.
Exit 0 when clean, 1 listing each failure as file:line: path.
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

CURRENT_DOCS = [
    "README.md",
    "WALLET_BUILDER.md",
    "docs/index.md",
    "docs/BUILD-WITH-PROMPTS.md",
    "docs/WALLET-BUILD-SKILL.md",
    "docs/BALANCE-PROVIDERS.md",
    "docs/CAPABILITY-MAP.md",
    "docs/CREATE-EXAMPLE-WALLET.md",
    "docs/VALUE-PROPOSITION.md",
    "docs/TOOLS.md",
]

# The wallet-builder skill pages are current instruction docs too.
SKILL_DIR = os.path.join(ROOT, "docs", "wallet-build-skill")
if os.path.isdir(SKILL_DIR):
    CURRENT_DOCS += [
        "docs/wallet-build-skill/" + name
        for name in sorted(os.listdir(SKILL_DIR))
        if name.endswith(".md")
    ]

# Machine-absolute path prefixes allowed per file, with the
# reason each is environment documentation, not a requirement
# a reader on another machine must reproduce verbatim.
MACHINE_ALLOWLIST = {
    # Android SDK location on the named build VM, stated as such.
    "docs/BUILD-WITH-PROMPTS.md": ["/home/boxd/Android/Sdk"],
    # Connector and skill locations in the agent environment,
    # plus the skill mining trace kept outside the repo.
    "docs/WALLET-BUILD-SKILL.md": [
        "/opt/hatch/connectors/",
        "/opt/muse/skills/",
        "~/workspace/custom-connectors/",
        "~/workspace/bawa-wallet-build-skill",
        # Node 22 toolchain location on the named build VM.
        "/home/boxd/node22",
    ],
    # Dated lane provenance for a past external review.
    "docs/CAPABILITY-MAP.md": ["/home/boxd/workspace/bawa-dx/"],
    # The tools page documents this machine's installs by design.
    "docs/TOOLS.md": ["/home/boxd/"],
    "docs/wallet-build-skill/process.md": ["/home/boxd/Android/Sdk"],
    "docs/wallet-build-skill/status.md": ["/home/boxd/workspace/android-tooling/"],
}

# Backticked repo paths that legitimately do not exist in a
# fresh checkout.
MISSING_ALLOWLIST = {
    # Local env file the reader creates; gitignored by design.
    "apps/web/.env",
    ".env",
}

MACHINE_RE = re.compile(r"(?:/home/[a-z0-9_-]+|~/workspace|/opt/[a-z0-9_-]+|/Users/[a-z0-9_-]+)[^\s`'\")\]]*")
BACKTICK_RE = re.compile(r"`([^`\n]{3,160})`")
REPO_PREFIXES = (
    "apps/", "docs/", "scripts/", "tools/", "registry/",
    "templates/", "tests/", ".github/",
)


def main() -> int:
    failures = []
    for rel in CURRENT_DOCS:
        path = os.path.join(ROOT, rel)
        if not os.path.isfile(path):
            failures.append(f"{rel}: current doc missing")
            continue
        with open(path, encoding="utf-8", errors="replace") as handle:
            lines = handle.read().splitlines()
        allowed = MACHINE_ALLOWLIST.get(rel, [])
        for number, line in enumerate(lines, 1):
            for match in MACHINE_RE.finditer(line):
                cited = match.group(0).rstrip(".,;:")
                if any(cited.startswith(prefix) for prefix in allowed):
                    continue
                failures.append(f"{rel}:{number}: machine path {cited}")
            for match in BACKTICK_RE.finditer(line):
                token = match.group(1).strip()
                if not token.startswith(REPO_PREFIXES):
                    continue
                if any(char in token for char in "*<>{}$| "):
                    continue
                cited = re.sub(r":[\d,\-\u2013]+$", "", token).rstrip(".,)")
                if cited in MISSING_ALLOWLIST:
                    continue
                if os.path.exists(os.path.join(ROOT, cited)):
                    continue
                citing_dir = os.path.dirname(path)
                if os.path.exists(os.path.join(citing_dir, cited)):
                    continue
                failures.append(f"{rel}:{number}: missing path {cited}")
    if failures:
        print("check-doc-paths: FAIL")
        for failure in failures:
            print(" ", failure)
        return 1
    print(f"check-doc-paths: OK ({len(CURRENT_DOCS)} current docs)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
