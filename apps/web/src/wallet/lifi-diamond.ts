// LI.FI diamond pinning — lane P2.5 completion, 2026-12-24.
//
// LI.FI executes every EVM route through its LiFiDiamond contract
// on the source chain, and the ERC-20 approval spender is that same
// diamond. Before this table, `transactionRequest.to` was
// provider-named: a compromised or spoofed quote response could
// name any contract as router and approval spender. Now the quote
// parser refuses execution (quote stays display-only) unless `to`
// — and `estimate.approvalAddress`, when present — equal the
// pinned diamond for the source chain. Chains absent from the
// table fail closed the same way: no pinned diamond, no signing.
//
// Source: lifinance/contracts deployments/*.json (LiFiDiamond)
// joined with config/networks.json (chainId), clone at a145ac6,
// read 2026-12-24, trimmed to the EVM chains Bawa supports
// (44 of them; LI.FI publishes no diamond for the rest). Live
// proof the same day: keyless quotes on Ethereum (1), Linea
// (59144), zkSync Era (324) and Base (8453) — four different
// tools — each returned transactionRequest.to and
// estimate.approvalAddress equal to the table entry, including
// the two non-canonical Linea/zkSync diamonds. Pinning the
// router does not decode calldata: recipient, minimum-out and
// gas remain provider-trusted and are disclosed in review.
// Regenerate by re-reading the deployments join above and
// re-trimming to Bawa's EVM chain ids; never hand-edit an entry.

/** Pinned LiFiDiamond per EVM chain id (source chain). */
export const LIFI_DIAMOND_BY_CHAIN_ID: Readonly<Record<number, string>> = {
  1: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // mainnet
  10: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // optimism
  14: '0x198FC70Dfe05E755C81e54bd67Bff3F729344B9b', // flare
  25: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // cronos
  30: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // rootstock
  40: '0xa7cd44521903C65915648385E3FE881E49171582', // telos
  50: '0x055d4612Ec74aD799C6cB4dF72C0Ab8dbDBCBAfa', // xdc
  56: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // bsc
  100: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // gnosis
  122: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // fuse
  130: '0x864b314D4C5a0399368609581d3E8933a63b9232', // unichain
  137: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // polygon
  143: '0x026F252016A7C47CDEf1F05a3Fc9E20C92a49C37', // monad
  146: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // sonic
  196: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // xlayer
  252: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // fraxtal
  324: '0x341e94069f53234fE6DabeF707aD424830525715', // zksync
  480: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // worldchain
  747: '0x026F252016A7C47CDEf1F05a3Fc9E20C92a49C37', // flow
  988: '0x026F252016A7C47CDEf1F05a3Fc9E20C92a49C37', // stable
  999: '0x0a0758d937d1059c356D4714e57F5df0239bce1A', // hyperevm
  1088: '0x24ca98fB6972F5eE05f0dB00595c7f68D9FaFd68', // metis
  1329: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // sei
  1672: '0xFf70F4A1d11995621854F3692acF286d8aCd04b2', // pharos
  1868: '0x864b314D4C5a0399368609581d3E8933a63b9232', // soneium
  2020: '0x452Cf1B8597E6319Cd21abd847312bF17E26d8d1', // ronin
  2741: '0x4f8C9056bb8A3616693a76922FA35d53C056E5b3', // abstract
  4663: '0xB477751B76CF82d00a686A1232f5fCD772414Af3', // robinhood
  5000: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // mantle
  5042: '0xA4072583658Fae592A3506A42431cb6316a8d40b', // arc
  8453: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // base
  9745: '0x026F252016A7C47CDEf1F05a3Fc9E20C92a49C37', // plasma
  13371: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // immutablezkevm
  33139: '0x2dea447e7dc6cd2f10b31bF10dCB30F87E838417', // apechain
  34443: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // mode
  42161: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // arbitrum
  42170: '0xFf70F4A1d11995621854F3692acF286d8aCd04b2', // arbitrumnova
  42220: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // celo
  43111: '0x026F252016A7C47CDEf1F05a3Fc9E20C92a49C37', // hemi
  43114: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // avalanche
  57073: '0x864b314D4C5a0399368609581d3E8933a63b9232', // ink
  59144: '0xDE1E598b81620773454588B85D6b5D4eEC32573e', // linea
  80094: '0xf909c4Ae16622898b885B89d7F839E0244851c66', // berachain
  534352: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE', // scroll
};

/** The pinned diamond for a chain id, or null when none is pinned. */
export function lifiDiamondFor(chainId: number): string | null {
  return LIFI_DIAMOND_BY_CHAIN_ID[chainId] ?? null;
}

/** True when `address` is the pinned diamond for `chainId`. */
export function isPinnedLifiDiamond(chainId: number, address: string): boolean {
  const pinned = lifiDiamondFor(chainId);
  return pinned !== null && pinned.toLowerCase() === address.toLowerCase();
}
