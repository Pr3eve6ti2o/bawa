// Single source for the vault profile IDs used across wallet tests (test data only).
//
// TEST_VAULT_PROFILE_IDS is the original four (BTC, EVM, TRX, TON) —
// the fast-path fixture for the wallet-provider tests, which boot a
// vault and derive/discover per profile. That four-profile scope is
// deliberate: those tests exercise the provider, not profile
// coverage, and booting all twenty-seven profiles there would pay
// the per-profile derivation cost on every test.
//
// ALL_CHAIN_PROFILE_IDS is every distinct profile the chain registry
// defines (1C-F16) — derived from SUPPORTED_CHAINS the same way the
// backup screen derives its rows, so a new chain's profile can never
// drift out of the list. Backup/vault tests that assert profile
// coverage use this one, not the four. The unsupported Phantom
// profile (solana-phantom-bip44change-v1) is not a chain profile and
// is not in it.
import { SUPPORTED_CHAINS, profileFor } from '../wallet/chains';

export const BTC_PROFILE_ID = 'bawa-btc-bip84-v1';
export const EVM_PROFILE_ID = 'bawa-evm-bip44-v1';
const TRX_PROFILE_ID = 'bawa-trx-bip44-v1';
const TON_PROFILE_ID = 'bawa-ton-v4r2-v1';

export const TEST_VAULT_PROFILE_IDS: string[] = [
  BTC_PROFILE_ID,
  EVM_PROFILE_ID,
  TRX_PROFILE_ID,
  TON_PROFILE_ID,
];

export const ALL_CHAIN_PROFILE_IDS: string[] = [
  ...new Set(SUPPORTED_CHAINS.map((chain) => profileFor(chain))),
];
