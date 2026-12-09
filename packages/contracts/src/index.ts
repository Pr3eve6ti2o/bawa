// Chains in the registry (Lane 80-APP, 2026-11-24: 84 chains; Lane B, 2026-11-25: 87 chains): xpub
// derivation for btc/eth/trx, the sixty EVM chains, ltc and doge, and
// the secp256k1 non-EVM chains (Filecoin, Cosmos-family, XRP,
// Injective); public-address import only for TON, SOL and the seven
// Ed25519 expanded chains (no xpub: fully hardened Ed25519, one
// address per wallet). Single definition: `apps/web/src/engine/boundary.ts`
// re-exports this type (fix-audit-3 Lane F, 2026-12-02, audit-redo
// finding 1F-F12) — there is no second copy to keep in sync. The
// boundary typetests still assert the re-exported type equals this one.
export type ChainId = 'btc' | 'eth' | 'trx' | 'ton' | 'sol' | 'bsc' | 'matic' | 'arb' | 'op' | 'base' | 'avax' | 'ltc' | 'doge' | 'gnosis' | 'celo' | 'linea' | 'mantle' | 'scroll' | 'opbnb' | 'metis' | 'aurora' | 'fantom' | 'zksync' | 'cronos' | 'kava' | 'filecoin' | 'zora' | 'mode' | 'fraxtal' | 'berachain' | 'sei' | 'arbnova' | 'worldchain' | 'manta' | 'unichain' | 'ink' | 'abstract' | 'soneium' | 'apechain' | 'sonic' | 'hyperevm' | 'monad' | 'ronin' | 'immutable' | 'fuse' | 'velas' | 'syscoin' | 'theta' | 'iotex' | 'xlayer' | 'boba' | 'taiko' | 'astar' | 'telos' | 'conflux' | 'core' | 'songbird' | 'rootstock' | 'pulsechain' | 'xdc' | 'chiliz' | 'etc' | 'flare' | 'zetachain' | 'hemi' | 'bob' | 'flowevm' | 'cosmos' | 'osmosis' | 'xrp' | 'stellar' | 'polkadot' | 'near' | 'aptos' | 'tezos' | 'algorand' | 'hedera' | 'injective' | 'celestia' | 'dydx' | 'seicosmos' | 'axelar' | 'noble' | 'juno' | 'cardano' | 'kaspa' | 'starknet' | 'robinhood' | 'arc' | 'plasma' | 'stable' | 'pharos' | 'sui' | 'provenance' | 'hyperliquid';

// Alias for chains supported by the watch-only starter.
export type SupportedChain = ChainId;

// Type-only signature for an indexed address derivation path.
export type DerivationPathFn = (index: number) => string;

// Paths: BTC m/84'/0'/0'/0/i; ETH m/44'/60'/0'/0/i; TRX m/44'/195'/0'/0/i.
export interface DerivationPaths {
  btc: DerivationPathFn;
  eth: DerivationPathFn;
  trx: DerivationPathFn;
}

// Validation results for user-supplied extended public keys.
export type ExtendedKeyValidation =
  | { ok: true }
  | {
      ok: false;
      reason:
        | 'invalid-base58'
        | 'invalid-length'
        | 'invalid-checksum'
        | 'invalid-depth-metadata'
        | 'private-key'
        | 'version-not-allowed'
        | 'not-account-key'
        | 'invalid-point';
      message: string;
    };

// A public address derived at an index on a supported chain.
export interface DerivedAddress {
  chain: ChainId;
  index: number;
  address: string;
}

// Validation results for a user-supplied TON public address
// (watch-only import only). Mirrors the TON rules in
// apps/web/src/engine/destination.ts (TEP-0002 tags, workchain,
// CRC16-XMODEM), plus a secret-like rejection for pasted secrets.
export type TonAddressValidation =
  | { ok: true; form: 'bounceable' | 'non-bounceable' | 'raw'; workchain: 0 | -1 }
  | {
      ok: false;
      reason:
        | 'empty'
        | 'invalid-length'
        | 'invalid-character'
        | 'invalid-checksum'
        | 'unsupported-version'
        | 'wrong-network'
        | 'invalid-format'
        | 'secret-like';
      message: string;
    };

// Watch-only wallet metadata containing a user-supplied extended public key.
export interface WatchOnlyWallet {
  chain: ChainId;
  // Public extended key, including BTC zpub; this field must never hold a private extended key.
  // For ton and sol it holds the validated public address instead (neither has an xpub).
  xpub: string;
  label: string;
  derivedCount: number;
}

// Required interface states, including app locking and failed gates.
export type UiState =
  | 'loading'
  | 'empty'
  | 'stale'
  | 'locked'
  | 'gate-failed'
  | 'error'
  | 'ready';

// The screen contract: 22 screens across 25 routes in apps/web/src/app/app.tsx
// (23 leaf screen routes + the layout parent + the catch-all; AssetDetail
// serves two routes, assets/:chain and assets/:chain/:token). The canonical
// 14 are the docs/14 §5.1 list; the other 8 shipped later (pay, pay-create,
// swap, track, address-book, alerts, activity-timeline, lock). Review is a
// state of Send, not a screen; backup-shares is a redirect to
// mnemonic-backup, and * is the NotFound error state, not a screen.
// (Expanded 2026-12-02, fix-audit-3 C-M16: was the 14-screen contract.)
export type ScreenId =
  | 'welcome'
  | 'create-wallet'
  | 'import-wallet'
  | 'mnemonic-backup'
  | 'dashboard'
  | 'asset-list'
  | 'asset-detail'
  | 'receive'
  | 'pay'
  | 'pay-create'
  | 'send'
  | 'swap'
  | 'transaction-history'
  | 'transaction-detail'
  | 'track'
  | 'network-selection'
  | 'wallet-management'
  | 'address-book'
  | 'alerts'
  | 'activity-timeline'
  | 'security-settings'
  | 'lock';

// Every mock value in the starter must carry this marker.
export interface MockMarker {
  mock: true;
  reason: string;
}

// Evidence labels distinguish verified implementation from documentation and unresolved work.
export type EvidenceLabel =
  | 'IMPLEMENTED_AND_VERIFIED'
  | 'DOCUMENTED_NOT_TESTED'
  | 'PROPOSED'
  | 'OPEN'
  | 'EXTERNALLY_DEPENDENT'
  | 'UNVERIFIED';

// Errors at the extended-public-key validation, WASM initialisation or address derivation boundary.
export interface EngineBoundaryError {
  code:
    | 'invalid-extended-key'
    | 'wasm-init-failed'
    | 'derivation-failed';
  message: string;
}

// Chains supported for mainnet destination validation (T31). ChainId now
// covers 87 chains; DestinationChain is the four chains mainnet
// destinations are validated for before any transaction preparation.
export type DestinationChain = 'btc' | 'eth' | 'trx' | 'ton';

// EIP-55 / checksum status of a validated destination. 'absent' is a
// structurally valid address carrying no checksum (all-lowercase or
// all-uppercase ETH); 'not-applicable' is a form with no checksum by
// design (TON raw form).
export type DestinationChecksum = 'verified' | 'absent' | 'not-applicable';

// Validation result for a user-supplied mainnet destination address.
// Reasons: 'empty' (blank input), 'invalid-format' (wrong shape, e.g.
// missing 0x, unknown bech32 HRP, TRON hex wire form), 'invalid-length',
// 'invalid-character', 'invalid-checksum' (Base58Check / bech32 /
// bech32m / EIP-55 / TON CRC16 mismatch), 'wrong-network' (a testnet
// address or testnet-only flag), 'unsupported-version' (an address
// version or witness version this module does not accept).
export type DestinationValidation =
  | {
      ok: true;
      chain: DestinationChain;
      checksum: DestinationChecksum;
      addressType: string;
    }
  | {
      ok: false;
      chain: DestinationChain;
      reason:
        | 'empty'
        | 'invalid-format'
        | 'invalid-length'
        | 'invalid-character'
        | 'invalid-checksum'
        | 'wrong-network'
        | 'unsupported-version';
      message: string;
    };

// Mainnet parameters selected for transaction preparation. Values are
// pinned with provenance in MAINNET_PARAMS (destination.ts); the
// confirmation thresholds are the register values (M-13,
// user-approved 2026-11-10) and confirmation policy is not a finality
// guarantee.
export interface MainnetParams {
  chain: DestinationChain;
  network: string;
  slip44CoinType: number;
  derivationPrefix: string;
  chainId: number | null;
  addressPrefix: string;
  confirmations: number;
  confirmationsUnit: string;
  confirmationsNote: string;
  sources: readonly string[];
  limitations: readonly string[];
}
