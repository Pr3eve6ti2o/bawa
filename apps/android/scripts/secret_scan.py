#!/usr/bin/env python3
"""Secret scan for the wallet repo — written for B12 as the anti-DA-001.

DA-001 in the bawa audit was a CI "secret scan" whose script had no CLI
entry point: it scanned nothing and exited 0 (false green). This scanner
is the opposite on purpose:

* it has a real entry point and WALKS the tree itself,
* it prints how many files it scanned (zero coverage is visible),
* `--self-test` plants a fake secret in a temp tree and proves the
  scanner catches it before trusting a clean result,
* findings exit non-zero.

Usage:
    python3 scripts/secret_scan.py [root]        # scan (default: repo root)
    python3 scripts/secret_scan.py --self-test   # prove the scanner works

Allowlist: scripts/secret-scan-allowlist.txt, one entry per line:
    <relative/path> :: <substring of the matched line> :: <reason>
The standard BIP-39 test mnemonic ("abandon" x23 + "art") used across the
test suites is public test data and is allowlisted where it appears.
"""
import os
import re
import sys
import tempfile

SKIP_DIRS = {".git", "build", ".gradle", "node_modules", ".cxx"}
# Third-party research clones (read-only reference, never shipped or
# executed against our code): their test fixtures contain thousands of
# hex-shaped strings. Scanning them drowns real findings in our tree
# (6,447 of 6,463 findings on 11 Dec 2026). Our own research reports
# beside them stay in scope.
SKIP_PATHS = {
    "research-top-wallets/src",
    "research-top-wallets/wave2/src",
    "research-top-wallets/deep-b17b18/src",
}
# The allowlist necessarily quotes the exact strings it excepts (reviewed
# exceptions); scanning it would only ever flag its own entries.
SKIP_FILES = {"secret-scan-allowlist.txt"}
BINARY_EXTS = {".aar", ".jar", ".apk", ".png", ".jpg", ".jpeg", ".gif", ".webp",
               ".so", ".o", ".class", ".dex", ".ttf", ".otf", ".ico", ".zip", ".gz"}

PATTERNS = [
    ("pem-private-key", re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |)PRIVATE KEY-----")),
    ("aws-access-key", re.compile(r"AKIA[0-9A-Z]{16}")),
    ("jwt", re.compile(r"eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}")),
    ("assigned-secret", re.compile(
        r"(?i)(api[_-]?key|secret|private[_-]?key|passwd|password)\s*[:=]\s*[\"'][^\"'\s]{12,}[\"']")),
    # A bare 64-hex string is the shape of an EVM private key. Test files
    # are scanned too; known test keys must be allowlisted explicitly.
    ("hex-private-key", re.compile(r"0x[0-9a-fA-F]{64}")),
]


def load_wordlist(root):
    path = os.path.join(root, "scripts", "bip39-english.txt")
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8") as fh:
        return {w.strip() for w in fh if w.strip()}


def mnemonic_runs(line, wordlist):
    """Lengths of runs of >=12 consecutive BIP-39 words in the line.

    A real recovery phrase is 12/15/18/21/24 words drawn entirely from
    the 2048-word list; ordinary prose breaks the run within a few words
    (most English words are not in the list), so this has near-zero
    false positives while catching phrases in any file type.
    """
    words = re.findall(r"[a-z]+", line.lower())
    runs = []
    run = 0
    for w in words:
        if w in wordlist:
            run += 1
        else:
            if run >= 12:
                runs.append(run)
            run = 0
    if run >= 12:
        runs.append(run)
    return runs


def load_allowlist(root):
    path = os.path.join(root, "scripts", "secret-scan-allowlist.txt")
    entries = []
    if os.path.exists(path):
        with open(path, encoding="utf-8") as fh:
            for line in fh:
                line = line.strip()
                if not line or line.startswith("#"):
                    continue
                parts = [p.strip() for p in line.split("::")]
                if len(parts) >= 2:
                    entries.append((parts[0], parts[1]))
    return entries


def is_allowlisted(allowlist, relpath, line):
    return any(relpath == path and needle in line for path, needle in allowlist)


def scan(root):
    allowlist = load_allowlist(root)
    wordlist = load_wordlist(root)
    findings = []
    scanned = 0
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [
            d for d in dirnames
            if d not in SKIP_DIRS
            and os.path.relpath(os.path.join(dirpath, d), root) not in SKIP_PATHS
        ]
        for name in filenames:
            if name in SKIP_FILES:
                continue
            if os.path.splitext(name)[1].lower() in BINARY_EXTS:
                continue
            full = os.path.join(dirpath, name)
            rel = os.path.relpath(full, root)
            try:
                with open(full, encoding="utf-8", errors="strict") as fh:
                    lines = fh.read().splitlines()
            except (UnicodeDecodeError, OSError):
                continue
            scanned += 1
            for lineno, line in enumerate(lines, 1):
                if wordlist is not None and mnemonic_runs(line, wordlist):
                    if not is_allowlisted(allowlist, rel, line):
                        findings.append((rel, lineno, "mnemonic-phrase", line.strip()[:100]))
                for kind, pattern in PATTERNS:
                    if pattern.search(line):
                        if is_allowlisted(allowlist, rel, line):
                            continue
                        findings.append((rel, lineno, kind, line.strip()[:100]))
    return scanned, findings


def self_test():
    with tempfile.TemporaryDirectory() as tmp:
        os.makedirs(os.path.join(tmp, "scripts"))
        with open(os.path.join(tmp, "planted.txt"), "w", encoding="utf-8") as fh:
            fh.write('val key = "0x59c6995e998f97a5a0044966f0945389dc9e86dae88c7a8412f4603b6b78690d"\n')
            fh.write('api_key = "sk-live-9f8e7d6c5b4a3210fedcba"\n')
        scanned, findings = scan(tmp)
        kinds = {k for _, _, k, _ in findings}
        assert scanned >= 1, "self-test scanned nothing"
        assert "hex-private-key" in kinds, f"self-test missed planted key: {findings}"
        assert "assigned-secret" in kinds, f"self-test missed planted api_key: {findings}"
        print(f"self-test OK: planted secrets caught ({len(findings)} findings in {scanned} file)")
    return 0


USAGE = """Usage:
    python3 scripts/secret_scan.py [root]        # scan (default: repo root)
    python3 scripts/secret_scan.py --self-test   # prove the scanner works
    python3 scripts/secret_scan.py --help        # this text; scans nothing

Unknown options and a nonexistent root are errors (exit 2),
never a clean scan of zero files."""


def main(argv):
    args = argv[1:]
    if args in (["--help"], ["-h"]):
        print(USAGE)
        return 0
    if args == ["--self-test"]:
        return self_test()
    if len(args) > 1 or (args and args[0].startswith("-")):
        print(f"unknown argument(s): {' '.join(args)}\n\n{USAGE}", file=sys.stderr)
        return 2
    root = os.path.abspath(args[0]) if args else os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    if not os.path.isdir(root):
        print(f"error: scan root is not a directory: {root}", file=sys.stderr)
        return 2
    scanned, findings = scan(root)
    print(f"scanned {scanned} files under {root}")
    if findings:
        print(f"FOUND {len(findings)} potential secret(s):")
        for rel, lineno, kind, snippet in findings:
            print(f"  {rel}:{lineno} [{kind}] {snippet}")
        return 1
    print("clean: no potential secrets found")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
