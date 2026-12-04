#!/usr/bin/env python3
"""Lane 1: re-probe the failures from probe-rpcs.py with HTTP status codes,
to distinguish egress blocking (403/429) from dead endpoints.

The explorer probe hits ``/api/v2/stats`` — a Blockscout-only path.
Only Blockscout explorers answer it, so a non-Blockscout explorer
reports as non-OK when healthy; explorer health for non-Blockscout
explorers is out of scope for this probe.
"""
import json
import urllib.request
import urllib.error
from concurrent.futures import ThreadPoolExecutor

BAWA_PATH = "/home/boxd/workspace/bawa-survey-l1/registry/chains.json"


def probe_rpc(item):
    cid, bid, url = item
    body = json.dumps(
        {"jsonrpc": "2.0", "id": 1, "method": "eth_chainId", "params": []}
    ).encode()
    req = urllib.request.Request(
        url, data=body, headers={"Content-Type": "application/json"}, method="POST"
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            data = json.loads(r.read().decode())
        got = data.get("result")
        if got is None:
            return (cid, bid, url, "NO-RESULT %s" % str(data)[:80])
        got_id = int(got, 16)
        return (cid, bid, url, "OK" if got_id == cid else "WRONG-CHAIN got=%d" % got_id)
    except urllib.error.HTTPError as e:
        return (cid, bid, url, "HTTP %d" % e.code)
    except Exception as e:
        return (cid, bid, url, "FAIL %s %s" % (type(e).__name__, e))


def probe_explorer(item):
    cid, bid, base = item
    url = base.rstrip("/") + "/api/v2/stats"
    try:
        with urllib.request.urlopen(url, timeout=15) as r:
            r.read()
            return (cid, bid, base, "OK %d" % r.status)
    except urllib.error.HTTPError as e:
        return (cid, bid, base, "HTTP %d" % e.code)
    except Exception as e:
        return (cid, bid, base, "FAIL %s %s" % (type(e).__name__, e))


def main():
    bawa = json.load(open(BAWA_PATH))
    evm = [c for c in bawa["chains"] if c.get("evmChainId") is not None]
    rpcs = []
    for c in evm:
        for r in c.get("rpcEndpoints") or []:
            rpcs.append((c["evmChainId"], c["id"], r))
    explorers = []
    seen = set()
    for c in evm:
        ex = c.get("explorerUrl")
        if ex and ex not in seen:
            seen.add(ex)
            explorers.append((c["evmChainId"], c["id"], ex))
    with ThreadPoolExecutor(max_workers=16) as ex:
        rpc_results = list(ex.map(probe_rpc, rpcs))
    from collections import Counter
    print("RPC status histogram:", dict(Counter(r[3].split()[0] for r in rpc_results)))
    print("== RPC NON-OK ==")
    for cid, bid, url, st in rpc_results:
        if st != "OK":
            print("  %s %s %s -> %s" % (cid, bid, url, st))
    with ThreadPoolExecutor(max_workers=8) as ex:
        ex_results = list(ex.map(probe_explorer, explorers))
    print("\nEXPLORER status histogram:", dict(Counter(r[3].split()[0] for r in ex_results)))
    print("== EXPLORER NON-OK ==")
    for cid, bid, base, st in ex_results:
        if not st.startswith("OK"):
            print("  %s %s %s -> %s" % (cid, bid, base, st))


if __name__ == "__main__":
    main()
