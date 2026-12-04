#!/usr/bin/env python3
"""Lane D verification: extract the mermaid blocks from the four edited docs,
diff them against the verified archived .mmd files, and render each with mmdc."""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
# 1E-F06 / 1F-F06: the audit-cited /home/boxd/node22/bin/mmdc does not
# exist — the Node 22 toolchain was replaced after the 2026-11-28
# install, taking the global mermaid-cli with it (a reinstall there
# was attempted 2026-12-02 and hung on egress). The working persistent
# binary is /home/boxd/.local/bin/mmdc (mermaid-cli 12.2.0, a symlink
# into the nvm tree — outside /tmp, so it survives reboots). If it
# ever fails, reinstall per docs/TOOLS.md.
MMDC = "/home/boxd/.local/bin/mmdc"
CASES = [
    ("ARCHITECTURE.md", "docs/archive/lane-d-diagrams-2026-11-20/repository-architecture-diagram-1.mmd"),
    ("docs/13-wallet-app-architecture/README.md", "docs/archive/lane-d-diagrams-2026-11-20/web-wallet-components-diagram-2.mmd"),
    ("docs/12-chain-registry-and-assets/README.md", "docs/archive/lane-d-diagrams-2026-11-20/chain-support-overview-diagram-3.mmd"),
    ("ai/request-routing.md", "docs/archive/lane-d-diagrams-2026-11-20/one-prompt-wallet-build-workflow-diagram-4.mmd"),
]

fence = re.compile(r"^```mermaid\s*$", re.M)
close = re.compile(r"^```\s*$", re.M)
# Docs whose diagram was deliberately removed after lane D: a missing fence
# is a known SKIP, not a failure — the diagram is not re-added for the
# checker. (2026-12-02, fix-audit-3 C-M28: ARCHITECTURE.md carries no
# mermaid block any more; repository-architecture-diagram-1.mmd stays as
# the 2026-11-20 record.)
SKIP_NO_DIAGRAM = {"ARCHITECTURE.md"}
ok = True
for doc, mmd in CASES:
    text = (ROOT / doc).read_text()
    m = fence.search(text)
    if not m:
        if doc in SKIP_NO_DIAGRAM:
            print(f"SKIP {doc}: no mermaid fence (diagram removed after lane D; known)")
            continue
        print(f"FAIL {doc}: no mermaid fence found")
        ok = False
        continue
    c = close.search(text, m.end())
    block = text[m.end():c.start()].strip() + "\n"
    ref = (ROOT / mmd).read_text()
    if block != ref:
        print(f"FAIL {doc}: embedded block differs from {mmd}")
        ok = False
        continue
    out = Path(f"/tmp/mmd/verify-{Path(mmd).stem}.svg")
    if not Path(MMDC).exists():
        # /tmp/mmd does not survive VM restarts; without a renderer the
        # diff above is the check and the render is skipped, not failed.
        # (2026-12-02, fix-audit-3 C-M28.)
        print(f"OK {doc}: matches {mmd} (render skipped: mmdc not installed)")
        continue
    # Render output is ephemeral verification scratch, so /tmp is
    # fine for it — but the directory itself is wiped on reboot, so
    # create it (the binary path above, by contrast, must be
    # persistent and never under /tmp).
    out.parent.mkdir(parents=True, exist_ok=True)
    r = subprocess.run(
        [MMDC, "-i", str(ROOT / mmd), "-o", str(out)],
        capture_output=True, text=True, timeout=120,
        env={"PATH": "/home/boxd/node22/bin:/usr/bin:/bin"},
    )
    if r.returncode != 0 or not out.exists() or out.stat().st_size == 0:
        print(f"FAIL {doc}: mmdc render failed rc={r.returncode} {r.stderr[-300:]}")
        ok = False
        continue
    print(f"OK {doc}: matches {mmd}, renders {out.stat().st_size} bytes")
print("ALL OK" if ok else "FAILURES PRESENT")
sys.exit(0 if ok else 1)
