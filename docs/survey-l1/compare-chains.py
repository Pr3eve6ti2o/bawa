#!/usr/bin/env python3
"""Lane 1: compare Bawa EVM registry vs ethereum-lists/chains (chains_mini.json).

Bawa side: registry/chains.json (generated from chains.ts + chains-expanded.ts).
Upstream side: chains_mini.json fetched from https://chainid.network
(published aggregation of ethereum-lists/chains, MIT).
"""
import json
import sys
from urllib.parse import urlparse

BAWA_PATH = "/home/boxd/workspace/bawa-survey-l1/registry/chains.json"
UPSTREAM_PATH = "/home/boxd/workspace/bawa-survey-l1/.survey-l1-tmp/chains_mini.json"


def norm_rpc(url):
    """Normalize an RPC URL to a comparable host+path key. Returns None for
    keyed templates (contain ${}) which Bawa cannot use as-is."""
    if not url or "${" in url:
        return None
    try:
        p = urlparse(url.strip())
    except Exception:
        return None
    host = (p.hostname or "").lower()
    if not host:
        return None
    path = p.path.rstrip("/") if p.path else ""
    return host + path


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
    up_by_id = {}
    for c in upstream:
        up_by_id[c["chainId"]] = c
    evm = [c for c in bawa["chains"] if c.get("evmChainId") is not None]
    print("Bawa EVM chains: %d" % len(evm))
    print("Upstream chains: %d" % len(upstream))

    missing_upstream = []
    name_diffs = []
    explorer_missing = []
    explorer_diffs = []
    rpc_bawa_only = {}
    rpc_upstream_only = {}
    rpc_empty_upstream = []

    for c in evm:
        cid = c["evmChainId"]
        up = up_by_id.get(cid)
        if up is None:
            missing_upstream.append((cid, c["id"], c["name"]))
            continue
        # name
        if c["name"].strip().lower() != up["name"].strip().lower():
            name_diffs.append((cid, c["id"], c["name"], up["name"]))
        # explorer
        up_explorers = [norm_url(e.get("url")) for e in (up.get("explorers") or [])]
        up_explorers = [e for e in up_explorers if e]
        bawa_ex = norm_url(c.get("explorerUrl"))
        if bawa_ex is None and up_explorers:
            explorer_missing.append((cid, c["id"], up_explorers[0]))
        elif bawa_ex is not None and up_explorers and bawa_ex not in up_explorers:
            explorer_diffs.append((cid, c["id"], c["explorerUrl"], up_explorers))
        # rpcs
        bawa_rpcs = set()
        for r in c.get("rpcEndpoints") or []:
            n = norm_rpc(r)
            if n:
                bawa_rpcs.add(n)
        up_rpcs = set()
        for r in up.get("rpc") or []:
            n = norm_rpc(r)
            if n:
                up_rpcs.add(n)
        if not up_rpcs:
            rpc_empty_upstream.append((cid, c["id"]))
        only_bawa = sorted(bawa_rpcs - up_rpcs)
        only_up = sorted(up_rpcs - bawa_rpcs)
        if only_bawa:
            rpc_bawa_only[cid] = (c["id"], only_bawa)
        if only_up:
            rpc_upstream_only[cid] = (c["id"], only_up)

    print("\n== MISSING FROM UPSTREAM (%d) ==" % len(missing_upstream))
    for cid, bid, name in missing_upstream:
        print("  %s %s (%s)" % (cid, bid, name))

    print("\n== NAME DIFFS (%d) ==" % len(name_diffs))
    for cid, bid, bname, uname in name_diffs:
        print("  %s %s: bawa=%r upstream=%r" % (cid, bid, bname, uname))

    print("\n== EXPLORER MISSING IN BAWA (%d) ==" % len(explorer_missing))
    for cid, bid, uex in explorer_missing:
        print("  %s %s: upstream first=%s" % (cid, bid, uex))

    print("\n== EXPLORER DIFFS (%d) ==" % len(explorer_diffs))
    for cid, bid, bex, uexs in explorer_diffs:
        print("  %s %s: bawa=%s upstream=%s" % (cid, bid, bex, uexs[:3]))

    print("\n== RPC: BAWA-ONLY endpoints (%d chains) ==" % len(rpc_bawa_only))
    for cid, (bid, lst) in sorted(rpc_bawa_only.items()):
        print("  %s %s: %s" % (cid, bid, lst))

    print("\n== RPC: UPSTREAM-ONLY endpoints (%d chains) ==" % len(rpc_upstream_only))
    for cid, (bid, lst) in sorted(rpc_upstream_only.items()):
        print("  %s %s: %d extra, e.g. %s" % (cid, bid, len(lst), lst[:3]))

    print("\n== UPSTREAM HAS NO USABLE RPC (%d) ==" % len(rpc_empty_upstream))
    for cid, bid in rpc_empty_upstream:
        print("  %s %s" % (cid, bid))

    # full name/rpc/explorer dump for the lane report appendix
    print("\n== PER-CHAIN TABLE ==")
    for c in evm:
        cid = c["evmChainId"]
        up = up_by_id.get(cid)
        if up is None:
            print("%s | %s | NO UPSTREAM ENTRY" % (cid, c["id"]))
            continue
        up_ex = (up.get("explorers") or [{}])[0].get("url")
        print(
            "%s | %s | bawa-name=%r up-name=%r | bawa-rpcs=%d up-rpcs=%d | bawa-ex=%s up-ex=%s"
            % (
                cid,
                c["id"],
                c["name"],
                up["name"],
                len(c.get("rpcEndpoints") or []),
                len([r for r in up.get("rpc") or [] if "${" not in r]),
                c.get("explorerUrl"),
                up_ex,
            )
        )


if __name__ == "__main__":
    main()
