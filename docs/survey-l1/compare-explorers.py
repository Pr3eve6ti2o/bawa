#!/usr/bin/env python3
"""Lane 1: explorer comparison — Bawa registry/chains.json vs full chains.json
(explorers included; chains_mini.json omits them). Also prints upstream
explorers for the Bawa chains whose explorerUrl is null."""
import json
from urllib.parse import urlparse

BAWA_PATH = "/home/boxd/workspace/bawa-survey-l1/registry/chains.json"
UPSTREAM_PATH = "/home/boxd/workspace/bawa-survey-l1/.survey-l1-tmp/chains_full.json"


def norm_url(url):
    if not url:
        return None
    try:
        p = urlparse(url.strip())
    except Exception:
        return None
    host = (p.hostname or "").lower()
    if not host:
        return None
    return host + (p.path.rstrip("/") if p.path else "")


def main():
    bawa = json.load(open(BAWA_PATH))
    upstream = json.load(open(UPSTREAM_PATH))
    up_by_id = {c["chainId"]: c for c in upstream}
    evm = [c for c in bawa["chains"] if c.get("evmChainId") is not None]
    missing = []
    diffs = []
    agree = 0
    for c in evm:
        cid = c["evmChainId"]
        up = up_by_id.get(cid)
        if up is None:
            continue
        ups = [norm_url(e.get("url")) for e in (up.get("explorers") or [])]
        ups = [e for e in ups if e]
        bawa_ex = norm_url(c.get("explorerUrl"))
        if bawa_ex is None:
            missing.append((cid, c["id"], ups))
        elif ups and bawa_ex not in ups:
            diffs.append((cid, c["id"], c["explorerUrl"], ups))
        elif ups:
            agree += 1
    print("explorer agrees with upstream: %d" % agree)
    print("\n== EXPLORER NULL IN BAWA (%d) ==" % len(missing))
    for cid, bid, ups in missing:
        print("  %s %s: upstream explorers=%s" % (cid, bid, ups))
    print("\n== EXPLORER DIFFERS FROM UPSTREAM (%d) ==" % len(diffs))
    for cid, bid, bex, ups in diffs:
        print("  %s %s: bawa=%s upstream=%s" % (cid, bid, bex, ups))
    # also: upstream standard (EIP3091) explorer per chain for the null set
    print("\n== UPSTREAM STANDARD EXPLORER (EIP3091) FOR NULL CHAINS ==")
    for cid, bid, ups in missing:
        up = up_by_id[cid]
        std = [e for e in (up.get("explorers") or []) if e.get("standard") == "EIP3091"]
        print("  %s %s: standard=%s all=%s" % (cid, bid, [e.get("url") for e in std], [e.get("url") for e in (up.get("explorers") or [])]))


if __name__ == "__main__":
    main()
