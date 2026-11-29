#!/usr/bin/env python3
"""Lane 1: symbol + native decimals comparison — Bawa registry/chains.json
vs upstream full chains.json nativeCurrency."""
import json

BAWA_PATH = "/home/boxd/workspace/bawa-survey-l1/registry/chains.json"
UPSTREAM_PATH = "/home/boxd/workspace/bawa-survey-l1/.survey-l1-tmp/chains_full.json"


def main():
    bawa = json.load(open(BAWA_PATH))
    upstream = json.load(open(UPSTREAM_PATH))
    up_by_id = {c["chainId"]: c for c in upstream}
    evm = [c for c in bawa["chains"] if c.get("evmChainId") is not None]
    sym_diffs = []
    dec_diffs = []
    for c in evm:
        up = up_by_id.get(c["evmChainId"])
        if up is None:
            continue
        nc = up.get("nativeCurrency") or {}
        if nc.get("symbol") and nc["symbol"] != c.get("symbol"):
            sym_diffs.append((c["evmChainId"], c["id"], c.get("symbol"), nc.get("symbol"), nc.get("name")))
        if nc.get("decimals") is not None and nc["decimals"] != c.get("decimals"):
            dec_diffs.append((c["evmChainId"], c["id"], c.get("decimals"), nc.get("decimals")))
    print("== SYMBOL DIFFS (%d) ==" % len(sym_diffs))
    for cid, bid, bs, us, uname in sym_diffs:
        print("  %s %s: bawa=%s upstream=%s (%s)" % (cid, bid, bs, us, uname))
    print("== NATIVE DECIMALS DIFFS (%d) ==" % len(dec_diffs))
    for cid, bid, bd, ud in dec_diffs:
        print("  %s %s: bawa=%s upstream=%s" % (cid, bid, bd, ud))
    # Bawa RPC list dump for the live probe script
    print("== BAWA RPCS ==")
    for c in evm:
        for r in c.get("rpcEndpoints") or []:
            print("%s|%s|%s" % (c["evmChainId"], c["id"], r))


if __name__ == "__main__":
    main()
