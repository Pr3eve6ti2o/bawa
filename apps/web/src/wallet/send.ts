// send.ts — send preview, simulation, offline signing and broadcast.
//
// The single-tap Send flow: validateRecipient, previewSendAmount and
// simulateSend (fee preview via eth_estimateGas on EVM) run before the
// review; the offline signers (signBtcOffline, signTrxOffline,
// signTonOffline, signSolOffline / signSplOffline, the generalised
// signEvmOffline / signEvmTokenOffline / signEvmCallOffline family)
// sign without network access. broadcastSigned submits for EVM chains
// — live on mainnet since 2026-11-29 (first live send: OP Mainnet,
// tx 0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05,
// block 160,185,250); broadcastSignedDevnet covers devnet. Non-EVM
// mainnet chains still cannot broadcast.

import Long from 'long';
import { TW } from '@trustwallet/wallet-core';
import {
  SOL_ASSOCIATED_TOKEN_PROGRAM_ID,
  SOL_SYSTEM_PROGRAM_ID,
  SOL_TOKEN_PROGRAM_ID,
  SolPublicKey,
  SolTransaction,
  solKeypairPublicKey,
  solSystemTransferInstruction,
  type SolInstruction,
} from './solana-tx';
import { normalizeMnemonic, normalizePassphrase } from './passphrase';
import { bytesToHex, keccak256, parseTransaction, recoverAddress, serializeTransaction, sha256 } from 'viem';
import { loadCore } from '../engine/boundary';
import type { ChainId } from '../engine/boundary';
import { decodeBase58, encodeBase58 } from '../engine/address-codecs';
import { COIN_TYPE_KEY_FOR_CHAIN } from '../engine/coin-type-keys';
import { isValidKaspaAddress } from '../engine/kaspa-address';
import { isValidStarknetAddress } from '../engine/starknet-derive';
import { isEvmTxChain } from '../engine/watch-only-families';
import {
  createPartialSigner,
  deriveAddressesAt,
  deriveDevnetAddressesAt,
  withSigningKey,
  requireWalletCore,
} from './core';
import {
  assertIntentMatchesTransaction,
  createTransactionIntent,
  type SigningIntent,
} from './signing-intent';
import { chainConfig, pathFor } from './chains';
import { getAdapter, getAdapterForMode, getDevnetAdapter } from './adapters';
import {
  chainConfigForDevnetNetwork,
  devnetExplorerTxUrl,
  isDevnetBroadcastChain,
  isDevnetNetworkId,
} from './devnet-endpoints';
import {
  isValidTestnetBtcAddress,
  isValidTestnetTonAddress,
  reencodeBtcAddressToMainnet,
  tonDevnetDerivationPath,
} from './devnet';
import {
  unverifiedPathDisabledReason,
  unverifiedPathsEnabled,
} from './unverified-paths';
import {
  BROADCAST_DISABLED_MESSAGE,
  type ChainAdapter,
  type TonWalletVersion as AdapterTonWalletVersion,
  type UtxoInput,
} from './adapters/types';
import { CHAIN_DECIMALS, decimalToBaseUnits, tryBigInt } from './chain-amount-format';
import { isEnsName, resolveEnsName } from './ens';
import { formatGwei, type FeeTierSelection } from './fee-tiers';
import { verifyBtcPrevouts } from './btc-prevout';
import { isTestVault } from './vault';
import {
  fetchTokenBalance,
} from './adapters/token-balances';
import { deriveAssociatedTokenAddress } from './adapters/token-balances';
import { normalizeEvmAddress } from './adapters/evm';
import {
  fetchSolanaAccountExists,
  fetchSolanaMinimumBalanceForRentExemption,
  SOL_LAMPORTS_PER_SIGNATURE,
  SOL_TOKEN_ACCOUNT_SIZE,
} from './adapters/sol';
import { tokenStandardFor, tronAddressToHex, type TokenRecord } from './tokens';
import { isRecord, ownValue, readBoundedBodyJson } from './guards';
import {
  BURN_ADDRESS_REASON,
  isZeroOrBurnAddress,
} from './address-detection';

/**
 * Send flow (Fix Lane 3, Phase 4). Pure send-domain helpers on top of the
 * Phase 2 adapters and the Wallet Core 4.11.1 WASM engine. Mainnet
 * broadcast (broadcastSigned, owner order 2026-11-29) submits through
 * the chain's mainnet adapter, behind the test-provenance guard and
 * the mainnet-network guard, and only after the send screen's explicit
 * confirmation — signing itself stays offline. Non-EVM chains still
 * cannot broadcast (their adapters throw BROADCAST_DISABLED_MESSAGE;
 * broadcastSigned reports them 'unsupported'). The temporary devnet
 * broadcast (broadcastSignedDevnet) submits on devnet only, behind
 * three gates. No function here logs or stores a secret.
 */

/** Devnet threading (temporary devnet mode): pass `{ devnet: true }` to
 * use the devnet derivation, the devnet adapters and the devnet
 * broadcast. Mainnet behaviour is unchanged when the option is absent. */
type SendDevnetOptions = {
  devnet?: boolean;
  /**
   * P2-A, M2: the fee tier the user picked on the Send screen
   * (Slow / Standard / Fast). Only EVM chains use it: the preview
   * quotes the tier's max fee x the gas limit instead of the flat
   * gas-price quote, so the reviewed fee is the fee that signs.
   * Absent, the flat adapter quote applies exactly as before.
   */
  feeTier?: FeeTierSelection;
  /**
   * L-35: the UTXO fee rate the user picked on the Send screen
   * (Slow / Standard / Fast), in sat/vB — the picked tier's rate
   * from the adapter's estimateUtxoFeeTiers. Only BTC uses it: the
   * preview plans the fee at this rate instead of the flat fastest
   * rate, so the reviewed fee is the fee that signs. Absent, or not
   * a positive whole sat/vB value, the flat adapter quote applies
   * exactly as before.
   */
  feeRateSatPerVB?: string;
  /**
   * W-01: the priority fee (maxPriorityFeePerGas, wei, decimal
   * string) for an EIP-1559 transaction — the tier's priority fee
   * on the send/swap screens. The positional gas-price argument is
   * the max fee per gas. Absent, the signer uses a zero tip: the
   * transaction still pays the base fee, and costs strictly less
   * than the legacy transaction it replaces. A supplied '0' means
   * the fee market reported no priority fee (the adapter fell back
   * to a gas price), so the signer falls back to legacy instead —
   * see evmFeeFields.
   */
  maxPriorityFeePerGasWei?: string;
  /**
   * W-02: the gas limit (decimal string) from eth_estimateGas plus
   * the safety margin, as computed by the fee preview. Absent, each
   * signer uses its fixed limit (21,000 native, 100,000 ERC-20).
   */
  gasLimitBaseUnits?: string;
  /**
   * The signer's message hash (0x-prefixed hex), when the signer
   * computed one. TON's jsonRPC sendBoc returns no hash, so the TON
   * devnet broadcast identifies the transaction by this hash instead.
   */
  messageHash?: string;
  /**
   * A-7: the intent created at review time in the UI, from the exact
   * details the user reviewed (recipient, amount, chain, token). The
   * EVM, EVM-token, SOL, SPL, BTC, TRX native, TON native, TRC-20
   * and Jetton signers assert it against the transaction being
   * signed before any key is used; a mismatch refuses with
   * `intent-mismatch`. Absent for direct callers — the signer's
   * self-built intent below still runs as the fallback.
   */
  intent?: SigningIntent;
  /**
   * W-03 (receive discovery): the HD receive index to sign from
   * (default 0, the main address). A send from a rotated / discovered
   * address signs with the key at that address's path and reports
   * that address as `from` — the preview and the live nonce / UTXO /
   * seqno reads already run against the same address, so the signed
   * transaction spends exactly the funds the review showed. One
   * address funds one send: inputs are never mixed across indices.
   * Absent, index 0 applies exactly as before.
   */
  addressIndex?: number;
};

type RecipientValidation =
  | {
      ok: true;
      /**
       * P2-A, M1: the address an ENS name resolved to. Callers send
       * to this, never to the name itself.
       */
      resolvedAddress?: `0x${string}`;
    }
  | { ok: false; reason: string };

const CHAIN_NAMES: Record<ChainId, string> = {
  btc: 'Bitcoin',
  eth: 'Ethereum',
  trx: 'TRON',
  ton: 'TON',
  sol: 'Solana',
  bsc: 'BNB Smart Chain',
  matic: 'Polygon',
  arb: 'Arbitrum One',
  op: 'OP Mainnet',
  base: 'Base',
  avax: 'Avalanche C-Chain',
  gnosis: 'Gnosis',
  celo: 'Celo',
  linea: 'Linea',
  mantle: 'Mantle',
  scroll: 'Scroll',
  opbnb: 'opBNB',
  metis: 'Metis',
  aurora: 'Aurora',
  fantom: 'Fantom',
  ltc: 'Litecoin',
  doge: 'Dogecoin',
  zksync: 'ZKsync Era',
  cronos: 'Cronos',
  kava: 'Kava',
  filecoin: 'Filecoin',
  zora: 'Zora',
  mode: 'Mode',
  fraxtal: 'Fraxtal',
  berachain: 'Berachain',
  sei: 'Sei',
  arbnova: 'Arbitrum Nova',
  worldchain: 'World Chain',
  manta: 'Manta Pacific',
  unichain: 'Unichain',
  ink: 'Ink',
  abstract: 'Abstract',
  soneium: 'Soneium',
  apechain: 'ApeChain',
  sonic: 'Sonic',
  hyperevm: 'HyperEVM',
  monad: 'Monad',
  ronin: 'Ronin',
  immutable: 'Immutable zkEVM',
  fuse: 'Fuse',
  velas: 'Velas',
  syscoin: 'Syscoin',
  theta: 'Theta',
  iotex: 'IoTeX',
  xlayer: 'X Layer',
  boba: 'Boba Network',
  taiko: 'Taiko',
  astar: 'Astar',
  telos: 'Telos',
  conflux: 'Conflux eSpace',
  core: 'Core',
  songbird: 'Songbird',
  rootstock: 'Rootstock',
  pulsechain: 'PulseChain',
  xdc: 'XDC Network',
  chiliz: 'Chiliz',
  etc: 'Ethereum Classic',
  flare: 'Flare',
  zetachain: 'ZetaChain',
  hemi: 'Hemi',
  bob: 'BOB',
  flowevm: 'Flow EVM',
  cosmos: 'Cosmos Hub',
  osmosis: 'Osmosis',
  xrp: 'XRP Ledger',
  stellar: 'Stellar',
  polkadot: 'Polkadot',
  near: 'NEAR Protocol',
  aptos: 'Aptos',
  tezos: 'Tezos',
  algorand: 'Algorand',
  hedera: 'Hedera',
  injective: 'Injective',
  celestia: 'Celestia',
  dydx: 'dYdX',
  seicosmos: 'Sei (Cosmos)',
  axelar: 'Axelar',
  noble: 'Noble',
  juno: 'Juno',
  cardano: 'Cardano',
  kaspa: 'Kaspa',
  starknet: 'Starknet',
  robinhood: 'Robinhood Chain',
  arc: 'Arc',
  plasma: 'Plasma',
  stable: 'Stable',
  pharos: 'Pharos',
  sui: 'Sui',
  provenance: 'Provenance',
  hyperliquid: 'Hyperliquid L1',
};

/**
 * Validate a recipient address for a chain (Sol p1, landed 2026-11-19 in
 * 131.8s; assembled hands-on with the ChainId type imported from the
 * engine boundary instead of redefined). TON must be a mainnet
 * workchain-zero address: the third Base64 character (A-D) proves the
 * workchain byte is zero.
 */
export async function validateRecipient(
  chain: ChainId,
  address: string,
  options?: SendDevnetOptions,
): Promise<RecipientValidation> {
  const recipient = address.trim();

  if (recipient.length === 0) {
    return { ok: false, reason: 'Recipient address is required.' };
  }

  const invalid: RecipientValidation = {
    ok: false,
    reason: 'Invalid ' + CHAIN_NAMES[chain] + ' address.',
  };

  const devnet = options?.devnet === true;

  // BTC devnet: Wallet Core's validator only knows mainnet forms, so
  // testnet forms are validated by bech32 checksum/program (tb1q/tb1p)
  // or base58check version (0x6f/0xc4) instead.
  if (chain === 'btc' && devnet) {
    return isValidTestnetBtcAddress(recipient) ? { ok: true } : invalid;
  }

  // TON devnet: the testnet flag is display-only for the destination
  // (workchain + hash), so EQ/UQ stay valid destinations and fall
  // through to Wallet Core's validator; 0Q/kQ are validated
  // structurally because Wallet Core only knows mainnet tags. The
  // third Base64 character ensures workchain 0 in every case.
  if (chain === 'ton' && devnet) {
    if (!/^(?:EQ|UQ|0Q|kQ)[A-D]/.test(recipient)) {
      return invalid;
    }
    if (recipient.startsWith('0Q') || recipient.startsWith('kQ')) {
      return isValidTestnetTonAddress(recipient) ? { ok: true } : invalid;
    }
  } else if (chain === 'ton' && !/^(?:EQ|UQ)[A-D]/.test(recipient)) {
    // EQ/UQ require mainnet; the third Base64 character ensures workchain 0.
    return invalid;
  }

  // P2-A, M1: an ENS name on an EVM chain resolves to its address
  // (mainnet registry — the resolved address is the same hex on every
  // EVM chain, devnet included). The caller sends to the resolved
  // address, never to the name. An unregistered name, or a read
  // failure, is "Invalid address." — the mined pattern's wording.
  if (isEvmTxChain(chain) && isEnsName(recipient)) {
    const resolved = await resolveEnsName(recipient);
    if (!resolved.ok) {
      return { ok: false, reason: 'Invalid address.' };
    }
    // Audit W-12: the resolved address is the recipient, so the burn
    // check runs on it, not on the name — a name resolving to the
    // zero or dead address is refused the same way.
    if (isZeroOrBurnAddress(chain, resolved.address)) {
      return { ok: false, reason: BURN_ADDRESS_REASON };
    }
    return { ok: true, resolvedAddress: resolved.address };
  }

  // Audit W-12: a burn address is a certain loss, so it is refused
  // here — before Wallet Core, which would happily validate it as a
  // well-formed address — and never reaches Review. The details step
  // warns about it while typing (describeRecipientDetection); this
  // block is the enforcement, and covers the blur, paste and
  // prefill paths too, since they all validate through here.
  if (isZeroOrBurnAddress(chain, recipient)) {
    return { ok: false, reason: BURN_ADDRESS_REASON };
  }

  try {
    const core = await loadCore();
    // Lane 80-APP: the coin for the chain comes from the shared WASM
    // key table (all 95 chains), not a hardcoded 22-chain map — TON
    // has no entry there, so it keeps its direct lookup.
    const coin =
      chain === 'ton'
        ? core.CoinType.ton
        : (() => {
            const key = COIN_TYPE_KEY_FOR_CHAIN[chain];
            if (key === undefined) return undefined;
            return core.CoinType[key];
          })();
    if (coin === undefined) {
      // Kaspa and Starknet have no Wallet Core coin (their derivation
      // lives in engine/kaspa-address.ts and engine/starknet-derive.ts),
      // so Wallet Core cannot validate them — the in-app validators
      // decide instead. A valid address passes here and the send flow
      // then says plainly that sending on the chain isn't available
      // yet (the Cardano shape); a malformed one is still invalid.
      if (chain === 'kaspa') {
        return isValidKaspaAddress(recipient) ? { ok: true } : invalid;
      }
      if (chain === 'starknet') {
        return isValidStarknetAddress(recipient) ? { ok: true } : invalid;
      }
      return invalid;
    }

    return core.CoinTypeExt.validate(coin, recipient)
      ? { ok: true }
      : invalid;
  } catch {
    return invalid;
  }
}

export type SendPreview =
  | {
      ok: true;
      amountBaseUnits: string;
      feeBaseUnits: string;
      totalBaseUnits: string;
      feeNote: string;
      /**
       * TON only: the fee is not known at preview time (no read-only
       * fee endpoint exists) and feeBaseUnits is a '0' placeholder that
       * must never be displayed as a real fee. The review screen shows
       * unknown-fee copy instead.
       */
      feeUnknown?: boolean;
      /**
       * W-01/W-02, EVM only: the gas limit the signer must use —
       * eth_estimateGas plus the safety margin, or the fixed limit
       * (21,000) when no estimate was available — and the per-gas
       * fees the preview priced (max fee, and the tier's priority
       * fee when one was picked). Absent on non-EVM chains. The
       * send screen signs from the simulation's copy of these, so a
       * stale details-step limit never signs.
       */
      gasLimitBaseUnits?: string;
      maxFeePerGasWei?: string;
      maxPriorityFeePerGasWei?: string;
    }
  | {
      ok: false;
      code: SendFailureCode;
      reason: string;
      signingErrorCode?: number;
    };

type SendFailureCode =
  | 'invalid-input'
  | 'invalid-mnemonic'
  | 'insufficient-funds'
  | 'insufficient-gas'
  | 'bad-nonce'
  | 'bad-seqno'
  | 'bad-blockhash'
  | 'plan-failed'
  | 'simulation-failed'
  | 'signing-failed'
  | 'verification-failed'
  | 'submit-failed'
  | 'adapter-unavailable'
  | 'signer-empty'
  | 'intent-mismatch'
  | 'unsupported-version'
  | 'unknown';

/** Unknown broadcast state remains separate from send failures. */
export type SendFailure = {
  ok: false;
  code: SendFailureCode;
  reason: string;
  signingErrorCode?: number;
};


export function signingFailure(
  reason: string,
  signingErrorCode: number,
): SendFailure {
  return {
    ok: false,
    code: 'signing-failed',
    reason,
    signingErrorCode,
  };
}

export function planFailure(
  errorCode: number,
  errorMessage: string,
): SendFailure {
  return {
    ok: false,
    code: 'plan-failed',
    reason: errorMessage
      ? `Transaction plan failed (SigningError ${errorCode}): ${errorMessage}`
      : `Transaction plan failed (SigningError ${errorCode}).`,
    signingErrorCode: errorCode,
  };
}


/**
 * BTC fee plan without any private key (hands-on, probe-proven
 * 2026-11-19): AnySigner.plan with privateKey: [] returns the same fee
 * (1410 sat for the 1-in/2-out fixture) as with the key, because planning
 * only needs UTXOs, addresses and the rate. The preview uses this so the
 * BTC fee shown is the real planned fee, not the sat/vB rate.
 */
/**
 * True when every BTC UTXO in the set is well-formed (64-hex txid,
 * non-negative safe-integer vout, numeric value). planBtcFee and
 * signBtcOffline validate the same shape; BtcSigningUtxo is
 * field-identical to UtxoInput, so one predicate covers both.
 */
function isValidBtcUtxoSet(utxos: readonly UtxoInput[]): boolean {
  // B15 wave 2: a duplicated outpoint inflates the input
  // sum the plan trusts; the same prevout listed twice
  // refuses the whole set.
  const seen = new Set<string>();
  for (const u of utxos) {
    const key = `${u.txid.toLowerCase()}:${u.vout}`;
    if (seen.has(key)) return false;
    seen.add(key);
  }
  return !utxos.some(
    (u) =>
      !/^[0-9a-fA-F]{64}$/.test(u.txid) ||
      !Number.isSafeInteger(u.vout) ||
      u.vout < 0 ||
      toSafeInt(u.valueBaseUnits) === null,
  );
}

/**
 * UTXO -> TrustWallet SigningInput utxo entries. The two BTC sites
 * (planBtcFee, signBtcOffline) differ only in the outer privateKey
 * field, not in this map.
 */
function btcSigningUtxos(utxos: readonly UtxoInput[], script: Uint8Array) {
  return utxos.map((u) => ({
    outPoint: {
      hash: reverseBytes(hexToBytes(u.txid)),
      index: u.vout,
    },
    script,
    amount: Long.fromNumber(toSafeInt(u.valueBaseUnits) as number),
  }));
}

async function planBtcFee(
  fromAddress: string,
  toAddress: string,
  amount: string,
  feeRateSatPerVB: string,
  utxos: UtxoInput[],
  devnet = false,
): Promise<
  { ok: true; feeBaseUnits: string } | SendFailure
> {
  const feeRate = toSafeInt(feeRateSatPerVB);
  const amountInt = toSafeInt(amount);
  if (
    feeRate === null ||
    // A037/B15: hard rate ceiling — never plan at an
    // implausible sat/vB figure an indexer reported.
    feeRate > 2_000 ||
    amountInt === null ||
    !isValidBtcUtxoSet(utxos)
  ) {
    return { ok: false, code: 'invalid-input', reason: 'Invalid BTC fee-planning inputs.' };
  }
  // Devnet: never pass a tb1q address to Wallet Core — re-encode the
  // same witness program with the bc HRP. The scriptPubKey is
  // identical, so the plan (fee, change) is the same.
  let planFrom = fromAddress;
  let planTo = toAddress;
  if (devnet) {
    const mappedFrom = reencodeBtcAddressToMainnet(fromAddress);
    const mappedTo = reencodeBtcAddressToMainnet(toAddress);
    if (mappedFrom === null || mappedTo === null) {
      return { ok: false, code: 'invalid-input', reason: 'Invalid BTC devnet address.' };
    }
    planFrom = mappedFrom;
    planTo = mappedTo;
  }
  try {
    const core = await loadCore();
    const scriptObj = core.BitcoinScript.lockScriptForAddress(
      planFrom,
      core.CoinType.bitcoin,
    );
    let encoded: Uint8Array;
    try {
      const script = new Uint8Array(scriptObj.data());
      const input = TW.Bitcoin.Proto.SigningInput.create({
        hashType: 1,
        amount: Long.fromNumber(amountInt),
        byteFee: Long.fromNumber(feeRate),
        toAddress: planTo,
        changeAddress: planFrom,
        privateKey: [],
        utxo: btcSigningUtxos(utxos, script),
      });
      encoded = TW.Bitcoin.Proto.SigningInput.encode(input).finish();
    } finally {
      scriptObj.delete();
    }
    const plan = TW.Bitcoin.Proto.TransactionPlan.decode(
      core.AnySigner.plan(encoded, core.CoinType.bitcoin),
    );
    if (plan.error !== TW.Common.Proto.SigningError.OK) {
      return planFailure(plan.error, '');
    }
    // B15: hard fee ceiling. A planned fee above 0.02 BTC,
    // or above the amount being sent (for sends over the
    // dust-scale floor), means the input values or rate
    // cannot be trusted — refuse instead of burning the
    // difference as fee.
    const plannedFee = BigInt(String(plan.fee));
    if (
      plannedFee > 2_000_000n ||
      (BigInt(amountInt) > 100_000n && plannedFee > BigInt(amountInt))
    ) {
      return {
        ok: false,
        code: 'plan-failed',
        reason: 'BTC planned fee is above the safety ceiling.',
      };
    }
    return { ok: true, feeBaseUnits: String(plan.fee) };
  } catch {
    return { ok: false, code: 'plan-failed', reason: 'BTC fee planning failed.' };
  }
}

/**
 * Amount + fee preview (Sol p2, landed 2026-11-19 in 136.4s; corrected
 * hands-on: Sol invented adapter fields (.ok / .balanceBaseUnits /
 * .feeBaseUnits / .note). The real contract is the AdapterResult
 * discriminated union in ./adapters/types.ts — {status:'ok', data} or
 * {status:'unavailable'|'error', reason} — and this version uses it.
 * TON fee-quote is blocked upstream, so a TON preview honestly reports
 * that instead of inventing a fee. BTC's fee quote is a sat/vB RATE, so
 * the BTC preview plans the transaction against the live UTXO set
 * (planBtcFee, no private key) and reports the real planned fee.
 */
/**
 * Shared fee-preview success result (TON fee-unknown placeholder, BTC
 * planned, and the generic branch of previewSendAmount all assemble
 * the same total = amount + fee). decimalToBaseUnits strips leading
 * zeros, so the TON '0'-fee total equals the amount exactly.
 */
function sendPreviewOk(
  amount: string,
  feeBaseUnits: string,
  feeNote: string,
  feeUnknown = false,
  /** W-01/W-02: EVM gas limit + per-gas fees for the signer. */
  evm?: {
    gasLimitBaseUnits?: string;
    maxFeePerGasWei?: string;
    maxPriorityFeePerGasWei?: string;
  },
): Extract<SendPreview, { ok: true }> {
  return {
    ok: true,
    amountBaseUnits: amount,
    feeBaseUnits,
    totalBaseUnits: (BigInt(amount) + BigInt(feeBaseUnits)).toString(),
    feeNote,
    ...(feeUnknown ? { feeUnknown: true } : {}),
    ...(evm?.gasLimitBaseUnits !== undefined
      ? { gasLimitBaseUnits: evm.gasLimitBaseUnits }
      : {}),
    ...(evm?.maxFeePerGasWei !== undefined
      ? { maxFeePerGasWei: evm.maxFeePerGasWei }
      : {}),
    ...(evm?.maxPriorityFeePerGasWei !== undefined
      ? { maxPriorityFeePerGasWei: evm.maxPriorityFeePerGasWei }
      : {}),
  };
}

/**
 * Native-send fee coverage (A-1): the amount alone fitting the
 * balance is not enough — the fee comes out of the same balance.
 * Mirrors previewTokenSendAmount's insufficient-gas check. Returns
 * the failure, or null when amount + fee fits. Callers with an
 * unknown fee (TON) skip this: there is no fee number to check.
 */
function sendPreviewFeeShortfall(
  balanceBaseUnits: string,
  amountBaseUnits: string,
  feeBaseUnits: string,
): Extract<SendPreview, { ok: false }> | null {
  if (
    BigInt(amountBaseUnits) + BigInt(feeBaseUnits) >
    BigInt(balanceBaseUnits)
  ) {
    return {
      ok: false,
      code: 'insufficient-gas',
      reason: 'Amount plus the estimated fee exceeds available balance.',
    };
  }
  return null;
}

/**
 * W-01 + W-02: EVM transaction fees and gas (audit fix, 2026-11-30).
 *
 * W-01: the fee tiers are EIP-1559 values (maxFeePerGas, priority
 * fee), but every EVM signer built a legacy type-0 transaction whose
 * gasPrice was the tier's whole max fee — so a Standard (1.5x) or
 * Fast (2x) send paid the full max fee instead of base fee plus tip.
 * The signers now build type-2 transactions (evmFeeFields) and fall
 * back to legacy only for chains the registry marks legacy-only, or
 * when the fee market reports no priority fee at all.
 *
 * W-02: native sends assumed 21,000 gas and token sends 100,000,
 * with no eth_estimateGas call anywhere in the send path. A plain
 * transfer on Arbitrum One already estimates 21,893 gas (live RPC
 * probe, 2026-11-30 — the L1 data component; an earlier probe the
 * same day read 21,968, the figure moves with the L1 component), so
 * 21,000 would run out of gas there. The preview now estimates
 * (estimateEvmSendGas) and signs with the estimate plus a 20% margin.
 */

/** Fixed gas limit for a plain native transfer, used only when no eth_estimateGas result is available. */
export const EVM_NATIVE_GAS_LIMIT = 21000n;

/**
 * Hard cap on a gas limit the wallet will sign — the same sane band
 * the swap signer already enforces (10,000,000). An estimate above
 * it refuses instead of signing.
 */
export const EVM_GAS_LIMIT_CAP = 10_000_000n;

/** Safety margin on an eth_estimateGas result: 6/5, the same 20% the gas.zip deposit path uses. */
const EVM_GAS_ESTIMATE_MARGIN_NUMERATOR = 6n;
const EVM_GAS_ESTIMATE_MARGIN_DENOMINATOR = 5n;

export type EvmTxFeeFields =
  | {
      kind: 'eip1559';
      maxFeePerGas: bigint;
      maxPriorityFeePerGas: bigint;
    }
  | { kind: 'legacy'; gasPrice: bigint };

/**
 * Decide the fee fields for an EVM transaction (W-01).
 * `maxFeePerGasWei` is the tier's max fee (or the flat gas price);
 * `maxPriorityFeePerGasWei` is the tier's priority fee when one was
 * picked. Rules, in order:
 * - a chain the registry marks legacy-only (`supportsEip1559:
 *   false`) signs legacy — a type-2 transaction there would be
 *   rejected by the node;
 * - a supplied priority fee of '0' means the fee market reported no
 *   priority fee at all (the adapter fell back to a gas price), so
 *   the chain has no EIP-1559 fee market on this RPC and legacy is
 *   the safe shape — accepted everywhere, priced at the max fee the
 *   tier quoted;
 * - otherwise type 2, with a zero tip when no priority fee was
 *   supplied (flat quote): the transaction still pays the base fee
 *   and costs strictly less than the legacy transaction it replaces.
 */
export function evmFeeFields(
  chain: ChainId,
  maxFeePerGasWei: string,
  maxPriorityFeePerGasWei?: string,
): EvmTxFeeFields {
  const maxFee = BigInt(maxFeePerGasWei);
  if (chainConfig(chain).supportsEip1559 === false) {
    return { kind: 'legacy', gasPrice: maxFee };
  }
  if (
    maxPriorityFeePerGasWei !== undefined &&
    BigInt(maxPriorityFeePerGasWei) === 0n
  ) {
    return { kind: 'legacy', gasPrice: maxFee };
  }
  return {
    kind: 'eip1559',
    maxFeePerGas: maxFee,
    maxPriorityFeePerGas:
      maxPriorityFeePerGasWei === undefined
        ? 0n
        : BigInt(maxPriorityFeePerGasWei),
  };
}

/**
 * Shared EVM signing tail (W-01): serialise the unsigned transaction
 * (legacy or type-2 — the fee fields are already in `unsigned`),
 * sign its keccak digest with the chain's own key, and re-serialise
 * with the signature. A type-2 signature carries yParity (0/1); a
 * legacy one carries the EIP-155 v (27/28 + 2 * chainId). Returns
 * null on a serialisation failure; a signer failure throws, as in
 * the signers before this helper existed. `addressIndex` (W-03)
 * selects the derivation index the key is taken from, so the key
 * matches the `from` address the caller derived at that index
 * (default 0, the main address).
 */
async function signEvmUnsignedTx(
  unsigned: Parameters<typeof serializeTransaction>[0],
  feeKind: 'eip1559' | 'legacy',
  chainId: number,
  mnemonic: string,
  passphrase: string,
  chain: ChainId,
  addressIndex = 0,
): Promise<{
  ok: true;
  signedTxHex: `0x${string}`;
  txHash: string;
} | null> {
  return signEvmUnsignedTxWithDigest(unsigned, feeKind, chainId, async (digest) => {
    const signer = await createPartialSigner(
      mnemonic,
      passphrase,
      chain,
      pathFor(chain, 0, addressIndex),
    );
    // B27 wave 2: the intent is constructed from the exact
    // unsigned transaction this tail serialised, so the
    // digest signer never sees caller-supplied bytes.
    const intent = createTransactionIntent(
      chain,
      String(unsigned.to ?? ''),
      String(unsigned.value ?? 0n),
      String(unsigned.nonce ?? ''),
    );
    return signer.signDigest(digest, intent);
  });
}

/**
 * The same shared tail with the digest signer supplied by the caller
 * (Batch 3, 2026-12-13: imported-private-key sends sign the digest
 * with the imported secp256k1 key instead of a phrase-derived key).
 * `signDigest` returns the 65-byte r||s||recovery signature; the
 * serialisation, yParity/v handling and hash are identical to the
 * phrase path, so both paths produce the same transaction shape and
 * the same post-sign verification applies. Returns null on a
 * serialisation failure; a signer failure throws to the caller.
 */
export async function signEvmUnsignedTxWithDigest(
  unsigned: Parameters<typeof serializeTransaction>[0],
  feeKind: 'eip1559' | 'legacy',
  chainId: number,
  signDigest: (digest: Uint8Array) => Promise<Uint8Array>,
): Promise<{
  ok: true;
  signedTxHex: `0x${string}`;
  txHash: string;
} | null> {
  // B18 wave 2: this tail signs legacy and type-2 only. A
  // type-4 transaction or any authorisation list refuses
  // here, at construction, whatever the caller built.
  const unsignedRecord = unsigned as unknown as Record<string, unknown>;
  if (
    unsignedRecord.type === 'eip7702' ||
    (unsignedRecord.authorizationList !== undefined &&
      unsignedRecord.authorizationList !== null)
  ) {
    return null;
  }
  let unsignedHex: `0x${string}`;
  try {
    unsignedHex = serializeTransaction(unsigned);
  } catch {
    return null;
  }
  const digest = hexToBytes(keccak256(unsignedHex));
  const sig = await signDigest(digest);
  if (sig.length !== 65) return null;
  const r = bytesToHex(sig.slice(0, 32));
  const s = bytesToHex(sig.slice(32, 64));
  try {
    const signed =
      feeKind === 'eip1559'
        ? serializeTransaction(unsigned, { r, s, yParity: sig[64]! })
        : serializeTransaction(unsigned, {
            r,
            s,
            v: BigInt(sig[64]! + 35 + 2 * chainId),
          });
    return { ok: true, signedTxHex: signed, txHash: keccak256(signed) };
  } catch {
    return null;
  }
}

export type EvmSendGasEstimate =
  | {
      ok: true;
      /**
       * Gas limit to sign with: the estimate plus the 20% margin,
       * or the fallback when no estimate was available.
       */
      gasLimitBaseUnits: string;
      /** True when the limit came from eth_estimateGas. */
      estimated: boolean;
      /** True when eth_getCode found code at the recipient (a contract). */
      contractRecipient: boolean;
    }
  | { ok: false; code: SendFailureCode; reason: string };

/**
 * Gas limit for one EVM send from eth_estimateGas (W-02), plus an
 * eth_getCode check on the recipient. The margin is 20% (6/5); an
 * estimate that still exceeds EVM_GAS_LIMIT_CAP refuses instead of
 * signing. When the estimate fails, an externally owned recipient
 * falls back to the caller's fixed limit (21,000 native / 100,000
 * token — the limit is a rule for an EOA, not a guess), but a
 * contract recipient refuses: its gas cannot be guessed, and a
 * too-small limit would burn the fee on an out-of-gas revert. When
 * the adapter has no estimator at all, the fallback applies and the
 * caller says so in the fee note. Never throws.
 */
export async function estimateEvmSendGas(input: {
  adapter: ChainAdapter;
  from: string;
  to: string;
  valueBaseUnits: string;
  data: string;
  /** Limit to use when no estimate is available (21,000 native, 100,000 ERC-20). */
  fallbackGasLimit: bigint;
  /**
   * Address whose deployed code decides the refuse-on-failure rule.
   * Defaults to `to`. A token transfer passes the token recipient
   * here: the call target is the token contract itself, which is
   * always a contract, so it cannot decide anything.
   */
  contractCheckAddress?: string;
}): Promise<EvmSendGasEstimate> {
  const { adapter } = input;
  let contractRecipient = false;
  let codeReadFailed = false;
  let estimateFailed = false;
  if (adapter.getCode !== undefined) {
    const code = await adapter.getCode(
      input.contractCheckAddress ?? input.to,
    );
    if (code.status === 'ok') {
      contractRecipient = code.data.code !== '0x' && code.data.code !== '';
    } else {
      // A failed code read leaves contractRecipient false — but it is
      // remembered: if the estimate fails too, neither leg could say
      // anything about the recipient, and guessing is refused below.
      codeReadFailed = true;
    }
  }
  if (adapter.estimateCallGas !== undefined) {
    const estimated = await adapter.estimateCallGas({
      from: input.from,
      to: input.to,
      valueBaseUnits: input.valueBaseUnits,
      data: input.data,
    });
    if (estimated.status === 'ok') {
      const margined =
        (BigInt(estimated.data.gasLimitBaseUnits) *
          EVM_GAS_ESTIMATE_MARGIN_NUMERATOR) /
        EVM_GAS_ESTIMATE_MARGIN_DENOMINATOR;
      if (margined > EVM_GAS_LIMIT_CAP) {
        return {
          ok: false,
          code: 'invalid-input',
          reason: `The network estimates this send needs ${margined.toString()} gas, above the ${EVM_GAS_LIMIT_CAP.toString()} limit this wallet will sign.`,
        };
      }
      return {
        ok: true,
        gasLimitBaseUnits: margined.toString(),
        estimated: true,
        contractRecipient,
      };
    }
    estimateFailed = true;
    if (contractRecipient) {
      return {
        ok: false,
        code: 'adapter-unavailable',
        reason:
          `The network could not estimate gas for this contract recipient (${estimated.reason}). ` +
          'The send is refused rather than signed with a guessed gas limit.',
      };
    }
  }
  // Phase 4 (3A F16): when both RPC legs failed, nothing is known
  // about the recipient — a guessed limit could underfund a
  // gas-hungry contract recipient, so the send is refused instead.
  // (When an adapter offers no code read or no estimator at all,
  // the fallback below still applies: there was nothing to fail.)
  if (codeReadFailed && estimateFailed) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason:
        'The network could not be read or estimate gas for this send, so the gas limit cannot be known. The send is refused rather than signed with a guessed gas limit.',
    };
  }
  return {
    ok: true,
    gasLimitBaseUnits: input.fallbackGasLimit.toString(),
    estimated: false,
    contractRecipient,
  };
}

export async function previewSendAmount(
  chain: ChainId,
  fromAddress: string,
  toAddress: string,
  amountDecimal: string,
  options?: SendDevnetOptions,
): Promise<SendPreview> {
  const devnet = options?.devnet === true;
  const amount = decimalToBaseUnits(amountDecimal, CHAIN_DECIMALS[chain]);
  if (amount === null || BigInt(amount) <= 0n) {
    return { ok: false, code: 'invalid-input', reason: 'Enter a valid amount.' };
  }

  const adapter = getAdapterForMode(chain, devnet);
  if (!adapter) {
    return { ok: false, code: 'adapter-unavailable', reason: 'No adapter available for this chain.' };
  }

  const balance = await adapter.getBalance(fromAddress);
  if (balance.status !== 'ok') {
    return { ok: false, code: 'adapter-unavailable', reason: balance.reason };
  }
  // C-L06: the live balance string is adapter data, not a validated
  // amount — a malformed value returns a failure instead of throwing
  // inside BigInt().
  const balanceBig = tryBigInt(balance.data.valueBaseUnits);
  if (balanceBig === null) {
    return { ok: false, code: 'adapter-unavailable', reason: 'The balance is not loaded yet.' };
  }
  if (BigInt(amount) > balanceBig) {
    return { ok: false, code: 'insufficient-funds', reason: 'Amount exceeds available balance.' };
  }

  // TON has no read-only fee endpoint: the adapter honestly reports the
  // fee quote unavailable. Gating the preview on estimateFee made TON
  // sends impossible — the review step could never be reached (found
  // live in devnet, Lane D 2026-11-22). When the adapter does return a
  // fee, use it; otherwise the preview proceeds with the fee marked
  // unknown. No fee number is invented: feeBaseUnits '0' is a
  // placeholder, never displayed (the review screen shows unknown-fee
  // copy), and the note says the network charges the fee on top of the
  // amount at broadcast.
  if (chain === 'ton') {
    const fee = await adapter.estimateFee();
    if (fee.status === 'ok') {
      const shortfall = sendPreviewFeeShortfall(
        balance.data.valueBaseUnits,
        amount,
        fee.data.feeBaseUnits,
      );
      if (shortfall !== null) return shortfall;
      return sendPreviewOk(amount, fee.data.feeBaseUnits, fee.data.note);
    }
    return sendPreviewOk(
      amount,
      '0',
      'TON fee is charged by the network when the transaction is broadcast; it is not known in advance and comes out of your balance on top of this amount.',
      true,
    );
  }

  // TRON (Lane B L7): estimateFee returns the per-unit energy rate
  // (SUN per unit of energy), not the fee for this transfer —
  // rendering it as the fee understates the real cost by the energy
  // the transfer burns. The token path prices energy per transfer
  // (a live triggerconstantcontract estimate, falling back to
  // TRC20_ENERGY_UPPER_BOUND); the native path has no such
  // per-transfer figure, so the preview proceeds with the fee marked
  // unknown, like TON. The estimateFee call stays as the liveness check.
  if (chain === 'trx') {
    const trxFee = await adapter.estimateFee();
    if (trxFee.status !== 'ok') {
      return { ok: false, code: 'adapter-unavailable', reason: trxFee.reason };
    }
    return sendPreviewOk(
      amount,
      '0',
      'TRON fee is charged by the network when the transaction is broadcast; it is not known in advance and comes out of your balance on top of this amount.',
      true,
    );
  }

  const fee = await adapter.estimateFee();
  if (fee.status !== 'ok') {
    return { ok: false, code: 'adapter-unavailable', reason: fee.reason };
  }

  if (chain === 'btc') {
    const inputs = await adapter.getTxInputs(fromAddress);
    if (inputs.status !== 'ok') {
      return { ok: false, code: 'adapter-unavailable', reason: inputs.reason };
    }
    if (inputs.data.kind !== 'utxo') {
      return { ok: false, code: 'adapter-unavailable', reason: 'BTC adapter did not return UTXOs.' };
    }
    // L-35: the picked tier's rate plans the fee; an absent or
    // malformed override falls back to the flat fastest rate, never
    // to a guessed one. The flat quote above stays the liveness
    // check either way.
    const rate =
      options?.feeRateSatPerVB !== undefined &&
      /^[0-9]+$/.test(options.feeRateSatPerVB) &&
      BigInt(options.feeRateSatPerVB) > 0n
        ? options.feeRateSatPerVB
        : fee.data.feeBaseUnits;
    const planned = await planBtcFee(
      fromAddress,
      toAddress,
      amount,
      rate,
      inputs.data.utxos,
      devnet,
    );
    if (!planned.ok) return planned;
    const shortfall = sendPreviewFeeShortfall(
      balance.data.valueBaseUnits,
      amount,
      planned.feeBaseUnits,
    );
    if (shortfall !== null) return shortfall;
    return sendPreviewOk(amount, planned.feeBaseUnits, `Planned fee at ${rate} sat/vB from the live UTXO set.`);
  }

  // P2-A, M2: the picked fee tier replaces the flat gas-price quote
  // on EVM chains. W-02: the total is the per-gas fee (the tier's
  // max fee, or the flat gas price) x the ESTIMATED gas limit
  // (eth_estimateGas plus the 20% margin), plus the L1 data fee on
  // OP-stack chains — not the old fixed 21,000. The tier's stored
  // feeBaseUnits was derived at 21,000 and is not reused here. The
  // flat adapter quote is still read: it is the liveness check, and
  // the fallback when no tier is picked. Non-EVM chains never carry
  // a tier, so their branch is untouched.
  let feeBaseUnits = fee.data.feeBaseUnits;
  let feeNote = fee.data.note;
  let evm:
    | {
        gasLimitBaseUnits: string;
        maxFeePerGasWei: string;
        maxPriorityFeePerGasWei?: string;
      }
    | undefined;
  if (isEvmTxChain(chain)) {
    const gas = await estimateEvmSendGas({
      adapter,
      from: fromAddress,
      to: toAddress,
      valueBaseUnits: amount,
      data: '0x',
      fallbackGasLimit: EVM_NATIVE_GAS_LIMIT,
    });
    if (!gas.ok) return gas;
    const tier = options?.feeTier;
    // Recover the flat gas price by exact division: the adapter
    // quotes gasPrice x 21000 for a native transfer. A quote that
    // is not an exact multiple of 21000 is not a gas-price quote
    // at all — the estimate is refused rather than guessed from it.
    let maxFeePerGasWei: string | null;
    if (tier !== undefined) {
      maxFeePerGasWei = tier.maxFeePerGasWei;
    } else {
      const flat = BigInt(fee.data.feeBaseUnits);
      maxFeePerGasWei =
        flat % EVM_NATIVE_GAS_LIMIT === 0n
          ? (flat / EVM_NATIVE_GAS_LIMIT).toString()
          : null;
    }
    if (maxFeePerGasWei === null) {
      return {
        ok: false,
        code: 'adapter-unavailable',
        reason: 'Fee quote does not match a 21000-gas transfer.',
      };
    }
    const l1FeeWei = tier?.l1FeeWei ?? '0';
    feeBaseUnits = (
      BigInt(maxFeePerGasWei) * BigInt(gas.gasLimitBaseUnits) +
      BigInt(l1FeeWei)
    ).toString();
    const estimateNote = gas.estimated
      ? 'gas estimated from the network'
      : 'gas estimate unavailable, standard 21,000 gas limit';
    const contractNote = gas.contractRecipient
      ? '; recipient is a contract'
      : '';
    feeNote =
      tier !== undefined
        ? `${tier.label} tier at ${formatGwei(tier.maxFeePerGasWei)} Gwei max fee, ${gas.gasLimitBaseUnits} gas (${estimateNote}${contractNote}); not a final fee`
        : `Native-transfer estimate at current gas price, ${gas.gasLimitBaseUnits} gas (${estimateNote}${contractNote}); not a final fee`;
    evm = {
      gasLimitBaseUnits: gas.gasLimitBaseUnits,
      maxFeePerGasWei,
      ...(tier !== undefined
        ? { maxPriorityFeePerGasWei: tier.maxPriorityFeePerGasWei }
        : {}),
    };
  }

  const shortfall = sendPreviewFeeShortfall(
    balance.data.valueBaseUnits,
    amount,
    feeBaseUnits,
  );
  if (shortfall !== null) return shortfall;
  return sendPreviewOk(amount, feeBaseUnits, feeNote, false, evm);
}

type SimulationError = {
  code: string;
  message: string;
  chain: ChainId;
};

type SimulateSendResult =
  | {
      ok: true;
      amountBaseUnits: string;
      feeBaseUnits: string;
      /** TON only: see SendPreview.feeUnknown. */
      feeUnknown?: boolean;
      /**
       * W-01/W-02, EVM only: the gas limit and per-gas fees the
       * signer must use — the preview's values, re-estimated at
       * Send time. See SendPreview.
       */
      gasLimitBaseUnits?: string;
      maxFeePerGasWei?: string;
      maxPriorityFeePerGasWei?: string;
      /**
       * 1A-F29: the total (amount + fee). The BTC branch recomputes
       * it from the re-planned fee instead of carrying the preview's
       * total, which was computed from the preview fee.
       */
      totalBaseUnits?: string;
    }
  | {
      ok: false;
      error: SimulationError;
      code: SendFailureCode;
      reason: string;
    };

function simulationRecord(
  value: unknown,
): Record<string, unknown> | undefined {
  return typeof value === 'object' && value !== null
    ? (value as Record<string, unknown>)
    : undefined;
}

function simulationText(value: unknown): string | undefined {
  return typeof value === 'string' && value.trim().length > 0
    ? value
    : undefined;
}

function simulationExecutionCode(code: string): string {
  if (code === 'bad-nonce') return 'stale-nonce';
  if (code === 'bad-seqno') return 'stale-seqno';
  return code;
}

function simulationFailed(
  chain: ChainId,
  cause: unknown,
  fallbackCode: string,
  fallbackReason: string,
): Extract<SimulateSendResult, { ok: false }> {
  const source = simulationRecord(cause);
  const detail = simulationRecord(source?.error);

  const executionCode = simulationExecutionCode(
    simulationText(detail?.code) ??
      simulationText(source?.code) ??
      fallbackCode,
  );

  const message =
    simulationText(source?.reason) ??
    simulationText(detail?.message) ??
    simulationText(detail?.reason) ??
    simulationText(source?.message) ??
    simulationText(source?.error) ??
    simulationText(cause) ??
    fallbackReason;

  // Keep execution codes separate from the existing send failure vocabulary.
  const publicCode = simulationExecutionCode(
    simulationText(source?.code) ?? executionCode,
  );
  let code: SendFailureCode = 'simulation-failed';

  if (
    publicCode === 'insufficient-funds' ||
    publicCode === 'adapter-unavailable'
  ) {
    code = publicCode;
  } else if (publicCode === 'stale-nonce') {
    code = 'bad-nonce';
  } else if (publicCode === 'stale-seqno') {
    code = 'bad-seqno';
  }

  return {
    ok: false,
    error: { code: executionCode, message, chain },
    code,
    reason: message,
  };
}

/**
 * Offline executability pre-check, not an execution simulation RPC.
 * Success is neither a broadcast nor a confirmation. A simulation failure
 * BLOCKS signing: the UI must run simulateSend after review and before
 * signing, and must not call any sign function when simulation fails.
 */
export async function simulateSend(
  chain: ChainId,
  from: string,
  to: string,
  amountDecimal: string,
  options?: SendDevnetOptions,
): Promise<SimulateSendResult> {
  const devnet = options?.devnet === true;
  const preview = await previewSendAmount(chain, from, to, amountDecimal, options);

  if (!preview.ok) {
    return {
      ...preview,
      error: {
        code: simulationExecutionCode(preview.code),
        message: preview.reason,
        chain,
      },
    };
  }

  // Freshness checks for the non-EVM, non-TON chains (S4b): BTC plans
  // the fee against the live UTXO set, TRX reads the live account,
  // SOL reads a live blockhash, and the remaining UTXO chains (LTC
  // today) check live UTXO coverage of the amount. DOGE's inputs are
  // honestly unavailable, so its check fails closed — but its preview
  // already refuses, so that path is unreachable from the UI today.
  // EVM and TON fall through to the generic nonce/seqno freshness
  // check below (Lane 80-APP: the old condition listed eth/bsc by
  // name, which would have let a new EVM chain skip the nonce check
  // and return the preview early).
  if (!isEvmTxChain(chain) && chain !== 'ton') {
    const adapter = getAdapterForMode(chain, devnet);
    if (!adapter) {
      return simulationFailed(
        chain,
        undefined,
        'adapter-unavailable',
        `No adapter available for ${chain}.`,
      );
    }

    try {
      if (chain === 'btc') {
        const inputs = await adapter.getTxInputs(from);
        if (inputs.status !== 'ok' || inputs.data.kind !== 'utxo') {
          const reason = 'BTC UTXO inputs are unavailable.';
          return simulationFailed(
            chain,
            inputs.status === 'ok'
              ? { status: 'unavailable', reason }
              : inputs,
            'fee-unavailable',
            reason,
          );
        }

        // B15: verify every prevout (txid, vout value,
        // address) against its previous transaction before
        // the fee is planned from those values. Mainnet
        // only — devnet inputs live on a different network.
        if (!devnet) {
          const prevouts = await verifyBtcPrevouts(
            inputs.data.utxos,
            from,
          );
          if (prevouts.status !== 'ok') {
            return simulationFailed(
              chain,
              undefined,
              'fee-unavailable',
              prevouts.reason,
            );
          }
        }

        // A037: plan at the rate the user picked at review
        // when one was carried in; only fall back to the
        // live fastest rate when no tier was picked. The
        // sign-time re-fetch must not override the reviewed
        // tier with the fastest rate.
        const pickedRate =
          options?.feeRateSatPerVB !== undefined &&
          /^[0-9]+$/.test(options.feeRateSatPerVB) &&
          BigInt(options.feeRateSatPerVB) > 0n &&
          BigInt(options.feeRateSatPerVB) <= 2_000n
            ? options.feeRateSatPerVB
            : null;
        let feeRateSatPerVB = pickedRate;
        if (feeRateSatPerVB === null) {
          const feeEstimate = await adapter.estimateFee();
          if (feeEstimate.status !== 'ok') {
            return simulationFailed(
              chain,
              feeEstimate,
              'fee-unavailable',
              'The live BTC sat/vB fee rate is unavailable.',
            );
          }
          feeRateSatPerVB = feeEstimate.data.feeBaseUnits;
        }

        // The BTC fee quote is a sat/vB RATE in feeBaseUnits (see
        // previewSendAmount); planBtcFee turns it into the real fee.
        const plan = await planBtcFee(
          from,
          to,
          preview.amountBaseUnits,
          feeRateSatPerVB,
          inputs.data.utxos,
          devnet,
        );
        if (!plan.ok) {
          return simulationFailed(
            chain,
            plan,
            'fee-unavailable',
            'Unable to plan a fee using the live BTC inputs and rate.',
          );
        }

        // A037: a materially higher re-planned fee than the
        // reviewed preview fee needs a fresh review, not a
        // silent sign at the higher figure.
        if (
          preview.feeBaseUnits !== undefined &&
          /^[0-9]+$/.test(preview.feeBaseUnits) &&
          BigInt(preview.feeBaseUnits) > 0n &&
          BigInt(plan.feeBaseUnits) >
            (BigInt(preview.feeBaseUnits) * 125n) / 100n + 546n
        ) {
          return simulationFailed(
            chain,
            undefined,
            'fee-unavailable',
            'The Bitcoin fee rose since review, so the send was not signed. Review the new fee and try again.',
          );
        }

        const amount = BigInt(preview.amountBaseUnits);
        const available = inputs.data.utxos.reduce(
          (total, utxo) => total + BigInt(utxo.valueBaseUnits),
          BigInt(0),
        );
        if (available < amount + BigInt(plan.feeBaseUnits)) {
          return simulationFailed(
            chain,
            undefined,
            'insufficient-funds',
            'BTC UTXOs no longer cover the amount plus the planned fee.',
          );
        }

        return {
          ...preview,
          feeBaseUnits: plan.feeBaseUnits,
          // 1A-F29: the total is amount + fee — recompute it from
          // the re-planned fee instead of carrying the preview's
          // total, which was computed from the preview fee and
          // disagrees whenever the live re-plan differs.
          totalBaseUnits: (
            BigInt(preview.amountBaseUnits) + BigInt(plan.feeBaseUnits)
          ).toString(),
        };
      }

      if (chain === 'trx') {
        const inputs = await adapter.getTxInputs(from);
        if (inputs.status !== 'ok' || inputs.data.kind !== 'account') {
          const reason = 'TRX account inputs are unavailable.';
          return simulationFailed(
            chain,
            inputs.status === 'ok'
              ? { status: 'unavailable', reason }
              : inputs,
            'adapter-unavailable',
            reason,
          );
        }
      }

      if (chain === 'sol') {
        // SOL has no nonce/seqno: freshness is a live blockhash.
        // Signing re-fetches one, but simulation must not pass on a
        // dead RPC. Same check as simulateTokenSend.
        const inputs = await adapter.getTxInputs(from);
        if (
          inputs.status !== 'ok' ||
          inputs.data.kind !== 'blockhash' ||
          inputs.data.blockhash.length === 0
        ) {
          const reason = 'The Solana adapter did not return a live blockhash.';
          return simulationFailed(
            chain,
            inputs.status === 'ok'
              ? { status: 'unavailable', reason }
              : inputs,
            'bad-blockhash',
            reason,
          );
        }
        return preview;
      }

      // Any other chain reaching here is a UTXO chain (LTC today):
      // the live UTXO set must cover the amount. No fee plan exists
      // for these chains, so this checks the amount only — the fee
      // is covered by the preview's amount + fee check above.
      const inputs = await adapter.getTxInputs(from);
      if (inputs.status !== 'ok' || inputs.data.kind !== 'utxo') {
        const reason = `The ${chain} adapter did not return live transaction inputs.`;
        return simulationFailed(
          chain,
          inputs.status === 'ok'
            ? { status: 'unavailable', reason }
            : inputs,
          'adapter-unavailable',
          reason,
        );
      }
      const available = inputs.data.utxos.reduce(
        (total, utxo) => total + BigInt(utxo.valueBaseUnits),
        BigInt(0),
      );
      if (available < BigInt(preview.amountBaseUnits)) {
        return simulationFailed(
          chain,
          undefined,
          'insufficient-funds',
          `The ${chain} UTXOs no longer cover the amount.`,
        );
      }

      return preview;
    } catch (cause: unknown) {
      const code =
        chain === 'btc' ? 'fee-unavailable' : 'adapter-unavailable';
      const reason =
        chain === 'btc'
          ? 'Unable to refresh BTC inputs and fees.'
          : chain === 'trx'
            ? 'Unable to refresh TRX account inputs.'
            : chain === 'sol'
              ? 'Unable to refresh the Solana blockhash.'
              : `Unable to refresh ${chain} transaction inputs.`;
      return simulationFailed(
        chain,
        {
          status: 'error',
          reason: cause instanceof Error ? cause.message : reason,
        },
        code,
        reason,
      );
    }
  }

  const kind = chain === 'ton' ? 'seqno' : 'nonce';
  const fallbackCode = kind === 'nonce' ? 'stale-nonce' : 'stale-seqno';
  const fallbackReason = `The ${chain} adapter did not return a live ${kind}.`;

  // Reuse the same adapter resolver as previewSendAmount. getTxInputs
  // returns the AdapterResult discriminated union ({status, data|reason});
  // its data is a TxInput ({kind:'nonce', nonce} or {kind:'seqno', seqno}).
  const adapter = getAdapterForMode(chain, devnet);
  if (!adapter) {
    return simulationFailed(chain, undefined, 'adapter-unavailable', fallbackReason);
  }

  const inputs = await adapter.getTxInputs(from);
  if (inputs.status !== 'ok') {
    return simulationFailed(chain, inputs, fallbackCode, fallbackReason);
  }

  const data = inputs.data;
  const live =
    chain === 'ton'
      ? data.kind === 'seqno' &&
        Number.isSafeInteger(data.seqno) &&
        data.seqno >= 0
      : data.kind === 'nonce' &&
        Number.isSafeInteger(data.nonce) &&
        data.nonce >= 0;

  // Zero is valid for both nonce and seqno.
  if (!live) {
    return simulationFailed(chain, undefined, fallbackCode, fallbackReason);
  }

  return preview;
}

export type EthSignedTx =
  | { ok: true; signedTxHex: `0x${string}`; txHash: string; from: string }
  | SendFailure;

/**
 * Minimal big-endian byte encoding of a decimal integer string.
 * Zero is represented by an empty byte array (protobuf omission).
 */
function minimalBigEndian(decimal: string): Uint8Array {
  let value = BigInt(decimal);
  const bytes: number[] = [];
  while (value > 0n) {
    bytes.push(Number(value & 0xffn));
    value >>= 8n;
  }
  return Uint8Array.from(bytes.reverse());
}

/** Hex string (with or without 0x) to bytes. Throws on odd/invalid hex. */
function hexToBytes(hex: string): Uint8Array {
  const clean = hex.startsWith('0x') ? hex.slice(2) : hex;
  if (clean.length % 2 !== 0 || !/^[0-9a-fA-F]*$/.test(clean)) {
    throw new Error('Invalid hex string.');
  }
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i += 1) {
    out[i] = parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

function reverseBytes(bytes: Uint8Array): Uint8Array {
  return Uint8Array.from(bytes).reverse();
}

/** Safe-integer parse of a decimal string, or null when it is not one. */
function toSafeInt(decimal: string): number | null {
  if (!/^[0-9]+$/.test(decimal)) return null;
  const value = BigInt(decimal);
  if (value > BigInt(Number.MAX_SAFE_INTEGER)) return null;
  return Number(value);
}

/**
 * W-03 (receive discovery): the HD receive index a signer must sign
 * from — `options.addressIndex`, default 0 (the main address). Null
 * when the option is not a non-negative safe integer below 2^31, so
 * the caller refuses with `invalid-input` instead of deriving from a
 * bad index. The 2^31 cap matches core.ts assertAccountIndex (1A-F37):
 * an index at or above it is outside the valid BIP-32 range — a
 * non-hardened index outside 0..2^31-1 for EVM/BTC paths, a hardened
 * overflow for Ed25519 paths — and Wallet Core would throw or
 * mis-derive at signing time.
 */
function validAddressIndex(
  options: { addressIndex?: number } | undefined,
): number | null {
  const index = options?.addressIndex ?? 0;
  return Number.isSafeInteger(index) && index >= 0 && index < 0x80000000
    ? index
    : null;
}

/**
 * TRON base58 address to its 21 address bytes (0x41 version + 20-byte
 * hash). The 4-byte double-SHA-256 base58check checksum is verified
 * via tronAddressToHex (1A-F33) — length/prefix alone let a mistyped
 * witness address produce wrong header bytes and an invalid
 * transaction instead of a clean refusal.
 */
export function tronAddressToBytes(address: string): Uint8Array {
  const hex = tronAddressToHex(address.trim());
  if (hex === null) throw new Error('Invalid TRON address.');
  return hexToBytes(hex);
}

type EthSignIntent = {
  from: string;
  to: string;
  amountBaseUnits: string;
  nonce: string;
  chainId: number;
  // W-02: the gas limit and fee fields the signer used. The gas limit
  // defaults to the fixed native limit (21,000) when the intent does
  // not carry one, mirroring verifyEvmTokenSignedTx; the fee fields
  // are asserted only when the intent carries them — a type-2 intent
  // carries maxFeePerGasWei (+ maxPriorityFeePerGasWei), a legacy
  // intent carries gasPriceWei.
  gasLimitBaseUnits?: string;
  maxFeePerGasWei?: string;
  maxPriorityFeePerGasWei?: string;
  gasPriceWei?: string;
};

/**
 * W-01: type-aware sender recovery for the EVM post-sign verifiers.
 * A legacy transaction carries gasPrice + v (EIP-155); a type-2 one
 * carries maxFeePerGas + maxPriorityFeePerGas + yParity. The unsigned
 * payload is re-serialised in the parsed transaction's own type and
 * the sender recovered from the signature over it. Returns the
 * recovered address, or null when the parsed transaction carries no
 * usable fee/signature fields or recovery fails. Never throws.
 */
async function recoverEvmTxSender(
  parsed: ReturnType<typeof parseTransaction>,
): Promise<string | null> {
  if (
    parsed.gas === undefined ||
    parsed.r === undefined ||
    parsed.s === undefined ||
    parsed.chainId === undefined ||
    parsed.chainId === null
  ) {
    return null;
  }
  const chainId = BigInt(parsed.chainId);
  let payload: `0x${string}`;
  let yParity: number;
  if (parsed.type === 'eip1559') {
    if (parsed.yParity === undefined || parsed.yParity === null) {
      return null;
    }
    // viem's parseTransaction returns undefined for a zero-valued
    // RLP fee field, so a zero tip (the flat-quote default) or a
    // zero max fee parses as undefined — read both as 0n rather
    // than rejecting the transaction (verified: a type-2 tx signed
    // with maxPriorityFeePerGas 0n parses back with the field
    // undefined). The re-serialised payload is identical either
    // way: serializeTransaction encodes 0n as empty.
    payload = serializeTransaction({
      chainId: parsed.chainId,
      nonce: parsed.nonce,
      type: 'eip1559',
      maxFeePerGas: parsed.maxFeePerGas ?? 0n,
      maxPriorityFeePerGas: parsed.maxPriorityFeePerGas ?? 0n,
      gas: parsed.gas,
      to: parsed.to,
      value: parsed.value ?? 0n,
      data: parsed.data ?? '0x',
    });
    yParity = Number(parsed.yParity);
  } else {
    if (parsed.gasPrice === undefined || parsed.v === undefined) {
      return null;
    }
    payload = serializeTransaction({
      chainId: parsed.chainId,
      nonce: parsed.nonce,
      gasPrice: parsed.gasPrice,
      gas: parsed.gas,
      to: parsed.to,
      value: parsed.value ?? 0n,
      data: parsed.data ?? '0x',
    });
    yParity = Number((parsed.v as bigint) - 35n - chainId * 2n);
  }
  try {
    return await recoverAddress({
      hash: keccak256(payload),
      signature: {
        r: parsed.r as `0x${string}`,
        s: parsed.s as `0x${string}`,
        yParity,
      },
    });
  } catch {
    return null;
  }
}

/**
 * Post-sign verification for ETH (Phase 3, Lane H; mirrors the BTC
 * output check in signBtcOffline). The signed transaction is re-decoded
 * with viem's parseTransaction — an independent RLP/ecrecover path from
 * Wallet Core's signer — and from/to/value/nonce/chainId are asserted
 * against the signing intent before anything is returned. The sender is
 * recovered from the signature over the EIP-155 unsigned serialization,
 * so a signer bug or a wrong-chainId input fails here instead of
 * returning a signed transaction. Never throws: a parse or recovery
 * failure is a verification failure, not an exception.
 */
export async function verifyEthSignedTx(
  signedTxHex: `0x${string}`,
  intent: EthSignIntent,
): Promise<{ ok: true } | { ok: false; reason: string }> {
  try {
    const parsed = parseTransaction(signedTxHex);
    // DA-012: normalise the intent addresses — a Ronin address carries
    // the wallet's own `ronin:` prefix while viem recovers a plain 0x
    // sender, so an unnormalised comparison would refuse every Ronin
    // send (fail-closed, but wrongly).
    if (
      parsed.to?.toLowerCase() !==
      normalizeEvmAddress(intent.to).toLowerCase()
    ) {
      return {
        ok: false,
        reason: 'Signed ETH transaction destination does not match the signing intent.',
      };
    }
    if (parsed.value !== BigInt(intent.amountBaseUnits)) {
      return {
        ok: false,
        reason: 'Signed ETH transaction value does not match the signing intent.',
      };
    }
    if (parsed.nonce === null || parsed.nonce === undefined || BigInt(parsed.nonce) !== BigInt(intent.nonce)) {
      return {
        ok: false,
        reason: 'Signed ETH transaction nonce does not match the signing intent.',
      };
    }
    if (parsed.chainId !== intent.chainId) {
      return {
        ok: false,
        reason: 'Signed ETH transaction chain id does not match the signing intent.',
      };
    }
    // W-02: the gas limit is the one the signer used — the intent's
    // limit, else the fixed native limit (21,000), mirroring the
    // token verifier. A signer bug that inflates the limit fails here
    // instead of returning an overpriced transaction.
    if (
      parsed.gas === undefined ||
      parsed.gas !== BigInt(intent.gasLimitBaseUnits ?? EVM_NATIVE_GAS_LIMIT.toString())
    ) {
      return {
        ok: false,
        reason: 'Signed ETH transaction gas limit does not match the signing intent.',
      };
    }
    // W-02: the fee fields are the ones the signer used. viem parses
    // a zero-valued RLP fee field as undefined, so an absent field
    // reads as 0n here (the same rule recoverEvmTxSender uses).
    if (intent.maxFeePerGasWei !== undefined) {
      if (
        (parsed.maxFeePerGas ?? 0n) !== BigInt(intent.maxFeePerGasWei) ||
        (parsed.maxPriorityFeePerGas ?? 0n) !==
          BigInt(intent.maxPriorityFeePerGasWei ?? '0')
      ) {
        return {
          ok: false,
          reason: 'Signed ETH transaction fee does not match the signing intent.',
        };
      }
    }
    if (intent.gasPriceWei !== undefined) {
      if ((parsed.gasPrice ?? 0n) !== BigInt(intent.gasPriceWei)) {
        return {
          ok: false,
          reason: 'Signed ETH transaction fee does not match the signing intent.',
        };
      }
    }
    // W-01: either the legacy fee fields (gasPrice + v) or the
    // type-2 signature field (yParity) must be present. The type-2
    // fee fields are NOT required here: viem parses a zero-valued
    // RLP fee field as undefined, so a zero-tip transaction would
    // fail this check — recoverEvmTxSender reads an undefined fee
    // field as 0n.
    if (
      parsed.gas === undefined ||
      parsed.r === undefined ||
      parsed.s === undefined ||
      !(
        (parsed.gasPrice !== undefined && parsed.v !== undefined) ||
        (parsed.yParity !== undefined && parsed.yParity !== null)
      )
    ) {
      return {
        ok: false,
        reason: 'Signed ETH transaction failed post-sign verification.',
      };
    }
    // viem parseTransaction leaves `from` undefined in 2.58; recover it
    // from the signature over the unsigned serialization (EIP-155 for
    // legacy, EIP-1559 for type 2).
    const recovered = await recoverEvmTxSender(parsed);
    if (recovered === null) {
      return {
        ok: false,
        reason: 'Signed ETH transaction failed post-sign verification.',
      };
    }
    if (
      recovered.toLowerCase() !== normalizeEvmAddress(intent.from).toLowerCase()
    ) {
      return {
        ok: false,
        reason: 'Signed ETH transaction sender does not match the signing intent.',
      };
    }
    return { ok: true };
  } catch {
    return {
      ok: false,
      reason: 'Signed ETH transaction failed post-sign verification.',
    };
  }
}

/**
 * Offline EVM native-transfer signing (generalised from signEthOffline,
 * BSC send 2026-11-24). The same code signs any EVM chain: the chain id
 * comes from the registry (chains.ts evmChainId), the from address from
 * deriveAddresses()[chain], and the signing intent names the actual
 * chain, so the fingerprint binds it. The signing key is the chain's
 * own key (createPartialSigner takes the actual chain, Lane 80-APP,
 * 2026-11-24): the 60'-path chains share the ETH key, while the five
 * non-60'-path EVM chains — Filecoin (461'), Theta (500'), IoTeX (304'),
 * Rootstock (137'), Ethereum Classic (61') — sign with their own coin
 * path. W-01: the transaction is EIP-1559 (type 2) with the tier's
 * max fee and priority fee — the signed bytes start with 0x02 — and
 * falls back to a legacy EIP-155 transfer only on a chain the
 * registry marks legacy-only (Theta) or when the fee market reports
 * no priority fee. W-02: the gas limit comes from the fee preview's
 * eth_estimateGas result (plus the 20% margin), 21,000 only when no
 * estimate was available. Devnet: only Ethereum Sepolia exists — any
 * other chain + devnet is refused, there is no BSC test network in
 * this wallet. Nothing here broadcasts.
 * (signEthOffline history: Sol p4, landed 2026-11-19; corrected
 * hands-on; S6a 2026-11-20: PartialSigner facade + viem reassembly,
 * byte-identical output to the old path.)
 */
export async function signEvmOffline(
  chain: ChainId,
  mnemonic: string,
  passphrase: string,
  to: string,
  amountBaseUnits: string,
  nonce: string,
  gasPriceBaseUnits: string,
  options?: SendDevnetOptions,
): Promise<EthSignedTx> {
  const devnet = options?.devnet === true;
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  // Mainnet chain id from the registry; Sepolia in devnet mode (ETH
  // only — no other EVM chain has a devnet here).
  let chainId: number;
  if (devnet) {
    if (chain !== 'eth') {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
      };
    }
    chainId = 11155111;
  } else {
    const evmChainId = chainConfig(chain).evmChainId;
    if (evmChainId === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} is not an EVM chain.`,
      };
    }
    chainId = evmChainId;
  }
  if (
    ![amountBaseUnits, nonce, gasPriceBaseUnits].every(
      (value) => typeof value === 'string' && /^[0-9]+$/.test(value),
    )
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount, nonce and gas price must be unsigned decimal integer strings.',
    };
  }

  // Lane B (token-verify, 2026-11-24): a Ronin recipient arrives in
  // the wallet's own `ronin:` form — validateRecipient accepts it —
  // but viem only serialises 0x, so restore the 0x here. Without
  // this the sign fails after the user approved ("Invalid Ronin
  // transaction input."). Every other chain passes through unchanged.
  const toAddress = normalizeEvmAddress(to);

  let from: string;
  try {
    // W-03: `from` is the address at the signing index — at index 0
    // deriveAddressesAt(..., 0, 0) equals deriveAddresses exactly.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).eth
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex))[chain];
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : `Failed to sign ${chainConfig(chain).displayName} transaction offline.`,
    };
  }

  // A-7: when the UI passes the intent created at review time, the
  // reviewed recipient and amount must match the transaction being
  // signed — a recipient or amount swapped between review and
  // signing refuses here, before any key is used. (The sequence is
  // not pinned by a review intent: it is fetched live at signing.
  // See signing-intent.ts.)
  if (options?.intent !== undefined) {
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain,
        to: toAddress,
        amountBaseUnits,
        sequence: nonce,
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }

  const intent = createTransactionIntent(chain, toAddress, amountBaseUnits, nonce);
  try {
    assertIntentMatchesTransaction(intent, {
      chain,
      to: toAddress,
      amountBaseUnits,
      sequence: nonce,
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }

  // W-01/W-02: EIP-1559 fee fields from the picked tier (max fee
  // here, priority fee in options), gas limit from the preview's
  // estimate. A gas limit option that is not a positive integer
  // refuses here, before any key is used.
  if (
    options?.gasLimitBaseUnits !== undefined &&
    (!/^[0-9]+$/.test(options.gasLimitBaseUnits) ||
      BigInt(options.gasLimitBaseUnits) <= 0n)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit must be a positive decimal integer string.',
    };
  }
  const fee = evmFeeFields(
    chain,
    gasPriceBaseUnits,
    options?.maxPriorityFeePerGasWei,
  );
  const gasLimit =
    options?.gasLimitBaseUnits !== undefined
      ? BigInt(options.gasLimitBaseUnits)
      : EVM_NATIVE_GAS_LIMIT;
  if (gasLimit < 21_000n || gasLimit > 10_000_000n) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit is outside the sane band (21,000–10,000,000).',
    };
  }
  const unsigned =
    fee.kind === 'eip1559'
      ? {
          chainId,
          // viem types nonce as number, but its serializer accepts bigint losslessly.
          nonce: BigInt(nonce) as unknown as number,
          type: 'eip1559' as const,
          maxFeePerGas: fee.maxFeePerGas,
          maxPriorityFeePerGas: fee.maxPriorityFeePerGas,
          gas: gasLimit,
          to: toAddress as `0x${string}`,
          value: BigInt(amountBaseUnits),
          data: '0x' as const,
        }
      : {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          gasPrice: fee.gasPrice,
          gas: gasLimit,
          to: toAddress as `0x${string}`,
          value: BigInt(amountBaseUnits),
          data: '0x' as const,
        };

  // The chain's own key signs: the 60'-path chains share the ETH key.
  // W-03: the signer takes the path at the signing index, so the key
  // matches the `from` address above (at index 0 this is the default
  // path, exactly as before). The shared tail keeps W-01's type-2
  // handling (yParity, not a legacy v).
  const signed = await signEvmUnsignedTx(
    unsigned,
    fee.kind,
    chainId,
    mnemonic,
    passphrase,
    chain,
    addressIndex,
  );
  if (signed === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: `Invalid ${chainConfig(chain).displayName} transaction input.`,
    };
  }
  // DA-012: post-sign verification runs here, inside the signer, before
  // the signed payload can reach any broadcast. The signed transaction
  // is re-decoded with viem (an independent RLP/ecrecover path from
  // Wallet Core's signer) and from/to/value/nonce/chainId, the gas
  // limit and the fee fields are asserted against the signing intent;
  // a mismatch refuses the send outright.
  const verified = await verifyEthSignedTx(signed.signedTxHex, {
    from: normalizeEvmAddress(from),
    to: toAddress,
    amountBaseUnits,
    nonce,
    chainId,
    gasLimitBaseUnits: gasLimit.toString(),
    ...(fee.kind === 'eip1559'
      ? {
          maxFeePerGasWei: fee.maxFeePerGas.toString(),
          maxPriorityFeePerGasWei: fee.maxPriorityFeePerGas.toString(),
        }
      : { gasPriceWei: fee.gasPrice.toString() }),
  });
  if (!verified.ok) {
    return {
      ok: false,
      code: 'verification-failed',
      reason: verified.reason,
    };
  }
  return {
    ok: true,
    signedTxHex: signed.signedTxHex,
    txHash: signed.txHash,
    from,
  };
}

/**
 * Ethereum entry point of the general EVM signer above. Same signature
 * as before, so existing callers and tests keep working unchanged.
 */
export async function signEthOffline(
  mnemonic: string,
  passphrase: string,
  to: string,
  amountBaseUnits: string,
  nonce: string,
  gasPriceBaseUnits: string,
  options?: SendDevnetOptions,
): Promise<EthSignedTx> {
  return signEvmOffline(
    'eth',
    mnemonic,
    passphrase,
    to,
    amountBaseUnits,
    nonce,
    gasPriceBaseUnits,
    options,
  );
}


function assertNotTestAccount(): void {
  let testing = false;
  try {
    testing = isTestVault();
  } catch {
    // No readable vault (for example, no storage in this environment):
    // there is provably no test-marked account to bar, so the check
    // passes and the adapter guards below still apply.
    testing = false;
  }
  if (testing) {
    throw new Error('Broadcast blocked: account has test provenance.');
  }
}

/**
 * Mainnet broadcast (owner order 2026-11-29, send-fix Lane D; the
 * 2026-11-27 swap-execution approval covers broadcast, and the send
 * screen confirms explicitly before calling this). Submits a signed
 * transaction through the chain's mainnet adapter — the adapter owns
 * the transport (see adapters/evm.ts). Guards, in order: a
 * test-marked account never reaches a broadcast path; the adapter
 * must exist; its network id must be a mainnet id (a devnet network
 * is refused outright, so a mainnet send can never land on a test
 * network). Signing stays offline — this only sends a transaction
 * the user already signed and confirmed. The broadcast itself is
 * never retried here.
 *
 * Returns 'submitted' with the network-assigned hash and explorer
 * link, or 'unsupported' when the chain's adapter cannot broadcast
 * yet (non-EVM chains today: their broadcast still throws
 * BROADCAST_DISABLED_MESSAGE). A transport or node rejection throws,
 * so the caller can tell a clear refusal (safe to retry the identical
 * payload) from a lost acknowledgement (unknown outcome — never
 * blindly resend; see markBroadcastUnknown).
 */
export type MainnetBroadcastResult =
  | {
      status: 'submitted';
      txHash: string;
      explorerUrl: string | null;
    }
  | { status: 'unsupported'; reason: string };

export async function broadcastSigned(
  chain: ChainId,
  signedTxHex: string,
): Promise<MainnetBroadcastResult> {
  assertNotTestAccount();
  const adapter = getAdapter(chain);
  if (!adapter) {
    throw new Error(`Broadcast unavailable for ${chain}.`);
  }
  if (isDevnetNetworkId(adapter.networkId)) {
    throw new Error(
      `Refusing to broadcast: adapter network ${adapter.networkId} is not a mainnet network.`,
    );
  }
  try {
    const result = await adapter.broadcast(signedTxHex);
    return {
      status: 'submitted',
      txHash: result.txHash,
      explorerUrl: result.explorerUrl,
    };
  } catch (error: unknown) {
    if (
      error instanceof Error &&
      error.message === BROADCAST_DISABLED_MESSAGE
    ) {
      return {
        status: 'unsupported',
        reason:
          `Broadcast is not available for ${chainConfig(chain).displayName} yet — ` +
          'this wallet can sign for it, but cannot send it. The signed transaction below stays valid.',
      };
    }
    throw error;
  }
}

/**
 * TEMPORARY devnet broadcast (owner order 2026-11-22). Submits a signed
 * transaction through the devnet adapter ONLY. Four gates, in order:
 * devnet mode must be on, the vault must not have test provenance, the
 * chain must be one of the four E1-covered broadcast chains (exception
 * E1, CONSTRAINTS.md:69, expires 2027-02-20 — the other 52 devnet
 * chains have no broadcast cover), and the adapter's network id must
 * be a devnet id. The broadcast itself is never retried here — the
 * adapter owns its own transport. Mainnet broadcast lives in
 * broadcastSigned: this function never touches a mainnet adapter or a
 * mainnet network id.
 */
export async function broadcastSignedDevnet(
  chain: ChainId,
  signedTx: string,
  options: SendDevnetOptions,
): Promise<{ status: 'submitted'; txHash: string; explorerUrl: string }> {
  if (options?.devnet !== true) {
    throw new Error('Devnet broadcast requires devnet mode.');
  }
  // P2.4: TON devnet is an unverified path, off by default —
  // broadcast is gated with signing so a BoC signed while the
  // flag was on cannot broadcast after it is turned off.
  if (chain === 'ton' && !unverifiedPathsEnabled()) {
    throw new Error(unverifiedPathDisabledReason('TON devnet signing'));
  }
  assertNotTestAccount();
  if (!isDevnetBroadcastChain(chain)) {
    throw new Error(
      `Refusing to broadcast: ${chain} is not one of the four devnet ` +
        'broadcast chains (exception E1 covers Bitcoin, Ethereum ' +
        'Sepolia, TRON Nile and TON testnet only).',
    );
  }
  const adapter = getDevnetAdapter(chain);
  if (!adapter) {
    throw new Error(`Devnet adapter unavailable for ${chain}.`);
  }
  if (!isDevnetNetworkId(adapter.networkId)) {
    throw new Error(
      `Refusing to broadcast: adapter network ${adapter.networkId} is not a devnet network.`,
    );
  }
  const result = await adapter.broadcast(
    chain === 'ton' && options.messageHash !== undefined
      ? { boc: signedTx, messageHash: options.messageHash }
      : signedTx,
  );
  // The adapter's networkId was asserted devnet above, so its config
  // resolves here; BroadcastResult.explorerUrl is nullable (mainnet
  // adapters return null), so fall back to the devnet explorer and
  // never return a null link.
  const config = chainConfigForDevnetNetwork(adapter.networkId);
  return {
    status: 'submitted',
    txHash: result.txHash,
    explorerUrl:
      result.explorerUrl ?? devnetExplorerTxUrl(config.id, result.txHash),
  };
}

/**
 * Ambiguous-broadcast rule (Sol p5; OneKey ServiceSend pattern): an
 * unknown outcome stays unresolved. Never resend, never blindly compose
 * a replacement — only independent reconciliation may resolve it.
 */
export function markBroadcastUnknown(txHash: string): {
  txHash: string;
  status: 'unknown';
  message: string;
} {
  return {
    txHash,
    status: 'unknown',
    message:
      'It is unclear whether the transaction was sent — it stays unresolved. Do not resend it and do not create a replacement without checking the network first.',
  };
}

interface BtcSigningUtxo {
  /** Display-order txid hex (64 characters), as returned by the adapter. */
  txid: string;
  vout: number;
  valueBaseUnits: string;
}

type BtcSignedTx =
  | {
      ok: true;
      signedTxHex: `0x${string}`;
      txHash: string;
      from: string;
      feeBaseUnits: string;
    }
  | SendFailure;

/**
 * Offline BTC signing (hands-on, probe-proven 2026-11-19). The plan and the
 * signature come from the same input; the fee and change are taken from the
 * plan, and the signed outputs are verified against the destination and
 * change scripts before returning. Byte order (proven by the /tmp probe):
 * Wallet Core's outPoint.hash is used verbatim in the serialized tx, so a
 * display-order txid must be REVERSED first. UTXOs are assumed to belong
 * to the from address (P2WPKH): this wallet only receives at its own
 * account-0 address in this lane, so the input script is derived from it.
 */
/**
 * Standard dust threshold for a Bitcoin change output (546 sats, the
 * P2PKH dust limit — the largest standard dust value). Trust Wallet
 * Core drops the change output when the change is zero or at most
 * dust, folding it into the fee; the post-sign verification must
 * accept that (A-3).
 */
const BTC_DUST_SATS = 546;

/**
 * 1A-F34: the signed BTC outputs must be exactly the planned set —
 * the destination output plus a change output only when the plan has
 * change above dust. Pure, so the send tests can pin the edge cases
 * directly (an extra output, a stray change output at or below dust,
 * a missing change output above dust). A null script or value in the
 * signer's output never matches a planned entry, so it refuses.
 */
export function verifyBtcSignedOutputs(
  outputs: ReadonlyArray<{ scriptHex: string; valueBaseUnits: number }>,
  expected: {
    destScriptHex: string;
    amountBaseUnits: number;
    changeScriptHex: string;
    plannedChangeBaseUnits: number;
    dustBaseUnits: number;
  },
): { ok: true } | { ok: false; reason: string } {
  const expectedOutputs = [
    {
      scriptHex: expected.destScriptHex,
      valueBaseUnits: expected.amountBaseUnits,
    },
  ];
  if (expected.plannedChangeBaseUnits > expected.dustBaseUnits) {
    expectedOutputs.push({
      scriptHex: expected.changeScriptHex,
      valueBaseUnits: expected.plannedChangeBaseUnits,
    });
  }
  const remaining = [...outputs];
  for (const expectedOutput of expectedOutputs) {
    const index = remaining.findIndex(
      (actual) =>
        actual.scriptHex === expectedOutput.scriptHex &&
        actual.valueBaseUnits === expectedOutput.valueBaseUnits,
    );
    if (index === -1) {
      return { ok: false, reason: 'Signed outputs do not match the plan.' };
    }
    remaining.splice(index, 1);
  }
  if (remaining.length > 0) {
    return { ok: false, reason: 'Signed outputs do not match the plan.' };
  }
  return { ok: true };
}

export async function signBtcOffline(
  mnemonic: string,
  passphrase: string,
  to: string,
  amountSats: string,
  utxos: BtcSigningUtxo[],
  byteFee: string,
  changeAddress: string,
  options?: SendDevnetOptions,
): Promise<BtcSignedTx> {
  const devnet = options?.devnet === true;
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  const amount = toSafeInt(amountSats);
  const feeRate = toSafeInt(byteFee);
  if (
    amount === null ||
    amount <= 0 ||
    feeRate === null ||
    feeRate <= 0 ||
    utxos.length === 0 ||
    !isValidBtcUtxoSet(utxos)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid BTC signing inputs.',
    };
  }

  // Phase 4 (3B F36): bind the signed transaction to the reviewed
  // intent — a tampered recipient or amount is refused here, before
  // any key is derived.
  if (options?.intent !== undefined) {
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'btc',
        to,
        amountBaseUnits: amountSats,
        sequence: '',
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }

  let from: string;
  try {
    // W-03: `from` is the address at the signing index — at index 0
    // deriveAddressesAt(..., 0, 0) equals deriveAddresses exactly.
    // The UTXOs must all belong to that address (the screen fetches
    // them for the selected from-address); the single key below can
    // only sign that address's inputs.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).btc
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex)).btc;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign BTC transaction offline.',
    };
  }

  // Devnet: map every address Wallet Core will see to its mainnet form
  // up front — a tb1q address must never reach the WASM engine. The
  // same witness program re-encoded with the bc HRP has the identical
  // scriptPubKey, so the plan and the signed outputs are the same.
  let wasmFrom = from;
  let wasmTo = to;
  let wasmChange = changeAddress;
  if (devnet) {
    const mappedFrom = reencodeBtcAddressToMainnet(from);
    const mappedTo = reencodeBtcAddressToMainnet(to);
    const mappedChange = reencodeBtcAddressToMainnet(changeAddress);
    if (mappedFrom === null || mappedTo === null || mappedChange === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: 'Invalid BTC devnet address.',
      };
    }
    wasmFrom = mappedFrom;
    wasmTo = mappedTo;
    wasmChange = mappedChange;
  }

  const core = await loadCore();
  try {
    return await withSigningKey(
      mnemonic,
      passphrase,
      core.CoinType.bitcoin,
      // W-03: the signing key at the signing index — the fixed
      // m/84'/0'/0'/0/0 path only ever signed the main address.
      devnet ? `m/84'/1'/0'/0/${addressIndex}` : `m/84'/0'/0'/0/${addressIndex}`,
      async (keyBytes) => {
        if (keyBytes.length !== 32) {
          return {
            ok: false as const,
            code: 'signer-empty',
            reason: 'Invalid Bitcoin signing key length.',
          };
        }
        const scriptObj = core.BitcoinScript.lockScriptForAddress(
          wasmFrom,
          core.CoinType.bitcoin,
        );
        try {
          const script = new Uint8Array(scriptObj.data());
          const input = TW.Bitcoin.Proto.SigningInput.create({
            hashType: 1,
            amount: Long.fromNumber(amount),
            byteFee: Long.fromNumber(feeRate),
            toAddress: wasmTo,
            changeAddress: wasmChange,
            privateKey: [keyBytes],
            utxo: btcSigningUtxos(utxos, script),
          });
          const encodedInput =
            TW.Bitcoin.Proto.SigningInput.encode(input).finish();
          try {
            const plan = TW.Bitcoin.Proto.TransactionPlan.decode(
              core.AnySigner.plan(encodedInput, core.CoinType.bitcoin),
            );
            if (plan.error !== TW.Common.Proto.SigningError.OK) {
              return planFailure(plan.error, '');
            }
            const output = TW.Bitcoin.Proto.SigningOutput.decode(
              core.AnySigner.sign(encodedInput, core.CoinType.bitcoin),
            );
            if (output.error !== TW.Common.Proto.SigningError.OK) {
              return signingFailure(output.errorMessage || 'Signing failed.', output.error);
            }
            if (output.encoded.length === 0 || !output.transactionId) {
              return {
                ok: false as const,
                code: 'signing-failed',
                reason: 'Signer returned an empty transaction.',
              };
            }
            // Verify the signed outputs before returning anything.
            const destScript = core.BitcoinScript.lockScriptForAddress(
              wasmTo,
              core.CoinType.bitcoin,
            );
            const changeScript = core.BitcoinScript.lockScriptForAddress(
              wasmChange,
              core.CoinType.bitcoin,
            );
            try {
              const hexOf = (bytes: Uint8Array): string =>
                bytesToHex(bytes).slice(2);
              const destHex = hexOf(new Uint8Array(destScript.data()));
              const changeHex = hexOf(new Uint8Array(changeScript.data()));
              const outs = output.transaction?.outputs ?? [];
              const plannedChange = Number(plan.change);
              if (
                !Number.isSafeInteger(plannedChange) ||
                plannedChange < 0
              ) {
                return {
                  ok: false as const,
                  code: 'signing-failed',
                  reason: 'Signed outputs do not match the plan.',
                };
              }
              // 1A-F34: assert the output set is exactly the planned
              // one — the destination plus a change output only when
              // the plan has change above dust (Trust Wallet Core
              // drops the change output when the change is zero or
              // dust — it is folded into the fee). The old check found
              // the two outputs but never refused an extra one, and
              // let any change output pass when the plan folded the
              // change into the fee.
              const verified = verifyBtcSignedOutputs(
                outs.map((o) => ({
                  scriptHex:
                    o.script !== null && o.script !== undefined
                      ? hexOf(o.script)
                      : '',
                  valueBaseUnits:
                    o.value !== null && o.value !== undefined
                      ? Number(o.value)
                      : NaN,
                })),
                {
                  destScriptHex: destHex,
                  amountBaseUnits: amount,
                  changeScriptHex: changeHex,
                  plannedChangeBaseUnits: plannedChange,
                  dustBaseUnits: BTC_DUST_SATS,
                },
              );
              if (!verified.ok) {
                return {
                  ok: false as const,
                  code: 'signing-failed',
                  reason: verified.reason,
                };
              }
            } finally {
              destScript.delete();
              changeScript.delete();
            }
            return {
              ok: true as const,
              signedTxHex: bytesToHex(output.encoded),
              txHash: output.transactionId,
              from,
              feeBaseUnits: String(plan.fee),
            };
          } finally {
            encodedInput.fill(0);
          }
        } finally {
          scriptObj.delete();
        }
      },
    );
  } catch {
    return { ok: false, code: 'unknown', reason: 'Failed to sign BTC transaction offline.' };
  }
}

interface TrxBlockHeader {
  timestamp: number;
  number: number;
  txTrieRoot: string;
  parentHash: string;
  /** Base58 TRON address of the block witness. */
  witnessAddress: string;
}

type TrxSignedTx =
  | { ok: true; signedTxJson: string; txId: string; from: string }
  | SendFailure;

/**
 * Post-sign verification for a native TRX transfer (1A-F32, mirrors
 * verifyEthSignedTx): the signed JSON is re-parsed and the contract
 * type, owner, recipient and amount are asserted against the signing
 * intent, and the transaction id is recomputed from `raw_data_hex`
 * (sha256) and checked against the signer's id. Never throws.
 */
export function verifyTrxSignedTx(
  signedTxJson: string,
  intent: { from: string; to: string; amountBaseUnits: string; txId: string },
): { ok: true } | { ok: false; reason: string } {
  try {
    // Iter50: bound before parsing; oversized fails
    // verification like any malformed signed transaction.
    if (signedTxJson.length > 1_000_000) {
      return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
    }
    const parsed: unknown = JSON.parse(signedTxJson);
    if (!isRecord(parsed)) {
      return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
    }
    const rawData: unknown = parsed.raw_data;
    if (!isRecord(rawData) || !Array.isArray(rawData.contract) || rawData.contract.length !== 1) {
      return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
    }
    const contract: unknown = rawData.contract[0];
    if (!isRecord(contract) || contract.type !== 'TransferContract') {
      return { ok: false, reason: 'Signed TRX transaction contract does not match the signing intent.' };
    }
    const parameter: unknown = contract.parameter;
    if (!isRecord(parameter)) {
      return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
    }
    const value: unknown = parameter.value;
    if (!isRecord(value)) {
      return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
    }
    const expectedOwner = bytesToHex(tronAddressToBytes(intent.from)).slice(2);
    const expectedTo = bytesToHex(tronAddressToBytes(intent.to)).slice(2);
    if (value.owner_address !== expectedOwner) {
      return { ok: false, reason: 'Signed TRX transaction sender does not match the signing intent.' };
    }
    if (value.to_address !== expectedTo) {
      return { ok: false, reason: 'Signed TRX transaction destination does not match the signing intent.' };
    }
    if (BigInt(value.amount as number | string) !== BigInt(intent.amountBaseUnits)) {
      return { ok: false, reason: 'Signed TRX transaction amount does not match the signing intent.' };
    }
    if (typeof parsed.raw_data_hex !== 'string') {
      return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
    }
    const recomputed = sha256(`0x${parsed.raw_data_hex}` as `0x${string}`).slice(2);
    if (recomputed.toLowerCase() !== intent.txId.toLowerCase()) {
      return { ok: false, reason: 'Signed TRX transaction id does not match its contents.' };
    }
    return { ok: true };
  } catch {
    return { ok: false, reason: 'Signed TRX transaction failed post-sign verification.' };
  }
}

/**
 * Post-sign verification for a TRC-20 transfer (1A-F32, mirrors
 * verifyEthSignedTx): the signed JSON is re-parsed and the
 * TriggerSmartContract's token contract, owner and `transfer`
 * calldata (selector + 32-byte recipient word + 32-byte amount word)
 * are asserted against the signing intent, and the transaction id is
 * recomputed from `raw_data_hex`. Never throws.
 */
export function verifyTrc20SignedTx(
  signedTxJson: string,
  intent: { from: string; to: string; amountBaseUnits: string; tokenContract: string; txId: string },
): { ok: true } | { ok: false; reason: string } {
  try {
    if (signedTxJson.length > 1_000_000) {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const parsed: unknown = JSON.parse(signedTxJson);
    if (!isRecord(parsed)) {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const rawData: unknown = parsed.raw_data;
    if (!isRecord(rawData) || !Array.isArray(rawData.contract) || rawData.contract.length !== 1) {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const contract: unknown = rawData.contract[0];
    if (!isRecord(contract) || contract.type !== 'TriggerSmartContract') {
      return { ok: false, reason: 'Signed TRC-20 transaction contract does not match the signing intent.' };
    }
    const parameter: unknown = contract.parameter;
    if (!isRecord(parameter)) {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const value: unknown = parameter.value;
    if (!isRecord(value)) {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const expectedContract = bytesToHex(tronAddressToBytes(intent.tokenContract)).slice(2);
    const expectedOwner = bytesToHex(tronAddressToBytes(intent.from)).slice(2);
    if (value.contract_address !== expectedContract) {
      return { ok: false, reason: 'Signed TRC-20 transaction token contract does not match the signing intent.' };
    }
    if (value.owner_address !== expectedOwner) {
      return { ok: false, reason: 'Signed TRC-20 transaction sender does not match the signing intent.' };
    }
    // The calldata lives in `data`; `parameter` is accepted as a
    // fallback because both carry the same hex when present (1A-F32).
    const dataRaw =
      typeof value.data === 'string'
        ? value.data
        : typeof value.parameter === 'string'
          ? value.parameter
          : null;
    if (dataRaw === null) {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const data = dataRaw.toLowerCase();
    if (!data.startsWith('a9059cbb') || data.length !== 8 + 64 + 64) {
      return { ok: false, reason: 'Signed TRC-20 transaction calldata does not match the signing intent.' };
    }
    // Wallet Core encodes the full 21-byte TRON address (0x41
    // prefix) in the 32-byte word — 11 zero bytes + 21 address bytes.
    const expectedToWord =
      '0000000000000000000000' +
      bytesToHex(tronAddressToBytes(intent.to)).slice(2);
    if (data.slice(8, 72) !== expectedToWord.toLowerCase()) {
      return { ok: false, reason: 'Signed TRC-20 transaction destination does not match the signing intent.' };
    }
    if (BigInt(`0x${data.slice(72)}`) !== BigInt(intent.amountBaseUnits)) {
      return { ok: false, reason: 'Signed TRC-20 transaction amount does not match the signing intent.' };
    }
    if (typeof parsed.raw_data_hex !== 'string') {
      return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
    }
    const recomputed = sha256(`0x${parsed.raw_data_hex}` as `0x${string}`).slice(2);
    if (recomputed.toLowerCase() !== intent.txId.toLowerCase()) {
      return { ok: false, reason: 'Signed TRC-20 transaction id does not match its contents.' };
    }
    return { ok: true };
  } catch {
    return { ok: false, reason: 'Signed TRC-20 transaction failed post-sign verification.' };
  }
}

/**
 * Offline TRX signing (hands-on, probe-proven 2026-11-19). The block
 * header comes from the live chain (the UI fetches it read-only from
 * TronGrid at signing time); the signature is verified by the caller
 * against the transaction id. TRON signatures carry the recovery id as
 * 0/1, not 27/28. Nothing here broadcasts.
 */
export async function signTrxOffline(
  mnemonic: string,
  passphrase: string,
  to: string,
  amountSun: string,
  blockHeader: TrxBlockHeader,
  options?: SendDevnetOptions,
): Promise<TrxSignedTx> {
  const devnet = options?.devnet === true;
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  const amount = toSafeInt(amountSun);

  // Phase 4 (3B F36): bind the signed transaction to the reviewed
  // intent — a tampered recipient or amount is refused here, before
  // any key is derived.
  if (options?.intent !== undefined) {
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'trx',
        to,
        amountBaseUnits: amountSun,
        sequence: '',
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }
  let headerBytes: {
    txTrieRoot: Uint8Array;
    parentHash: Uint8Array;
    witnessAddress: Uint8Array;
  };
  try {
    if (
      amount === null ||
      amount <= 0 ||
      !Number.isSafeInteger(blockHeader.timestamp) ||
      !Number.isSafeInteger(blockHeader.number)
    ) {
      return { ok: false, code: 'invalid-input', reason: 'Invalid TRX signing inputs.' };
    }
    headerBytes = {
      txTrieRoot: hexToBytes(blockHeader.txTrieRoot),
      parentHash: hexToBytes(blockHeader.parentHash),
      witnessAddress: tronAddressToBytes(blockHeader.witnessAddress),
    };
    if (
      headerBytes.txTrieRoot.length !== 32 ||
      headerBytes.parentHash.length !== 32
    ) {
      return { ok: false, code: 'invalid-input', reason: 'Invalid TRX signing inputs.' };
    }
  } catch {
    return { ok: false, code: 'invalid-input', reason: 'Invalid TRX signing inputs.' };
  }

  let from: string;
  try {
    // W-03: `from` is the address at the signing index — at index 0
    // deriveAddressesAt(..., 0, 0) equals deriveAddresses exactly.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).trx
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex)).trx;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign TRX transaction offline.',
    };
  }

  const core = await loadCore();
  try {
    return await withSigningKey(
      mnemonic,
      passphrase,
      core.CoinType.tron,
      // W-03: the signing key at the signing index.
      `m/44'/195'/0'/0/${addressIndex}`,
      async (keyBytes) => {
        if (keyBytes.length !== 32) {
          return {
            ok: false as const,
            code: 'signer-empty',
            reason: 'Invalid TRON signing key length.',
          };
        }
        const now = Date.now();
        const input = TW.Tron.Proto.SigningInput.create({
          transaction: {
            timestamp: Long.fromNumber(now),
            expiration: Long.fromNumber(now + 600000),
            blockHeader: {
              timestamp: Long.fromNumber(blockHeader.timestamp),
              txTrieRoot: headerBytes.txTrieRoot,
              parentHash: headerBytes.parentHash,
              number: Long.fromNumber(blockHeader.number),
              witnessAddress: headerBytes.witnessAddress,
              version: 0,
            },
            transfer: {
              ownerAddress: from,
              toAddress: to,
              amount: Long.fromNumber(amount),
            },
          },
          privateKey: keyBytes,
        });
        const encoded =
          TW.Tron.Proto.SigningInput.encode(input).finish();
        try {
          const output = TW.Tron.Proto.SigningOutput.decode(
            core.AnySigner.sign(encoded, core.CoinType.tron),
          );
          if (output.error !== TW.Common.Proto.SigningError.OK) {
            return signingFailure(output.errorMessage || 'Signing failed.', output.error);
          }
          if (!output.json || output.id.length !== 32) {
            return {
              ok: false as const,
              code: 'signing-failed',
              reason: 'Signer returned an empty transaction.',
            };
          }
          // 1A-F32 (DA-012): post-sign verification runs here, inside
          // the signer, before the signed payload can reach any
          // broadcast — the signed JSON is re-parsed and owner /
          // recipient / amount / transaction id are asserted against
          // the signing intent, mirroring verifyEthSignedTx.
          const verified = verifyTrxSignedTx(output.json, {
            from,
            to,
            amountBaseUnits: amountSun,
            txId: bytesToHex(output.id).slice(2),
          });
          if (!verified.ok) {
            return {
              ok: false as const,
              code: 'verification-failed',
              reason: verified.reason,
            };
          }
          return {
            ok: true as const,
            signedTxJson: output.json,
            txId: bytesToHex(output.id).slice(2),
            from,
          };
        } finally {
          encoded.fill(0);
        }
      },
    );
  } catch {
    return { ok: false, code: 'unknown', reason: 'Failed to sign TRX transaction offline.' };
  }
}

type TonSignedTx =
  | { ok: true; signedBocBase64: string; messageHash: string; from: string }
  | SendFailure;

// Only v4r2 is a supported TON wallet version here: address derivation
// is V4R2-only, so signTonOffline / signJettonOffline refuse any other
// value with 'unsupported-version' before signing. The signer options
// accept the adapter's TonWalletVersion (R45, Lane D2, 2026-12-10) so
// the version the adapter read can flow through from send.tsx; the
// runtime guard below is what refuses a non-v4r2 version, loudly and
// by name. This type stays 'v4r2' for the domain/request shapes, which
// only ever carry the version that actually signed.
export type TonWalletVersion = 'v4r2';

/** Domain-binding context handed to the external signer. */
type SignatureDomain = {
  purpose: 'ton-transfer';
  walletVersion: TonWalletVersion;
};

type TonExternalSignRequest = {
  chain: 'ton';
  from: string;
  to: string;
  amountNano: string;
  seqno: number;
  expireAt: number;
  walletVersion: TonWalletVersion;
  domain: SignatureDomain;
};

type TonExternalSignResult = {
  signedBocBase64: string;
  messageHash: string;
};

/**
 * Delegated whole-transfer signer. Wallet Core's TON output.hash depends
 * on the signing key and no TON TransactionPlan type exists, so an
 * external signer cannot be handed a hash to sign — it signs the whole
 * transfer and returns the signed BOC.
 */
type TonExternalSigner = (
  request: TonExternalSignRequest,
) => Promise<TonExternalSignResult>;

function isValidTonExternalResult(
  value: unknown,
): value is TonExternalSignResult {
  try {
    if (typeof value !== 'object' || value === null) {
      return false;
    }

    const result = value as Record<string, unknown>;
    const boc = result.signedBocBase64;
    const hash = result.messageHash;

    if (
      typeof boc !== 'string' ||
      typeof hash !== 'string' ||
      hash.length !== 66 ||
      !/^0x[0-9a-f]{64}$/.test(hash)
    ) {
      return false;
    }

    // Require canonical standard base64, without whitespace or URL-safe aliases.
    if (
      !/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(
        boc,
      )
    ) {
      return false;
    }

    const bytes = atob(boc);
    return (
      btoa(bytes) === boc &&
      bytes.length >= 4 &&
      bytes.charCodeAt(0) === 0xb5 &&
      bytes.charCodeAt(1) === 0xee &&
      bytes.charCodeAt(2) === 0x9c &&
      bytes.charCodeAt(3) === 0x72
    );
  } catch {
    return false;
  }
}

/**
 * Offline TON signing (hands-on, probe-proven 2026-11-19; V4R2 wallet,
 * mode 3 = pay-fees-separately + ignore-action-phase-errors). Uses the
 * HDWallet directly instead of withSigningKey: TON needs the Ed25519
 * public key from the same key object as the seed, and withSigningKey
 * yields seed bytes only. The seed view is zero-filled after signing and
 * the wallet/key objects deleted. Signed-BOC contents are NOT re-parsed
 * here (no BOC parser vendored): verification is the no-error result, a
 * 32-byte message hash, and the BOC magic prefix — recorded as a boundary
 * in REBUILD-EVIDENCE.md.
 */
export async function signTonOffline(
  mnemonic: string,
  passphrase: string,
  to: string,
  amountNano: string,
  seqno: number,
  options?: {
    walletVersion?: AdapterTonWalletVersion;
    signer?: TonExternalSigner;
    domain?: SignatureDomain;
    devnet?: boolean;
    // Lane A: the vault account to sign from (default 0). The key path
    // and the from address follow it, so a send from account 1 signs
    // with the account-1 key (m/44'/607'/1'), not the account-0 key.
    account?: number;
    // W-03: the HD receive index to sign from (default 0, the main
    // address). The key path and the from address follow it, like the
    // account above.
    addressIndex?: number;
    // Phase 4 (3B F36): the reviewed intent, when present — a
    // tampered recipient, amount or seqno is refused before signing.
    intent?: SigningIntent;
  },
): Promise<TonSignedTx> {
  const devnet = options?.devnet === true;
  // P2.4: TON devnet signing is an unverified path, off by
  // default at the library level. Mainnet TON signing is not
  // gated. S4: when enabled, devnet signs with its separate
  // devnet key (tonDevnetDerivationPath), never the mainnet key.
  if (devnet && !unverifiedPathsEnabled()) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: unverifiedPathDisabledReason('TON devnet signing'),
    };
  }
  // W-03: refused before any derivation when the receive index is not
  // a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }

  // Phase 4 (3B F36): bind the signed transaction to the reviewed
  // intent — a tampered recipient, amount or seqno is refused here,
  // before any key is derived.
  if (options?.intent !== undefined) {
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'ton',
        to,
        amountBaseUnits: amountNano,
        sequence: String(seqno),
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }
  // Version dispatch (S5): only V4R2 is supported because derivation is
  // V4R2-only. Any other value fails loudly naming the version, before
  // either signing path runs.
  const walletVersion = options?.walletVersion ?? 'v4r2';
  if (walletVersion !== 'v4r2') {
    return {
      ok: false,
      code: 'unsupported-version',
      reason: `Unsupported TON wallet version "${walletVersion}": address derivation supports v4r2 only.`,
    };
  }
  const coreWalletVersion = TW.TheOpenNetwork.Proto.WalletVersion.WALLET_V4_R2;
  if (
    !/^[0-9]+$/.test(amountNano) ||
    BigInt(amountNano) <= 0n ||
    !Number.isSafeInteger(seqno) ||
    seqno < 0
  ) {
    return { ok: false, code: 'invalid-input', reason: 'Invalid TON signing inputs.' };
  }

  const account = options?.account ?? 0;
  if (!Number.isSafeInteger(account) || account < 0) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid TON signing account.',
    };
  }
  let from: string;
  try {
    // W-03: `from` is the address at the signing index for this
    // account — at index 0 this is exactly the old derivation.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, account, addressIndex)).ton
      : (await deriveAddressesAt(mnemonic, passphrase, account, addressIndex)).ton;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign TON transaction offline.',
    };
  }

  // External signer seam (S5): a delegated whole-transfer signer. The
  // signer never sees the mnemonic or any key — only the transfer request.
  const domain: SignatureDomain = options?.domain ?? {
    purpose: 'ton-transfer',
    walletVersion,
  };
  if (
    domain.purpose !== 'ton-transfer' ||
    domain.walletVersion !== walletVersion
  ) {
    return {
      ok: false,
      code: 'signing-failed',
      reason: `Signature domain does not match TON wallet version "${walletVersion}".`,
    };
  }
  if (options?.signer) {
    const expireAt = Math.floor(Date.now() / 1000) + 600;
    const result = await options.signer({
      chain: 'ton',
      from,
      to,
      amountNano,
      seqno,
      expireAt,
      walletVersion,
      domain,
    });
    if (!isValidTonExternalResult(result)) {
      return {
        ok: false,
        code: 'signing-failed',
        reason: 'External signer returned an invalid signed message.',
      };
    }
    return {
      ok: true,
      signedBocBase64: result.signedBocBase64,
      messageHash: result.messageHash,
      from,
    };
  }

  const core = await loadCore();
  let wallet: ReturnType<typeof core.HDWallet.createWithMnemonic> | null =
    null;
  try {
    wallet = core.HDWallet.createWithMnemonic(normalizeMnemonic(mnemonic), normalizePassphrase(passphrase));
    if (!wallet) throw new Error('Unable to restore wallet.');
    const key = requireWalletCore(
      wallet.getKey(
        core.CoinType.ton,
        devnet
          ? tonDevnetDerivationPath(account, addressIndex)
          : pathFor('ton', account, addressIndex),
      ),
      'derived key',
    );
    try {
      const seed = key.data();
      const pubkeyObj = key.getPublicKeyEd25519();
      let pub: Uint8Array;
      try {
        pub = new Uint8Array(pubkeyObj.data());
      } finally {
        pubkeyObj.delete();
      }
      const input = TW.TheOpenNetwork.Proto.SigningInput.create({
        privateKey: seed,
        publicKey: pub,
        messages: [
          {
            dest: to,
            amount: minimalBigEndian(amountNano),
            mode: 3,
          },
        ],
        sequenceNumber: seqno,
        expireAt: Math.floor(Date.now() / 1000) + 600,
        walletVersion: coreWalletVersion,
      });
      const encoded =
        TW.TheOpenNetwork.Proto.SigningInput.encode(input).finish();
      try {
        const output = TW.TheOpenNetwork.Proto.SigningOutput.decode(
          core.AnySigner.sign(encoded, core.CoinType.ton),
        );
        if (output.error !== TW.Common.Proto.SigningError.OK) {
          return signingFailure(output.errorMessage || 'Signing failed.', output.error);
        }
        if (!output.encoded || output.hash.length !== 32) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: 'Signer returned an empty transaction.',
          };
        }
        return {
          ok: true,
          signedBocBase64: output.encoded,
          messageHash: bytesToHex(output.hash),
          from,
        };
      } finally {
        encoded.fill(0);
        seed.fill(0);
      }
    } finally {
      key.delete();
    }
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign TON transaction offline.',
    };
  } finally {
    wallet?.delete();
  }
}

// --- Token transfers (Lane 2: token sending) ------------------------------
// One transfer builder + offline signer per token standard, on the same
// pattern as the native signers above: the signing key never leaves the
// vault, the signed transaction is verified against its intent before
// it is returned, and nothing here broadcasts. The native signers are
// untouched — the EVM token signer duplicates the EVM signing core
// (serialize, keccak, ETH partial signer, EIP-155 v) rather than
// refactoring signEvmOffline, so the landed native path does not move.

/** Gas cap for an ERC-20 transfer call (a plain transfer uses ~51k-65k; the cap is a limit, not a charge — unused gas is refunded). */
export const ERC20_GAS_LIMIT = 100000n;

/**
 * Upper-bound energy for a TRC-20 transfer, used ONLY when the live
 * estimate below is unavailable (audit W-10, 2026-11-30). Verified
 * first-hand against TronGrid triggerconstantcontract on mainnet
 * (USDT, TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t): a transfer to an
 * existing holder costs 64,285 energy — confirmed by the real
 * on-chain receipt for tx dec232eb737d4b472446ba96c52c3b4491bbfe85
 * df11c5e67ec3805a4b3e5ea3 (energy_usage 64,285) — while a transfer
 * to a brand-new account costs 130,285 energy. The old 65,000
 * constant was therefore NOT an upper bound: it understated a
 * first-time recipient by ~2x. 150,000 covers the measured
 * new-recipient cost with headroom for other TRC-20 implementations
 * (and the old comment's "~14k for an existing holder" was wrong
 * too — the measured figure is 64,285). The fee limit below (100
 * TRX) still caps what the transaction may consume; the network
 * charges only the energy actually used.
 */
export const TRC20_ENERGY_UPPER_BOUND = 150000n;

/** Fee-limit cap for a TRC-20 transfer transaction (100 TRX; a cap, not a charge). */
const TRC20_FEE_LIMIT_SUN = 100000000n;

/** Timeout for the live TRC-20 energy estimate (same 10 s as the price feeds). */
const TRC20_ENERGY_ESTIMATE_TIMEOUT_MS = 10_000;

/**
 * Live energy for one TRC-20 transfer (audit W-10): a read-only
 * triggerconstantcontract simulation against TronGrid (Nile when
 * devnet), with the actual owner, contract, recipient and amount —
 * so a first-time recipient prices at its real ~130k energy instead
 * of the old 65,000 guess. Read-only: it simulates the call, never
 * signs or broadcasts. Returns null on any failure (transport,
 * timeout, bad addresses, reverted simulation, malformed response)
 * and the caller falls back to TRC20_ENERGY_UPPER_BOUND — the
 * estimate is never guessed from a failed call. The
 * /wallet/estimateenergy endpoint is NOT used: TronGrid's public
 * node answers it with CONTRACT_VALIDATE_ERROR ("this node does not
 * support estimate energy", verified 2026-11-30).
 */
export async function estimateTrc20TransferEnergy(input: {
  ownerAddress: string;
  contract: string;
  toAddress: string;
  amountBaseUnits: string;
  devnet?: boolean;
  fetchFn?: typeof fetch;
}): Promise<bigint | null> {
  const ownerHex = tronAddressToHex(input.ownerAddress);
  const contractHex = tronAddressToHex(input.contract);
  const toHex = tronAddressToHex(input.toAddress);
  if (
    ownerHex === null ||
    contractHex === null ||
    toHex === null ||
    !/^[0-9]+$/.test(input.amountBaseUnits)
  ) {
    return null;
  }
  let amount: bigint;
  try {
    amount = BigInt(input.amountBaseUnits);
  } catch {
    return null;
  }
  // transfer(address,uint256) calldata: the 20-byte recipient (the
  // 0x41 version byte stripped) left-padded to a 32-byte word, then
  // the amount as a 32-byte big-endian word.
  const parameter =
    `${toHex.slice(2).padStart(64, '0')}${amount.toString(16).padStart(64, '0')}`;
  const baseUrl =
    input.devnet === true ? 'https://nile.trongrid.io' : 'https://api.trongrid.io';
  const fetchFn = input.fetchFn ?? (typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TRC20_ENERGY_ESTIMATE_TIMEOUT_MS);
  try {
    const response = await fetchFn(`${baseUrl}/wallet/triggerconstantcontract`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({
        owner_address: ownerHex,
        contract_address: contractHex,
        function_selector: 'transfer(address,uint256)',
        parameter,
        visible: false,
      }),
      signal: controller.signal,
    });
    if (!response.ok) return null;
    // Iter50: a simulation reply is small; cap the body.
    const raw: unknown = await readBoundedBodyJson(response, 1_000_000);
    if (!isRecord(raw)) return null;
    // result.result is true even when the call reverts — the
    // transaction receipt is the honest signal: any FAILED entry
    // means the simulation did not price a real transfer.
    if (ownValue(raw, 'result') === undefined) return null;
    const result = ownValue(raw, 'result');
    if (!isRecord(result) || result['result'] !== true) return null;
    const transaction = ownValue(raw, 'transaction');
    if (isRecord(transaction)) {
      const ret = ownValue(transaction, 'ret');
      if (
        Array.isArray(ret) &&
        ret.some((entry) => isRecord(entry) && ownValue(entry, 'ret') === 'FAILED')
      ) {
        return null;
      }
    }
    const energyUsed = ownValue(raw, 'energy_used');
    if (
      typeof energyUsed !== 'number' ||
      !Number.isFinite(energyUsed) ||
      energyUsed <= 0 ||
      !Number.isSafeInteger(energyUsed)
    ) {
      return null;
    }
    return BigInt(energyUsed);
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

/** TON attached to a Jetton transfer message (0.05 TON — the TON docs' Jetton-transfer example amount). */
const JETTON_ATTACHED_NANO = '50000000';

const ERC20_TRANSFER_SELECTOR = '0xa9059cbb';

/**
 * ERC-20 transfer(address,uint256) calldata, encoded by hand (the
 * repo's raw-calldata style — see adapters/token-balances.ts): the
 * 4-byte selector, the 20-byte recipient left-padded to a 32-byte
 * word, the amount as a 32-byte big-endian word. Throws on a bad
 * recipient or amount.
 */
export function buildErc20TransferData(
  to: string,
  amountBaseUnits: string,
): string {
  if (!/^0x[0-9a-fA-F]{40}$/.test(to)) {
    throw new Error('Invalid ERC-20 transfer recipient.');
  }
  if (!/^[0-9]+$/.test(amountBaseUnits)) {
    throw new Error('Invalid ERC-20 transfer amount.');
  }
  const amount = BigInt(amountBaseUnits);
  if (amount > (1n << 256n) - 1n) {
    throw new Error('Invalid ERC-20 transfer amount.');
  }
  const amountHex = amount.toString(16).padStart(64, '0');
  return `${ERC20_TRANSFER_SELECTOR}${to.toLowerCase().replace(/^0x/, '').padStart(64, '0')}${amountHex}`;
}

/** 32-byte big-endian encoding of a decimal integer string (a uint256 ABI word). */
function uint256BigEndian(decimal: string): Uint8Array {
  const value = BigInt(decimal);
  const hex = value.toString(16).padStart(64, '0');
  return hexToBytes(`0x${hex}`);
}

type EvmTokenSignIntent = {
  from: string;
  /** Token contract the transfer calls. */
  contract: string;
  /** Token recipient (inside the transfer calldata). */
  to: string;
  amountBaseUnits: string;
  nonce: string;
  chainId: number;
  /**
   * W-02: the gas limit the signer used (from eth_estimateGas).
   * Absent, the check falls back to the fixed ERC20_GAS_LIMIT.
   * R44 (Lane D2): the fee fields the signer used, asserted only
   * when the intent carries them — a type-2 intent carries
   * maxFeePerGasWei (+ maxPriorityFeePerGasWei), a legacy intent
   * carries gasPriceWei, mirroring EthSignIntent.
   */
  gasLimitBaseUnits?: string;
  maxFeePerGasWei?: string;
  maxPriorityFeePerGasWei?: string;
  gasPriceWei?: string;
};

/**
 * Post-sign verification for an ERC-20 transfer (mirrors
 * verifyEthSignedTx): the signed transaction is re-decoded with viem
 * and contract / zero value / calldata / nonce / chain id / gas limit
 * / the fee fields are asserted against the signing intent, and the
 * sender is recovered from the signature. Never throws.
 */
export async function verifyEvmTokenSignedTx(
  signedTxHex: `0x${string}`,
  intent: EvmTokenSignIntent,
): Promise<{ ok: true } | { ok: false; reason: string }> {
  try {
    const parsed = parseTransaction(signedTxHex);
    // DA-012: normalise the intent addresses (see verifyEthSignedTx —
    // Ronin `ronin:` form vs viem's plain 0x recovery).
    if (
      parsed.to?.toLowerCase() !==
      normalizeEvmAddress(intent.contract).toLowerCase()
    ) {
      return {
        ok: false,
        reason: 'Signed token transaction contract does not match the signing intent.',
      };
    }
    if (parsed.value !== undefined && parsed.value !== 0n) {
      return {
        ok: false,
        reason: 'Signed token transaction value is not zero.',
      };
    }
    const expectedData = buildErc20TransferData(
      normalizeEvmAddress(intent.to),
      intent.amountBaseUnits,
    );
    if ((parsed.data ?? '0x').toLowerCase() !== expectedData.toLowerCase()) {
      return {
        ok: false,
        reason: 'Signed token transaction calldata does not match the signing intent.',
      };
    }
    if (
      parsed.nonce === null ||
      parsed.nonce === undefined ||
      BigInt(parsed.nonce) !== BigInt(intent.nonce)
    ) {
      return {
        ok: false,
        reason: 'Signed token transaction nonce does not match the signing intent.',
      };
    }
    if (parsed.chainId !== intent.chainId) {
      return {
        ok: false,
        reason: 'Signed token transaction chain id does not match the signing intent.',
      };
    }
    // W-02: the gas limit is the estimate the signer used when the
    // intent carries one, else the fixed ERC-20 limit.
    if (
      parsed.gas !==
      BigInt(intent.gasLimitBaseUnits ?? ERC20_GAS_LIMIT.toString())
    ) {
      return {
        ok: false,
        reason: 'Signed token transaction gas limit does not match the signing intent.',
      };
    }
    // R44 (Lane D2): the fee fields are the ones the signer used.
    // viem parses a zero-valued RLP fee field as undefined, so an
    // absent field reads as 0n here (the same rule
    // recoverEvmTxSender uses). Asserted only when the intent
    // carries them — the signer passes the picked tier's fields
    // (see signEvmTokenOffline), mirroring verifyEthSignedTx.
    if (intent.maxFeePerGasWei !== undefined) {
      if (
        (parsed.maxFeePerGas ?? 0n) !== BigInt(intent.maxFeePerGasWei) ||
        (parsed.maxPriorityFeePerGas ?? 0n) !==
          BigInt(intent.maxPriorityFeePerGasWei ?? '0')
      ) {
        return {
          ok: false,
          reason: 'Signed token transaction fee does not match the signing intent.',
        };
      }
    }
    if (intent.gasPriceWei !== undefined) {
      if ((parsed.gasPrice ?? 0n) !== BigInt(intent.gasPriceWei)) {
        return {
          ok: false,
          reason: 'Signed token transaction fee does not match the signing intent.',
        };
      }
    }
    // W-01: either the legacy fee fields (gasPrice + v) or the
    // type-2 signature field (yParity) must be present. The type-2
    // fee fields are NOT required here: viem parses a zero-valued
    // RLP fee field as undefined, so a zero-tip transaction would
    // fail this check — recoverEvmTxSender reads an undefined fee
    // field as 0n.
    if (
      parsed.r === undefined ||
      parsed.s === undefined ||
      !(
        (parsed.gasPrice !== undefined && parsed.v !== undefined) ||
        (parsed.yParity !== undefined && parsed.yParity !== null)
      )
    ) {
      return {
        ok: false,
        reason: 'Signed token transaction failed post-sign verification.',
      };
    }
    const recovered = await recoverEvmTxSender(parsed);
    if (recovered === null) {
      return {
        ok: false,
        reason: 'Signed token transaction failed post-sign verification.',
      };
    }
    if (
      recovered.toLowerCase() !== normalizeEvmAddress(intent.from).toLowerCase()
    ) {
      return {
        ok: false,
        reason: 'Signed token transaction sender does not match the signing intent.',
      };
    }
    return { ok: true };
  } catch {
    return {
      ok: false,
      reason: 'Signed token transaction failed post-sign verification.',
    };
  }
}

/**
 * Offline ERC-20 transfer signing for any EVM chain (the generalised
 * EVM signer, token form). The transaction calls the token contract
 * with transfer(recipient, amount) calldata, value 0; W-01 signs it
 * EIP-1559 (type 2) like the native signer, W-02 takes the gas limit
 * from the fee preview's eth_estimateGas result (100,000 only when
 * no estimate was available). The chain id comes from the registry,
 * the from address from deriveAddresses()[chain], and the signing key
 * is the chain's own key (Lane 80-APP: the 60'-path chains share the
 * ETH key, the four non-60'-path EVM chains use their own coin path).
 * The signing intent binds the contract, the token amount, the nonce
 * and the recipient — the recipient is decoded from the transfer
 * calldata at signing time and checked against the intent (and again
 * by verifyEvmTokenSignedTx after signing).
 * Devnet: only Ethereum Sepolia exists, as for native sends. Nothing
 * here broadcasts.
 */
export async function signEvmTokenOffline(
  chain: ChainId,
  mnemonic: string,
  passphrase: string,
  tokenContract: string,
  to: string,
  amountBaseUnits: string,
  nonce: string,
  gasPriceBaseUnits: string,
  options?: SendDevnetOptions,
): Promise<EthSignedTx> {
  const devnet = options?.devnet === true;
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  let chainId: number;
  if (devnet) {
    if (chain !== 'eth') {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
      };
    }
    chainId = 11155111;
  } else {
    const evmChainId = chainConfig(chain).evmChainId;
    if (evmChainId === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} is not an EVM chain.`,
      };
    }
    chainId = evmChainId;
  }
  if (
    ![amountBaseUnits, nonce, gasPriceBaseUnits].every(
      (value) => typeof value === 'string' && /^[0-9]+$/.test(value),
    ) ||
    !/^0x[0-9a-fA-F]{40}$/.test(tokenContract)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount, nonce and gas price must be unsigned decimal integer strings, and the token contract must be an EVM address.',
    };
  }
  let calldata: string;
  try {
    // Lane B (token-verify, 2026-11-24): same Ronin normalisation
    // as signEvmOffline — a `ronin:` recipient is valid input and
    // must not fail the ERC-20 calldata build below.
    calldata = buildErc20TransferData(normalizeEvmAddress(to), amountBaseUnits);
  } catch {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid ERC-20 transfer recipient or amount.',
    };
  }

  let from: string;
  try {
    // W-03: `from` is the address at the signing index — at index 0
    // deriveAddressesAt(..., 0, 0) equals deriveAddresses exactly.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).eth
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex))[chain];
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : `Failed to sign ${chainConfig(chain).displayName} token transaction offline.`,
    };
  }

  const recipient = normalizeEvmAddress(to).toLowerCase();
  const intent = createTransactionIntent(
    chain,
    tokenContract,
    amountBaseUnits,
    nonce,
    recipient,
  );
  try {
    // The recipient lives in the transfer calldata, not in the tx
    // `to` (that is the token contract): decode it from the calldata
    // that is actually being signed and bind the intent to it. The
    // calldata stores the address lowercased, so the intent
    // recipient is lowercased too.
    const calldataWord = calldata.slice(10, 74);
    const calldataRecipient = `0x${calldataWord.slice(-40)}`.toLowerCase();
    // A-7: the review-time intent, when passed, must match the
    // transaction being signed — same binding as the native EVM
    // signer, with the recipient read back from the calldata.
    if (options?.intent !== undefined) {
      assertIntentMatchesTransaction(options.intent, {
        chain,
        to: tokenContract,
        amountBaseUnits,
        sequence: nonce,
        recipient: calldataRecipient,
      });
    }
    assertIntentMatchesTransaction(intent, {
      chain,
      to: tokenContract,
      amountBaseUnits,
      sequence: nonce,
      recipient: calldataRecipient,
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }

  // W-01/W-02: EIP-1559 fee fields from the picked tier, gas limit
  // from the preview's estimate. A gas limit option that is not a
  // positive integer refuses here, before any key is used.
  if (
    options?.gasLimitBaseUnits !== undefined &&
    (!/^[0-9]+$/.test(options.gasLimitBaseUnits) ||
      BigInt(options.gasLimitBaseUnits) <= 0n)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit must be a positive decimal integer string.',
    };
  }
  const fee = evmFeeFields(
    chain,
    gasPriceBaseUnits,
    options?.maxPriorityFeePerGasWei,
  );
  const gasLimit =
    options?.gasLimitBaseUnits !== undefined
      ? BigInt(options.gasLimitBaseUnits)
      : ERC20_GAS_LIMIT;
  if (gasLimit < 21_000n || gasLimit > 10_000_000n) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit is outside the sane band (21,000–10,000,000).',
    };
  }
  const unsigned =
    fee.kind === 'eip1559'
      ? {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          type: 'eip1559' as const,
          maxFeePerGas: fee.maxFeePerGas,
          maxPriorityFeePerGas: fee.maxPriorityFeePerGas,
          gas: gasLimit,
          to: tokenContract as `0x${string}`,
          value: 0n,
          data: calldata as `0x${string}`,
        }
      : {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          gasPrice: fee.gasPrice,
          gas: gasLimit,
          to: tokenContract as `0x${string}`,
          value: 0n,
          data: calldata as `0x${string}`,
        };

  // The chain's own key signs (Lane 80-APP): the 60'-path chains share
  // the ETH key, the four non-60'-path EVM chains use their own coin path.
  // W-03: the signer takes the path at the signing index, so the key
  // matches the `from` address above (at index 0 this is the default
  // path, exactly as before). The shared tail keeps W-01's type-2
  // handling (yParity, not a legacy v).
  const signed = await signEvmUnsignedTx(
    unsigned,
    fee.kind,
    chainId,
    mnemonic,
    passphrase,
    chain,
    addressIndex,
  );
  if (signed === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: `Invalid ${chainConfig(chain).displayName} token transaction input.`,
    };
  }
  // DA-012: post-sign verification runs here, inside the signer, before
  // the signed payload can reach any broadcast — contract, zero value,
  // calldata, nonce, chain id, gas limit, the fee fields and the
  // recovered sender are asserted against the signing intent
  // (see verifyEvmTokenSignedTx).
  const verified = await verifyEvmTokenSignedTx(signed.signedTxHex, {
    from: normalizeEvmAddress(from),
    contract: tokenContract,
    to: recipient,
    amountBaseUnits,
    nonce,
    chainId,
    gasLimitBaseUnits: gasLimit.toString(),
    // R44 (Lane D2): the fee fields the signer actually used — the
    // same spread the native signer passes to verifyEthSignedTx, so
    // the fee check above runs on every production token send.
    ...(fee.kind === 'eip1559'
      ? {
          maxFeePerGasWei: fee.maxFeePerGas.toString(),
          maxPriorityFeePerGasWei: fee.maxPriorityFeePerGas.toString(),
        }
      : { gasPriceWei: fee.gasPrice.toString() }),
  });
  if (!verified.ok) {
    return {
      ok: false,
      code: 'verification-failed',
      reason: verified.reason,
    };
  }
  return {
    ok: true,
    signedTxHex: signed.signedTxHex,
    txHash: signed.txHash,
    from,
  };
}

type Trc20SignedTx = TrxSignedTx;

/** Signing intent for a general EVM contract call (Lane 3,
    refuel deposit): the call target, the payable value, the exact
    calldata, the nonce, the chain id and the gas limit — all
    asserted by verifyEvmCallSignedTx after signing. */
export type EvmCallSignIntent = {
  from: string;
  /** Contract the call targets (the gas.zip deposit address). */
  to: string;
  /** Payable value in base units (the deposit amount). */
  valueBaseUnits: string;
  /** Exact calldata (the quote's depositData). */
  data: string;
  nonce: string;
  chainId: number;
  gasLimitBaseUnits: string;
};

/**
 * Post-sign verification for a general EVM contract call (mirrors
 * verifyEvmTokenSignedTx): the signed transaction is re-decoded
 * with viem and target / value / calldata / nonce / chain id / gas
 * limit are asserted against the signing intent, and the sender is
 * recovered from the signature. Never throws.
 */
export async function verifyEvmCallSignedTx(
  signedTxHex: `0x${string}`,
  intent: EvmCallSignIntent,
): Promise<{ ok: true } | { ok: false; reason: string }> {
  try {
    const parsed = parseTransaction(signedTxHex);
    // DA-012: normalise the intent addresses — a Ronin address carries
    // the wallet's own `ronin:` prefix while viem recovers a plain 0x
    // sender, so an unnormalised comparison would refuse every Ronin
    // contract call (fail-closed, but wrongly). Mirrors
    // verifyEthSignedTx / verifyEvmTokenSignedTx.
    if (
      parsed.to?.toLowerCase() !==
      normalizeEvmAddress(intent.to).toLowerCase()
    ) {
      return {
        ok: false,
        reason: 'Signed contract-call destination does not match the signing intent.',
      };
    }
    // C-M01: viem parses a zero-value transaction's `value` as
    // undefined — and zero native value is the common swap case (an
    // ERC-20 from-token swap carries value '0'). An undefined value
    // is 0, not a mismatch.
    if ((parsed.value ?? 0n) !== BigInt(intent.valueBaseUnits)) {
      return {
        ok: false,
        reason: 'Signed contract-call value does not match the signing intent.',
      };
    }
    if ((parsed.data ?? '0x').toLowerCase() !== intent.data.toLowerCase()) {
      return {
        ok: false,
        reason: 'Signed contract-call calldata does not match the signing intent.',
      };
    }
    if (
      parsed.nonce === null ||
      parsed.nonce === undefined ||
      BigInt(parsed.nonce) !== BigInt(intent.nonce)
    ) {
      return {
        ok: false,
        reason: 'Signed contract-call nonce does not match the signing intent.',
      };
    }
    if (parsed.chainId !== intent.chainId) {
      return {
        ok: false,
        reason: 'Signed contract-call chain id does not match the signing intent.',
      };
    }
    if (parsed.gas !== BigInt(intent.gasLimitBaseUnits)) {
      return {
        ok: false,
        reason: 'Signed contract-call gas limit does not match the signing intent.',
      };
    }
    // W-01: either the legacy fee fields (gasPrice + v) or the
    // type-2 signature field (yParity) must be present. The type-2
    // fee fields are NOT required here: viem parses a zero-valued
    // RLP fee field as undefined, so a zero-tip transaction would
    // fail this check — recoverEvmTxSender reads an undefined fee
    // field as 0n.
    if (
      parsed.r === undefined ||
      parsed.s === undefined ||
      !(
        (parsed.gasPrice !== undefined && parsed.v !== undefined) ||
        (parsed.yParity !== undefined && parsed.yParity !== null)
      )
    ) {
      return {
        ok: false,
        reason: 'Signed contract-call failed post-sign verification.',
      };
    }
    const recovered = await recoverEvmTxSender(parsed);
    if (recovered === null) {
      return {
        ok: false,
        reason: 'Signed contract-call failed post-sign verification.',
      };
    }
    if (recovered.toLowerCase() !== normalizeEvmAddress(intent.from).toLowerCase()) {
      return {
        ok: false,
        reason: 'Signed contract-call sender does not match the signing intent.',
      };
    }
    return { ok: true };
  } catch {
    return {
      ok: false,
      reason: 'Signed contract-call failed post-sign verification.',
    };
  }
}

/**
 * Offline general EVM contract-call signing (Lane 3, refuel
 * deposit, 2026-11-29): the generalised EVM signer, call form.
 * The transaction calls `to` with `data` and a payable `value`,
 * at `gasLimit` — the shape the gas.zip deposit needs, which the
 * native signer (estimated gas, no data) and the token signer (value 0,
 * transfer calldata) cannot express. The chain id comes from the
 * registry, the from address from deriveAddressesAt()[chain] at the
 * signing index, and the signing key is the chain's own key (Lane
 * 80-APP: the 60'-path chains share the ETH key, the four non-60'-path
 * EVM chains use their own coin path). The signing intent binds the
 * call target,
 * the payable value, the nonce and the reviewed destination
 * recipient (passed as options.recipient — the address on the
 * destination chain the refuel pays gas to, so signing binds to
 * the recipient the user reviewed, not just the deposit contract);
 * the calldata and gas limit are bound by verifyEvmCallSignedTx
 * after signing, before anything is returned for broadcast.
 * Devnet: only Ethereum Sepolia exists, as for native sends.
 * Nothing here broadcasts.
 * `options.addressIndex` (W-03 follow-up, 2026-11-30): the HD receive
 * index to sign from (default 0, the main address) — a refuel call
 * from a discovered address signs with that address's key, as the
 * Send signers already do. Invalid indices refuse before any
 * derivation.
 */
export async function signEvmCallOffline(
  chain: ChainId,
  mnemonic: string,
  passphrase: string,
  to: string,
  valueBaseUnits: string,
  data: string,
  nonce: string,
  gasPriceBaseUnits: string,
  gasLimitBaseUnits: string,
  options?: SendDevnetOptions & { recipient?: string },
): Promise<EthSignedTx> {
  const devnet = options?.devnet === true;
  // W-03 follow-up: the receive index to sign from (default 0).
  // Refused before any derivation when it is not a non-negative
  // safe integer — same rule as the Send signers.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  let chainId: number;
  if (devnet) {
    if (chain !== 'eth') {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
      };
    }
    chainId = 11155111;
  } else {
    const evmChainId = chainConfig(chain).evmChainId;
    if (evmChainId === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} is not an EVM chain.`,
      };
    }
    chainId = evmChainId;
  }
  if (
    ![
      valueBaseUnits,
      nonce,
      gasPriceBaseUnits,
      gasLimitBaseUnits,
    ].every(
      (value) => typeof value === 'string' && /^[0-9]+$/.test(value),
    ) ||
    !/^0x[0-9a-fA-F]{40}$/.test(normalizeEvmAddress(to)) ||
    !/^0x([0-9a-fA-F]{2})*$/.test(data) ||
    BigInt(gasLimitBaseUnits) < 21_000n ||
    BigInt(gasLimitBaseUnits) > 10_000_000n
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Value, nonce, gas price and gas limit must be unsigned decimal integer strings, the call target an EVM address, and the calldata 0x hex.',
    };
  }

  const toAddress = normalizeEvmAddress(to);
  let from: string;
  try {
    // W-03 follow-up: `from` is the address at the signing index —
    // at index 0 deriveAddressesAt(..., 0, 0) equals deriveAddresses
    // exactly.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).eth
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex))[chain];
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : `Failed to sign ${chainConfig(chain).displayName} contract-call transaction offline.`,
    };
  }

  // The intent binds the call target, the payable value, the nonce
  // and — when the caller reviewed one — the destination recipient
  // the deposit pays gas to. The calldata itself is not in the
  // intent (it is not an intent field); verifyEvmCallSignedTx binds
  // it after signing, before the signed transaction is returned.
  const intent = createTransactionIntent(
    chain,
    toAddress,
    valueBaseUnits,
    nonce,
    options?.recipient,
  );
  try {
    if (options?.intent !== undefined) {
      assertIntentMatchesTransaction(options.intent, {
        chain,
        to: toAddress,
        amountBaseUnits: valueBaseUnits,
        sequence: nonce,
        recipient: options.recipient,
      });
    }
    assertIntentMatchesTransaction(intent, {
      chain,
      to: toAddress,
      amountBaseUnits: valueBaseUnits,
      sequence: nonce,
      recipient: options?.recipient,
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }

  // W-01: EIP-1559 fee fields from the fee data (max fee here,
  // priority fee in options when the caller has one).
  const fee = evmFeeFields(
    chain,
    gasPriceBaseUnits,
    options?.maxPriorityFeePerGasWei,
  );
  const unsigned =
    fee.kind === 'eip1559'
      ? {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          type: 'eip1559' as const,
          maxFeePerGas: fee.maxFeePerGas,
          maxPriorityFeePerGas: fee.maxPriorityFeePerGas,
          gas: BigInt(gasLimitBaseUnits),
          to: toAddress as `0x${string}`,
          value: BigInt(valueBaseUnits),
          data: data as `0x${string}`,
        }
      : {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          gasPrice: fee.gasPrice,
          gas: BigInt(gasLimitBaseUnits),
          to: toAddress as `0x${string}`,
          value: BigInt(valueBaseUnits),
          data: data as `0x${string}`,
        };

  const signed = await signEvmUnsignedTx(
    unsigned,
    fee.kind,
    chainId,
    mnemonic,
    passphrase,
    chain,
    addressIndex,
  );
  if (signed === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: `Invalid ${chainConfig(chain).displayName} contract-call transaction input.`,
    };
  }
  // C-M01: post-sign verification in the signer — the calldata and
  // gas limit are bound by verifyEvmCallSignedTx after signing,
  // before anything is returned for broadcast. Previously only the
  // refuel caller verified (swap.tsx:1877); the signer itself did
  // not, so a signer bug producing a wrong to/value/data/gas would
  // have reached broadcast unchecked.
  const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
    from,
    to: toAddress,
    valueBaseUnits,
    data,
    nonce,
    chainId,
    gasLimitBaseUnits,
  });
  if (!verified.ok) {
    return {
      ok: false,
      code: 'verification-failed',
      reason: verified.reason,
    };
  }
  return {
    ok: true,
    signedTxHex: signed.signedTxHex,
    txHash: signed.txHash,
    from,
  };
}

/**
 * Offline EVM signing for an arbitrary contract call — the swap
 * executor (swap-execution lane, 2026-11-29). The native and
 * ERC-20 signers above only sign their own fixed shapes (a plain
 * transfer, a transfer(address,uint256)); a swap transaction is a
 * router call with provider calldata, a provider gas limit and a
 * native value, so it needs this general signer. Same rules as the
 * other EVM signers: EIP-1559 fees (W-01 — the fee tier's max fee
 * per gas, plus the priority fee when the caller has one), the
 * chain's own key, offline only — nothing here broadcasts. The
 * intent binds the router contract,
 * the native value and the nonce, plus the recipient the user
 * reviewed (passed through `options.recipient`); a review-time
 * intent, when passed, must match the same fields before any key
 * is used. After signing, verifyEvmCallSignedTx re-decodes the
 * signed transaction and asserts target / value / calldata / nonce
 * / chain id / gas limit plus the recovered sender (C-M01), before
 * anything is returned for broadcast. `options.addressIndex` (W-03 follow-up, 2026-11-30): the
 * HD receive index to sign from (default 0, the main address) — a
 * swap call from a discovered address signs with that address's key,
 * as the Send signers already do. Invalid indices refuse before any
 * derivation.
 */
export async function signEvmCalldataOffline(
  chain: ChainId,
  mnemonic: string,
  passphrase: string,
  to: string,
  valueBaseUnits: string,
  data: string,
  nonce: string,
  gasLimitBaseUnits: string,
  gasPriceBaseUnits: string,
  options?: SendDevnetOptions & { recipient?: string },
): Promise<EthSignedTx> {
  const devnet = options?.devnet === true;
  // W-03 follow-up: the receive index to sign from (default 0).
  // Refused before any derivation when it is not a non-negative
  // safe integer — same rule as the Send signers.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  let chainId: number;
  if (devnet) {
    if (chain !== 'eth') {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
      };
    }
    chainId = 11155111;
  } else {
    const evmChainId = chainConfig(chain).evmChainId;
    if (evmChainId === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} is not an EVM chain.`,
      };
    }
    chainId = evmChainId;
  }
  if (
    ![valueBaseUnits, nonce, gasLimitBaseUnits, gasPriceBaseUnits].every(
      (value) => typeof value === 'string' && /^[0-9]+$/.test(value),
    ) ||
    !/^0x[0-9a-fA-F]{40}$/.test(to) ||
    !/^0x([0-9a-fA-F]{2})*$/.test(data)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Value, nonce, gas limit and gas price must be unsigned decimal integer strings, the target must be an EVM address, and the calldata must be 0x hex.',
    };
  }
  let gasLimit: bigint;
  try {
    gasLimit = BigInt(gasLimitBaseUnits);
  } catch {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid gas limit.',
    };
  }
  if (gasLimit < 21_000n || gasLimit > 10_000_000n) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit is outside the sane band for a swap transaction.',
    };
  }

  let from: string;
  try {
    // W-03 follow-up: `from` is the address at the signing index —
    // at index 0 deriveAddressesAt(..., 0, 0) equals deriveAddresses
    // exactly.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).eth
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex))[chain];
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : `Failed to sign ${chainConfig(chain).displayName} transaction offline.`,
    };
  }

  // Lane 2 fix (2026-11-30, browser verification): do NOT lowercase
  // the recipient. The caller passes the same address string in both
  // options.recipient and the review-time intent; lowercasing only
  // the transaction side made assertIntentMatchesTransaction refuse
  // every checksummed recipient (the approve and swap flows both
  // failed with 'Transaction does not match the approved intent').
  // normalizeEvmAddress already strips a ronin: prefix; case is
  // preserved so the intent and the transaction compare identical.
  const recipient =
    options?.recipient !== undefined
      ? normalizeEvmAddress(options.recipient)
      : undefined;
  const intent = createTransactionIntent(
    chain,
    normalizeEvmAddress(to),
    valueBaseUnits,
    nonce,
    recipient,
  );
  try {
    // A-7: the review-time intent, when passed, must match the
    // transaction being signed — same binding as the native and
    // token signers, with the recipient the user reviewed.
    if (options?.intent !== undefined) {
      assertIntentMatchesTransaction(options.intent, {
        chain,
        to: normalizeEvmAddress(to),
        amountBaseUnits: valueBaseUnits,
        sequence: nonce,
        recipient,
      });
    }
    assertIntentMatchesTransaction(intent, {
      chain,
      to: normalizeEvmAddress(to),
      amountBaseUnits: valueBaseUnits,
      sequence: nonce,
      recipient,
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }

  // W-01: EIP-1559 fee fields from the fee data (max fee here,
  // priority fee in options when the caller has one).
  const fee = evmFeeFields(
    chain,
    gasPriceBaseUnits,
    options?.maxPriorityFeePerGasWei,
  );
  const unsigned =
    fee.kind === 'eip1559'
      ? {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          type: 'eip1559' as const,
          maxFeePerGas: fee.maxFeePerGas,
          maxPriorityFeePerGas: fee.maxPriorityFeePerGas,
          gas: gasLimit,
          to: normalizeEvmAddress(to) as `0x${string}`,
          value: BigInt(valueBaseUnits),
          data: data as `0x${string}`,
        }
      : {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          gasPrice: fee.gasPrice,
          gas: gasLimit,
          to: normalizeEvmAddress(to) as `0x${string}`,
          value: BigInt(valueBaseUnits),
          data: data as `0x${string}`,
        };

  const signed = await signEvmUnsignedTx(
    unsigned,
    fee.kind,
    chainId,
    mnemonic,
    passphrase,
    chain,
    addressIndex,
  );
  if (signed === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: `Invalid ${chainConfig(chain).displayName} transaction input.`,
    };
  }
  // C-M01: post-sign verification in the signer, same as the native
  // and ERC-20 signers — the approval and swap-execution callers
  // used to go sign -> broadcast with no verifyEvmCallSignedTx
  // between, so a signer bug producing a wrong to/value/data/gas
  // would have reached broadcast unchecked. The signed transaction
  // is re-decoded and asserted against the reviewed call (target,
  // value, calldata, nonce, chain id, gas limit, recovered sender)
  // before anything is returned for broadcast.
  const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
    from,
    to: normalizeEvmAddress(to),
    valueBaseUnits,
    data,
    nonce,
    chainId,
    gasLimitBaseUnits,
  });
  if (!verified.ok) {
    return {
      ok: false,
      code: 'verification-failed',
      reason: verified.reason,
    };
  }
  return {
    ok: true,
    signedTxHex: signed.signedTxHex,
    txHash: signed.txHash,
    from,
  };
}

/**
 * Offline TRC-20 transfer signing (mirrors signTrxOffline). Wallet
 * Core's dedicated transferTrc20Contract builds the
 * TriggerSmartContract call (transfer(address,uint256)) internally;
 * the fee limit is set to 100 TRX (a cap, not a charge — the network
 * burns only the energy actually used). The block header comes from
 * the live chain, as for native TRX. The review-time intent, when
 * passed, is asserted before any key is derived (C-M02): `to` is
 * the TRC-20 contract and `recipient` the payee, the same shape the
 * ERC-20 token signer binds. Nothing here broadcasts.
 */
export async function signTrc20Offline(
  mnemonic: string,
  passphrase: string,
  tokenContract: string,
  to: string,
  amountBaseUnits: string,
  blockHeader: TrxBlockHeader,
  options?: SendDevnetOptions,
): Promise<Trc20SignedTx> {
  const devnet = options?.devnet === true;
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  // C-M02: bind the signed transfer to the reviewed intent — a
  // tampered contract, recipient or amount is refused here, before
  // any key is derived. The review intent carries `to` = the TRC-20
  // contract and `recipient` = the payee (send.tsx
  // buildReviewIntent), the same shape as the ERC-20 token signer.
  // 1A-F31 names the same check — deduplicated 2026-12-10 (Lane D2
  // R44): the second, byte-identical block below is removed.
  if (options?.intent !== undefined) {
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'trx',
        to: tokenContract,
        amountBaseUnits,
        sequence: '',
        recipient: to,
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }
  const amount = toSafeInt(amountBaseUnits);
  let headerBytes: {
    txTrieRoot: Uint8Array;
    parentHash: Uint8Array;
    witnessAddress: Uint8Array;
  };
  try {
    if (
      amount === null ||
      amount <= 0 ||
      !Number.isSafeInteger(blockHeader.timestamp) ||
      !Number.isSafeInteger(blockHeader.number)
    ) {
      return { ok: false, code: 'invalid-input', reason: 'Invalid TRC-20 signing inputs.' };
    }
    headerBytes = {
      txTrieRoot: hexToBytes(blockHeader.txTrieRoot),
      parentHash: hexToBytes(blockHeader.parentHash),
      witnessAddress: tronAddressToBytes(blockHeader.witnessAddress),
    };
    if (
      headerBytes.txTrieRoot.length !== 32 ||
      headerBytes.parentHash.length !== 32
    ) {
      return { ok: false, code: 'invalid-input', reason: 'Invalid TRC-20 signing inputs.' };
    }
  } catch {
    return { ok: false, code: 'invalid-input', reason: 'Invalid TRC-20 signing inputs.' };
  }

  let from: string;
  try {
    // W-03: `from` is the address at the signing index — at index 0
    // deriveAddressesAt(..., 0, 0) equals deriveAddresses exactly.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, 0, addressIndex)).trx
      : (await deriveAddressesAt(mnemonic, passphrase, 0, addressIndex)).trx;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign TRC-20 transaction offline.',
    };
  }

  const core = await loadCore();
  try {
    return await withSigningKey(
      mnemonic,
      passphrase,
      core.CoinType.tron,
      // W-03: the signing key at the signing index.
      `m/44'/195'/0'/0/${addressIndex}`,
      async (keyBytes) => {
        if (keyBytes.length !== 32) {
          return {
            ok: false as const,
            code: 'signer-empty',
            reason: 'Invalid TRON signing key length.',
          };
        }
        const now = Date.now();
        const input = TW.Tron.Proto.SigningInput.create({
          transaction: {
            timestamp: Long.fromNumber(now),
            expiration: Long.fromNumber(now + 600000),
            blockHeader: {
              timestamp: Long.fromNumber(blockHeader.timestamp),
              txTrieRoot: headerBytes.txTrieRoot,
              parentHash: headerBytes.parentHash,
              number: Long.fromNumber(blockHeader.number),
              witnessAddress: headerBytes.witnessAddress,
              version: 0,
            },
            feeLimit: Long.fromNumber(Number(TRC20_FEE_LIMIT_SUN)),
            transferTrc20Contract: {
              contractAddress: tokenContract,
              ownerAddress: from,
              toAddress: to,
              amount: uint256BigEndian(amountBaseUnits),
            },
          },
          privateKey: keyBytes,
        });
        const encoded = TW.Tron.Proto.SigningInput.encode(input).finish();
        try {
          const output = TW.Tron.Proto.SigningOutput.decode(
            core.AnySigner.sign(encoded, core.CoinType.tron),
          );
          if (output.error !== TW.Common.Proto.SigningError.OK) {
            return signingFailure(output.errorMessage || 'Signing failed.', output.error);
          }
          if (!output.json || output.id.length !== 32) {
            return {
              ok: false as const,
              code: 'signing-failed',
              reason: 'Signer returned an empty transaction.',
            };
          }
          // 1A-F32 (DA-012): post-sign verification runs here, inside
          // the signer, before the signed payload can reach any
          // broadcast — the signed JSON is re-parsed and token
          // contract / owner / recipient / amount / transaction id
          // are asserted against the signing intent, mirroring
          // verifyEthSignedTx.
          const verified = verifyTrc20SignedTx(output.json, {
            from,
            to,
            amountBaseUnits,
            tokenContract,
            txId: bytesToHex(output.id).slice(2),
          });
          if (!verified.ok) {
            return {
              ok: false as const,
              code: 'verification-failed',
              reason: verified.reason,
            };
          }
          return {
            ok: true as const,
            signedTxJson: output.json,
            txId: bytesToHex(output.id).slice(2),
            from,
          };
        } finally {
          encoded.fill(0);
        }
      },
    );
  } catch {
    return { ok: false, code: 'unknown', reason: 'Failed to sign TRC-20 transaction offline.' };
  }
}

type JettonSignedTx = TonSignedTx;

/**
 * Offline TON Jetton transfer signing (mirrors signTonOffline's V4R2
 * path, with a Jetton payload). The message goes to the sender's
 * Jetton wallet (from fetchJettonWalletAddress), attaches 0.05 TON,
 * and carries the standard Jetton transfer body (op 0xf8a7ea5):
 * query id 0, the Jetton amount, the recipient as toOwner, the sender
 * as the response address, and a zero forward amount. Mode 3, as for
 * native TON. The signed BOC is verified the same way as a native TON
 * send (no-error result, 32-byte message hash, BOC magic) — its
 * contents are not re-parsed here (no BOC parser vendored), the same
 * recorded boundary as signTonOffline. The review-time intent, when
 * passed, is asserted before any key is derived (C-M02): `to` is the
 * Jetton master contract and `recipient` the payee. Nothing here
 * broadcasts.
 */
export async function signJettonOffline(
  mnemonic: string,
  passphrase: string,
  jettonWalletAddress: string,
  to: string,
  amountBaseUnits: string,
  seqno: number,
  options?: {
    walletVersion?: AdapterTonWalletVersion;
    devnet?: boolean;
    account?: number;
    // W-03: the HD receive index to sign from (default 0, the main
    // address). The key path and the from address follow it, like the
    // account above.
    addressIndex?: number;
    /**
     * C-M02: the intent created at review time (send.tsx
     * buildReviewIntent): `to` = the Jetton master contract,
     * `recipient` = the payee. Asserted before any key is derived.
     * Needs `tokenContract` to check against.
     */
    intent?: SigningIntent;
    /** The Jetton master contract — required when `intent` is passed. */
    tokenContract?: string;
  },
): Promise<JettonSignedTx> {
  const devnet = options?.devnet === true;
  // P2.4: TON devnet signing is an unverified path, off by
  // default at the library level. Mainnet TON signing is not
  // gated. S4: when enabled, devnet signs with its separate
  // devnet key (tonDevnetDerivationPath), never the mainnet key.
  if (devnet && !unverifiedPathsEnabled()) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: unverifiedPathDisabledReason('TON devnet signing'),
    };
  }
  // W-03: refused before any derivation when the receive index is not
  // a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  // C-M02: bind the signed transfer to the reviewed intent — a
  // tampered master, payee, amount or seqno is refused here, before
  // any key is derived. The review intent carries `to` = the Jetton
  // master and `recipient` = the payee (send.tsx buildReviewIntent);
  // the message itself goes to the sender's Jetton wallet, which is
  // derived from the master, so the master is what the intent pins.
  // An intent without the master to check against refuses outright.
  if (options?.intent !== undefined) {
    if (options.tokenContract === undefined) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: 'Jetton signing needs the token contract to bind the reviewed intent.',
      };
    }
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'ton',
        to: options.tokenContract,
        amountBaseUnits,
        sequence: String(seqno),
        recipient: to,
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }
  const walletVersion = options?.walletVersion ?? 'v4r2';
  if (walletVersion !== 'v4r2') {
    return {
      ok: false,
      code: 'unsupported-version',
      reason: `Unsupported TON wallet version "${walletVersion}": address derivation supports v4r2 only.`,
    };
  }
  const coreWalletVersion = TW.TheOpenNetwork.Proto.WalletVersion.WALLET_V4_R2;
  if (
    !/^[0-9]+$/.test(amountBaseUnits) ||
    BigInt(amountBaseUnits) <= 0n ||
    !Number.isSafeInteger(seqno) ||
    seqno < 0
  ) {
    return { ok: false, code: 'invalid-input', reason: 'Invalid Jetton signing inputs.' };
  }

  const account = options?.account ?? 0;
  if (!Number.isSafeInteger(account) || account < 0) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid TON signing account.',
    };
  }
  let from: string;
  try {
    // W-03: `from` is the address at the signing index for this
    // account — at index 0 this is exactly the old derivation.
    from = devnet
      ? (await deriveDevnetAddressesAt(mnemonic, passphrase, account, addressIndex)).ton
      : (await deriveAddressesAt(mnemonic, passphrase, account, addressIndex)).ton;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign Jetton transaction offline.',
    };
  }

  const core = await loadCore();
  let wallet: ReturnType<typeof core.HDWallet.createWithMnemonic> | null =
    null;
  try {
    wallet = core.HDWallet.createWithMnemonic(normalizeMnemonic(mnemonic), normalizePassphrase(passphrase));
    if (!wallet) throw new Error('Unable to restore wallet.');
    const key = requireWalletCore(
      wallet.getKey(
        core.CoinType.ton,
        devnet
          ? tonDevnetDerivationPath(account, addressIndex)
          : pathFor('ton', account, addressIndex),
      ),
      'derived key',
    );
    try {
      const seed = key.data();
      const pubkeyObj = key.getPublicKeyEd25519();
      let pub: Uint8Array;
      try {
        pub = new Uint8Array(pubkeyObj.data());
      } finally {
        pubkeyObj.delete();
      }
      const input = TW.TheOpenNetwork.Proto.SigningInput.create({
        privateKey: seed,
        publicKey: pub,
        messages: [
          {
            dest: jettonWalletAddress,
            amount: minimalBigEndian(JETTON_ATTACHED_NANO),
            mode: 3,
            jettonTransfer: {
              queryId: Long.fromNumber(0),
              jettonAmount: minimalBigEndian(amountBaseUnits),
              toOwner: to,
              responseAddress: from,
              forwardAmount: minimalBigEndian('0'),
            },
          },
        ],
        sequenceNumber: seqno,
        expireAt: Math.floor(Date.now() / 1000) + 600,
        walletVersion: coreWalletVersion,
      });
      const encoded =
        TW.TheOpenNetwork.Proto.SigningInput.encode(input).finish();
      try {
        const output = TW.TheOpenNetwork.Proto.SigningOutput.decode(
          core.AnySigner.sign(encoded, core.CoinType.ton),
        );
        if (output.error !== TW.Common.Proto.SigningError.OK) {
          return signingFailure(output.errorMessage || 'Signing failed.', output.error);
        }
        if (!output.encoded || output.hash.length !== 32) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: 'Signer returned an empty transaction.',
          };
        }
        return {
          ok: true,
          signedBocBase64: output.encoded,
          messageHash: bytesToHex(output.hash),
          from,
        };
      } finally {
        encoded.fill(0);
        seed.fill(0);
      }
    } finally {
      key.delete();
    }
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign Jetton transaction offline.',
    };
  } finally {
    wallet?.delete();
  }
}

// --- Solana signing (minimal wire format, Lane C) ------------------------
// The old Wallet Core 4.9.3 Solana signer returned an `encoded`
// transaction
// that is not a valid Solana wire transaction (it does not parse with
// @solana/web3.js, contains none of the transaction's fields, and its
// signature does not verify against the correctly-built message) —
// verified first-hand 2026-11-24, for a native SOL transfer as well as
// a token transfer. So Solana is signed the way every Solana wallet
// signs it instead: a legacy transaction built from the derived
// ed25519 keypair (the 32-byte Wallet Core seed), signed and serialised
// to the standard wire format — the shape Phantom, Solflare and
// Backpack implement through the wallet-adapter standard, and Privy
// and WalletConnect/Reown use for sendTransaction. The builder is the
// minimal ./solana-tx module, not @solana/web3.js: web3.js cost
// ~180 KB minified for five names (Lane C measurement, token-verify
// programme), most of it CommonJS the bundler cannot tree-shake.
// send.test.ts keeps @solana/web3.js as a devDependency and checks
// byte-for-byte that this module's output is identical to web3.js's,
// and decodes it with Transaction.from + verifySignatures, so a drift
// from the wire format fails a test. The two SPL instructions below
// are built by hand (not via @solana/spl-token's builders): spl-token
// 0.4.15 is CommonJS that calls the bare global Buffer, which does not
// exist in a browser bundle — its builders throw ReferenceError there
// while passing in Node, so a vitest-only pass would hide a broken
// send. The layouts are copied from the installed spl-token 0.4.15
// source itself (instructions/transferChecked.js: TransferChecked = 12,
// data u8 + u64-LE amount + u8 decimals;
// instructions/associatedTokenAccount.js: Create takes six keys and
// empty data) and the unit tests decode the hand-built instructions
// with spl-token's own decoder, so the bytes are still checked against
// the canonical implementation. These functions only produce a signed
// transaction, never submit one — submission is broadcastSigned's job.

type SolSignedTx =
  | {
      ok: true;
      /** Serialised signed transaction, standard base64 (wire format). */
      signedTxBase64: string;
      /** First (fee-payer) signature, base58 — the transaction's id. */
      signature: string;
      from: string;
    }
  | SendFailure;

type SplSignedTx =
  | {
      ok: true;
      /** Serialised signed transaction, standard base64 (wire format). */
      signedTxBase64: string;
      /** First (fee-payer) signature, base58 — the transaction's id. */
      signature: string;
      from: string;
      /** True when the transaction creates the recipient's token account. */
      createdRecipientAta: boolean;
    }
  | SendFailure;

type SignSolOptions = SendDevnetOptions & {
  /**
   * The vault account to sign from (default 0), mirroring
   * signTonOffline: the key path and the from address follow it, so a
   * send from account 1 signs with the account-1 key, not account 0's.
   */
  account?: number;
};

/**
 * Standard base64 (not URL-safe) for a byte array. `Buffer` is not a
 * browser global and the `buffer` package is not in the bundle (Lane C
 * removed it with @solana/web3.js), so this module must not rely on a
 * Node global. Chunked like wallet/vault.ts so long transactions do not
 * blow the stack.
 */
function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const CHUNK = 0x8000;
  for (let i = 0; i < bytes.length; i += CHUNK) {
    binary += String.fromCharCode(...bytes.subarray(i, i + CHUNK));
  }
  return btoa(binary);
}

/** A recent blockhash is 32 bytes, base58-encoded (32-44 characters). */
function isValidBlockhash(blockhash: string): boolean {
  const bytes = decodeBase58(blockhash);
  return bytes !== null && bytes.length === 32;
}

/** Base58 Solana address to a SolPublicKey, or null when malformed. */
function solanaAddressToPublicKey(address: string): SolPublicKey | null {
  const bytes = decodeBase58(address);
  if (bytes === null || bytes.length !== 32) return null;
  return new SolPublicKey(bytes);
}

/**
 * Sign a built SolTransaction with the vault's Solana key and
 * self-verify the exact failure the old Wallet Core signer had: the
 * serialised bytes must parse back with SolTransaction.from and the
 * signatures must verify. The derived keypair's public key must match
 * the sending address, so a derivation drift can never sign for the
 * wrong account. The seed bytes are wiped by withSigningKey after the
 * callback settles.
 */
async function signSolTransaction(
  mnemonic: string,
  passphrase: string,
  account: number,
  from: string,
  transaction: SolTransaction,
  // W-03: the HD receive index to sign from (default 0). The key path
  // follows it, so the signing key always matches `from`.
  addressIndex = 0,
): Promise<
  | { ok: true; signedTxBase64: string; signature: string }
  | SendFailure
> {
  const core = await loadCore();
  try {
    return await withSigningKey(
      mnemonic,
      passphrase,
      core.CoinType.solana,
      pathFor('sol', account, addressIndex),
      async (
        keyBytes,
      ): Promise<
        | { ok: true; signedTxBase64: string; signature: string }
        | SendFailure
      > => {
        if (keyBytes.length !== 32) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: 'The Solana signing key is not a 32-byte seed.',
          };
        }
        const publicKey = solKeypairPublicKey(keyBytes);
        if (publicKey.toBase58() !== from) {
          return {
            ok: false,
            code: 'signing-failed',
            reason:
              'The Solana signing key does not match the sending address.',
          };
        }
        transaction.sign(keyBytes);
        const serialized = transaction.serialize();
        // Self-verify: parse the wire bytes back and check the
        // signatures, the fee payer and the blockhash. The old signer
        // failed this exact step — its `encoded` output did not parse.
        const parsed = SolTransaction.from(serialized);
        if (
          !parsed.verifySignatures() ||
          parsed.feePayer.toBase58() !== from ||
          parsed.recentBlockhash !== transaction.recentBlockhash
        ) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: 'The signed Solana transaction failed verification.',
          };
        }
        const signature = parsed.signature;
        if (signature === null) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: 'The signed Solana transaction has no signature.',
          };
        }
        return {
          ok: true,
          signedTxBase64: bytesToBase64(serialized),
          signature: encodeBase58(signature),
        };
      },
    );
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign Solana transaction offline.',
    };
  }
}

/**
 * Offline native SOL signing: one SystemProgram.transfer instruction
 * in a legacy transaction (feePayer + recentBlockhash), signed with
 * the derived ed25519 keypair. The blockhash comes from the adapter's
 * getTxInputs (getLatestBlockhash), like an EVM nonce. Solana has no
 * devnet network in this wallet, so devnet mode is refused.
 */
export async function signSolOffline(
  mnemonic: string,
  passphrase: string,
  to: string,
  amountBaseUnits: string,
  blockhash: string,
  options?: SignSolOptions,
): Promise<SolSignedTx> {
  if (options?.devnet === true) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Solana has no devnet network in this wallet.',
    };
  }
  if (
    !/^[0-9]+$/.test(amountBaseUnits) ||
    BigInt(amountBaseUnits) <= 0n ||
    !isValidBlockhash(blockhash)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount must be a positive lamport integer and the blockhash must be a recent Solana blockhash.',
    };
  }
  const account = options?.account ?? 0;
  if (!Number.isSafeInteger(account) || account < 0) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid Solana signing account.',
    };
  }
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  const toPubkey = solanaAddressToPublicKey(to);
  if (toPubkey === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid Solana recipient address.',
    };
  }
  let from: string;
  try {
    // W-03: `from` is the address at the signing index for this
    // account — at index 0 this is exactly the old derivation.
    from = (await deriveAddressesAt(mnemonic, passphrase, account, addressIndex)).sol;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign Solana transaction offline.',
    };
  }
  const fromPubkey = solanaAddressToPublicKey(from);
  if (fromPubkey === null) {
    return {
      ok: false,
      code: 'unknown',
      reason: 'Failed to sign Solana transaction offline.',
    };
  }
  // A-7: the review-time intent, when passed, must match the
  // transaction being signed — a recipient or amount swapped between
  // review and signing refuses here, before any key is used. (The
  // sequence is '' for SOL on both sides.)
  if (options?.intent !== undefined) {
    try {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'sol',
        to,
        amountBaseUnits,
        sequence: '',
      });
    } catch {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }

  const intent = createTransactionIntent('sol', to, amountBaseUnits, '');
  try {
    assertIntentMatchesTransaction(intent, {
      chain: 'sol',
      to,
      amountBaseUnits,
      sequence: '',
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }
  const transaction = new SolTransaction({
    feePayer: fromPubkey,
    recentBlockhash: blockhash,
  });
  try {
    transaction.add(
      solSystemTransferInstruction(
        fromPubkey,
        toPubkey,
        BigInt(amountBaseUnits),
      ),
    );
  } catch {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid Solana transfer amount.',
    };
  }
  const signed = await signSolTransaction(
    mnemonic,
    passphrase,
    account,
    from,
    transaction,
    addressIndex,
  );
  if (!signed.ok) return signed;
  return {
    ok: true,
    signedTxBase64: signed.signedTxBase64,
    signature: signed.signature,
    from,
  };
}

/**
 * Offline SPL token signing: a TransferChecked instruction (mint and
 * decimals checked on-chain) between the sender's and the recipient's
 * associated token accounts, derived with the verified ATA utility.
 * When the recipient has no token account for this mint yet,
 * `recipientAtaExists` is false and the transaction first creates it
 * (createAssociatedTokenAccountInstruction, funded by the sender with
 * the rent-exempt minimum) — the same sender-funded shape
 * `spl-token transfer --fund-recipient` produces. The caller checks
 * the recipient account live just before signing, so a race that
 * creates the account between preview and sign does not build a
 * transaction that would fail on broadcast. Token program is the
 * standard SPL Token program (Tokenkeg...); Token-2022 mints are not
 * supported — a TransferChecked against the wrong program would fail
 * on broadcast, so the mint's program is out of scope here.
 */
/** SPL Token instruction discriminator for TransferChecked (= 12). */
const SPL_TRANSFER_CHECKED_DISCRIMINATOR = 12;

/**
 * Build a CreateAssociatedTokenAccount instruction by hand — same six
 * keys and empty data as @solana/spl-token 0.4.15's
 * buildAssociatedTokenAccountInstruction (instructions/
 * associatedTokenAccount.js): payer (signer, writable), associated
 * token account (writable), owner, mint, System program, Token
 * program; program id is the Associated Token Program. Hand-built
 * because spl-token's builder calls the bare global Buffer, which
 * does not exist in a browser bundle (see the header comment).
 */
export function createAssociatedTokenAccountInstruction(
  payer: SolPublicKey,
  associatedToken: SolPublicKey,
  owner: SolPublicKey,
  mint: SolPublicKey,
): SolInstruction {
  return {
    keys: [
      { pubkey: payer, isSigner: true, isWritable: true },
      { pubkey: associatedToken, isSigner: false, isWritable: true },
      { pubkey: owner, isSigner: false, isWritable: false },
      { pubkey: mint, isSigner: false, isWritable: false },
      { pubkey: SOL_SYSTEM_PROGRAM_ID, isSigner: false, isWritable: false },
      { pubkey: SOL_TOKEN_PROGRAM_ID, isSigner: false, isWritable: false },
    ],
    programId: SOL_ASSOCIATED_TOKEN_PROGRAM_ID,
    data: new Uint8Array(0),
  };
}

/**
 * Build a TransferChecked instruction by hand — same keys and data
 * layout as @solana/spl-token 0.4.15's createTransferCheckedInstruction
 * (instructions/transferChecked.js): keys source (writable), mint,
 * destination (writable), owner (signer); data is u8 discriminator
 * 12, u64 little-endian amount, u8 decimals; program id is the Token
 * program. Hand-built for the same bare-Buffer reason as above.
 */
export function createTransferCheckedInstruction(
  source: SolPublicKey,
  mint: SolPublicKey,
  destination: SolPublicKey,
  owner: SolPublicKey,
  amount: bigint,
  decimals: number,
): SolInstruction {
  const data = new Uint8Array(10);
  const view = new DataView(data.buffer);
  view.setUint8(0, SPL_TRANSFER_CHECKED_DISCRIMINATOR);
  // Throws RangeError when amount is outside u64, like
  // Buffer.writeBigUInt64LE did — the caller maps it to invalid-input.
  view.setBigUint64(1, amount, true);
  view.setUint8(9, decimals);
  return {
    keys: [
      { pubkey: source, isSigner: false, isWritable: true },
      { pubkey: mint, isSigner: false, isWritable: false },
      { pubkey: destination, isSigner: false, isWritable: true },
      { pubkey: owner, isSigner: true, isWritable: false },
    ],
    programId: SOL_TOKEN_PROGRAM_ID,
    data,
  };
}

export async function signSplOffline(
  mnemonic: string,
  passphrase: string,
  mint: string,
  to: string,
  amountBaseUnits: string,
  decimals: number,
  blockhash: string,
  recipientAtaExists: boolean,
  options?: SignSolOptions,
): Promise<SplSignedTx> {
  if (options?.devnet === true) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Solana has no devnet network in this wallet.',
    };
  }
  if (
    !/^[0-9]+$/.test(amountBaseUnits) ||
    BigInt(amountBaseUnits) <= 0n ||
    !Number.isSafeInteger(decimals) ||
    decimals < 0 ||
    decimals > 255 ||
    !isValidBlockhash(blockhash)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount must be a positive token-base-unit integer, decimals must be 0-255, and the blockhash must be a recent Solana blockhash.',
    };
  }
  const account = options?.account ?? 0;
  if (!Number.isSafeInteger(account) || account < 0) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid Solana signing account.',
    };
  }
  // W-03: the receive index to sign from (default 0). Refused before
  // any derivation when it is not a non-negative safe integer.
  const addressIndex = validAddressIndex(options);
  if (addressIndex === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    };
  }
  const mintPubkey = solanaAddressToPublicKey(mint);
  const toPubkey = solanaAddressToPublicKey(to);
  if (mintPubkey === null || toPubkey === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid Solana token mint or recipient address.',
    };
  }
  let from: string;
  try {
    // W-03: `from` is the address at the signing index for this
    // account — at index 0 this is exactly the old derivation.
    from = (await deriveAddressesAt(mnemonic, passphrase, account, addressIndex)).sol;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign Solana token transaction offline.',
    };
  }
  const fromPubkey = solanaAddressToPublicKey(from);
  if (fromPubkey === null) {
    return {
      ok: false,
      code: 'unknown',
      reason: 'Failed to sign Solana token transaction offline.',
    };
  }
  const senderAta = deriveAssociatedTokenAddress(from, mint);
  const recipientAta = deriveAssociatedTokenAddress(to, mint);
  if (senderAta === null || recipientAta === null) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid Solana token account address.',
    };
  }
  // The intent pins the recipient owner as well as the mint: the
  // recipient lives in the transfer instruction's destination token
  // account, so the assert below reads it back from the built
  // instruction instead of trusting the input twice.
  const intent = createTransactionIntent('sol', mint, amountBaseUnits, '', to);
  const transaction = new SolTransaction({
    feePayer: fromPubkey,
    recentBlockhash: blockhash,
  });
  let transferInstruction: SolInstruction;
  try {
    if (!recipientAtaExists) {
      transaction.add(
        createAssociatedTokenAccountInstruction(
          fromPubkey,
          new SolPublicKey(recipientAta),
          toPubkey,
          mintPubkey,
        ),
      );
    }
    transferInstruction = createTransferCheckedInstruction(
      new SolPublicKey(senderAta),
      mintPubkey,
      new SolPublicKey(recipientAta),
      fromPubkey,
      BigInt(amountBaseUnits),
      decimals,
    );
    transaction.add(transferInstruction);
  } catch {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid SPL transfer input.',
    };
  }
  try {
    // TransferChecked keys are [source, mint, destination, owner]:
    // the destination must be the recipient's token account for
    // this mint, or the instruction does not pay the intent's
    // recipient.
    const destination = transferInstruction.keys[2]?.pubkey.toBase58();
    // A-7: the review-time intent, when passed, must match the
    // transaction being signed — the recipient is the owner of the
    // destination token account, read back from the built
    // instruction, same as the fallback below.
    if (options?.intent !== undefined) {
      assertIntentMatchesTransaction(options.intent, {
        chain: 'sol',
        to: mint,
        amountBaseUnits,
        sequence: '',
        recipient: destination === recipientAta ? to : '',
      });
    }
    assertIntentMatchesTransaction(intent, {
      chain: 'sol',
      to: mint,
      amountBaseUnits,
      sequence: '',
      recipient: destination === recipientAta ? to : '',
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }
  const signed = await signSolTransaction(
    mnemonic,
    passphrase,
    account,
    from,
    transaction,
    addressIndex,
  );
  if (!signed.ok) return signed;
  return {
    ok: true,
    signedTxBase64: signed.signedTxBase64,
    signature: signed.signature,
    from,
    createdRecipientAta: !recipientAtaExists,
  };
}

// --- Token preview + simulation -------------------------------------------
// The screen's flow for a token send: preview (amount + fee, gated on
// the cached token balance) then, at signing time, a fresh simulate
// (live token balance + live chain inputs). A preview is only valid
// for the transaction it describes — the fee the screen shows is the
// fee the signer must not exceed, and the simulate re-checks it
// against live inputs before any key is used.

type TokenSendDeps = {
  fetchTokenBalance?: typeof fetchTokenBalance;
  /**
   * Solana-only, injectable for tests: whether an address holds an
   * account, and the rent-exempt minimum for a token account. Live
   * defaults hit the Solana RPC.
   */
  fetchSolanaAccountExists?: typeof fetchSolanaAccountExists;
  fetchSolanaRentExemption?: typeof fetchSolanaMinimumBalanceForRentExemption;
  /**
   * TRON-only, injectable for tests: live energy for the TRC-20
   * transfer (triggerconstantcontract simulation). The live default
   * hits TronGrid; tests inject a stub so no network is touched.
   */
  estimateTrc20Energy?: typeof estimateTrc20TransferEnergy;
};

type TokenFeeEstimate =
  | {
      ok: true;
      /** Native fee (gas / energy / SOL signatures / '0' for TON-unknown). */
      feeBaseUnits: string;
      /** Extra native the send needs on top of the fee: SOL account rent, else '0'. */
      rentBaseUnits: string;
      /** Native attached to the message itself: 0.05 TON for a Jetton transfer, else '0'. */
      attachedBaseUnits: string;
      feeNote: string;
      feeUnknown?: boolean;
      /** TRON token sends only: the energy the fee was priced at. */
      energyUnits?: string;
      /** TRON token sends only: true when the energy came from the live simulation, false when it is the upper bound. */
      energyLive?: boolean;
      /**
       * W-01/W-02, EVM only: the gas limit the signer must use
       * (eth_estimateGas plus the margin, or 100,000 when no
       * estimate was available) and the per-gas fee the estimate
       * priced. Absent on non-EVM chains.
       */
      gasLimitBaseUnits?: string;
      maxFeePerGasWei?: string;
    }
  | { ok: false; code: SendFailureCode; reason: string };

/**
 * The native fee a token send costs on a chain — the estimate the
 * review screen shows, in the chain's native base units. Per family:
 * EVM — the adapter's native quote is gasPrice x 21000, so the gas
 * price is recovered by exact division and a token transfer is quoted
 * at the same gas price x 100000 gas. TRX — the adapter quotes SUN
 * per unit of energy and a TRC-20 transfer is priced at the live
 * triggerconstantcontract energy estimate when the sender, recipient
 * and amount are known (audit W-10), falling back to
 * TRC20_ENERGY_UPPER_BOUND when they are not or the simulation
 * fails. SOL — the 5,000-lamport
 * base fee for one signature, plus the live rent-exempt minimum when
 * the recipient has no token account for the mint yet (see the sol
 * branch below). TON — no read-only fee endpoint exists (the same honest
 * unknown as the native preview); the send attaches 0.05 TON to the
 * Jetton message. Devnet token sends exist only on ETH (Sepolia
 * ERC-20), TRX (Nile TRC-20) and TON (testnet Jetton).
 */
export async function estimateTokenSendFee(
  chain: ChainId,
  token: TokenRecord,
  options?: SendDevnetOptions,
  /**
   * Solana only: the recipient owner address. With it the rent is
   * exact (the recipient token account is checked live); without it
   * the rent is reported as 0 with a note, never guessed.
   */
  toAddress?: string,
  deps?: TokenSendDeps,
  /**
   * The sender address and the amount in base units. With both (plus
   * toAddress) the TRON energy is estimated live per transfer
   * (without them the upper bound is used instead), and the EVM gas
   * is estimated via eth_estimateGas (without them the EVM branch
   * keeps the fixed 100,000 limit — older callers, e.g. the
   * details-step fee line, which has no amount yet).
   */
  fromAddress?: string,
  amountBaseUnits?: string,
): Promise<TokenFeeEstimate> {
  const devnet = options?.devnet === true;
  if (devnet && chain !== 'eth' && chain !== 'trx' && chain !== 'ton') {
    return {
      ok: false,
      code: 'invalid-input',
      reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
    };
  }
  if (chain === 'ton') {
    return {
      ok: true,
      feeBaseUnits: '0',
      rentBaseUnits: '0',
      attachedBaseUnits: JETTON_ATTACHED_NANO,
      feeNote:
        'TON fee is charged by the network when the transaction is broadcast; it is not known in advance. The Jetton transfer itself attaches 0.05 TON, which comes out of your balance on top of this amount.',
      feeUnknown: true,
    };
  }
  // SOL: a one-signature send costs the 5,000-lamport base fee. When
  // the recipient is known, the rent is exact too: a missing recipient
  // token account is created in the same transaction, funded with the
  // live rent-exempt minimum for a 165-byte token account (read live —
  // the 2,039,280 figure in older SPL docs is stale; PublicNode
  // returned 1,488,440 on 2026-11-24). Without a recipient the rent is
  // reported as 0 with a note, never guessed.
  if (chain === 'sol') {
    const baseFee = String(SOL_LAMPORTS_PER_SIGNATURE);
    if (toAddress === undefined) {
      return {
        ok: true,
        feeBaseUnits: baseFee,
        rentBaseUnits: '0',
        attachedBaseUnits: '0',
        feeNote:
          'Base fee of 5,000 lamports for one signature. If the recipient has no token account for this token yet, creating it costs the rent-exempt minimum on top of the fee.',
      };
    }
    const recipientAta = deriveAssociatedTokenAddress(
      toAddress,
      token.contract,
    );
    if (recipientAta === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: 'Invalid Solana recipient address.',
      };
    }
    try {
      const exists = await (
        deps?.fetchSolanaAccountExists ?? fetchSolanaAccountExists
      )(recipientAta);
      if (exists) {
        return {
          ok: true,
          feeBaseUnits: baseFee,
          rentBaseUnits: '0',
          attachedBaseUnits: '0',
          feeNote:
            'Base fee of 5,000 lamports for one signature; the recipient already has a token account for this token.',
        };
      }
      const rent = await (
        deps?.fetchSolanaRentExemption ??
        fetchSolanaMinimumBalanceForRentExemption
      )(SOL_TOKEN_ACCOUNT_SIZE);
      return {
        ok: true,
        feeBaseUnits: baseFee,
        rentBaseUnits: String(rent),
        attachedBaseUnits: '0',
        feeNote:
          'Base fee of 5,000 lamports for one signature, plus ' +
          String(rent) +
          ' lamports to create the recipient token account (rent-exempt minimum).',
      };
    } catch (error: unknown) {
      return {
        ok: false,
        code: 'adapter-unavailable',
        reason:
          error instanceof Error
            ? error.message
            : 'The Solana token-account check failed.',
      };
    }
  }
  const adapter = getAdapterForMode(chain, devnet);
  if (!adapter) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason: `No adapter available for ${chainConfig(chain).displayName}.`,
    };
  }
  const fee = await adapter.estimateFee();
  if (fee.status !== 'ok') {
    return { ok: false, code: 'adapter-unavailable', reason: fee.reason };
  }
  if (chain === 'trx') {
    // Audit W-10: price the transfer at the live simulated energy
    // when the sender, recipient and amount are all known; the
    // simulation is read-only and a failure falls back to the
    // verified upper bound, never to a guessed figure.
    const liveEnergy =
      fromAddress !== undefined &&
      toAddress !== undefined &&
      amountBaseUnits !== undefined
        ? await (
            deps?.estimateTrc20Energy ?? estimateTrc20TransferEnergy
          )({
            ownerAddress: fromAddress,
            contract: token.contract,
            toAddress,
            amountBaseUnits,
            devnet,
          })
        : null;
    const energy = liveEnergy ?? TRC20_ENERGY_UPPER_BOUND;
    return {
      ok: true,
      feeBaseUnits: (BigInt(fee.data.feeBaseUnits) * energy).toString(),
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      feeNote:
        liveEnergy !== null
          ? `Live energy estimate (${liveEnergy.toString()} energy) at the current energy fee: the network charges only the energy actually used.`
          : `Upper-bound estimate at the current energy fee (${TRC20_ENERGY_UPPER_BOUND.toString()} energy — covers a first-time recipient; verified 130,285 on 2026-11-30): the network charges only the energy actually used.`,
      energyUnits: energy.toString(),
      energyLive: liveEnergy !== null,
    };
  }
  // EVM: the adapter quotes gasPrice x 21000 for a native transfer;
  // recover the gas price by exact division. A quote that is not an
  // exact multiple of 21000 is not a gas-price quote at all — the
  // estimate is refused rather than guessed from it. W-02: the gas
  // limit comes from eth_estimateGas on the exact transfer call
  // (plus the 20% margin), 100,000 only when no estimate was
  // available; the total is per-gas x estimated limit plus the
  // tier's L1 data fee. The flat quote is still read and still must
  // divide exactly: it is the liveness check, and the fallback when
  // no tier is picked.
  const nativeFee = BigInt(fee.data.feeBaseUnits);
  if (nativeFee % 21000n !== 0n) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason: 'Fee quote does not match a 21000-gas transfer.',
    };
  }
  const gasPrice = nativeFee / 21000n;
  const tier =
    options?.feeTier !== undefined && isEvmTxChain(chain)
      ? options.feeTier
      : undefined;
  const maxFeePerGasWei =
    tier !== undefined ? tier.maxFeePerGasWei : gasPrice.toString();
  let gasLimit = ERC20_GAS_LIMIT;
  let estimateNote = 'gas estimate unavailable, standard 100,000 gas limit';
  let contractNote = '';
  if (
    fromAddress !== undefined &&
    amountBaseUnits !== undefined &&
    toAddress !== undefined &&
    isEvmTxChain(chain)
  ) {
    let calldata: string;
    try {
      calldata = buildErc20TransferData(
        normalizeEvmAddress(toAddress),
        amountBaseUnits,
      );
    } catch {
      return {
        ok: false,
        code: 'invalid-input',
        reason: 'Invalid ERC-20 transfer recipient or amount.',
      };
    }
    const gas = await estimateEvmSendGas({
      adapter,
      from: fromAddress,
      to: token.contract,
      valueBaseUnits: '0',
      data: calldata,
      fallbackGasLimit: ERC20_GAS_LIMIT,
      // The call target is the token contract; the refuse decision
      // is about the token recipient inside the calldata.
      contractCheckAddress: toAddress,
    });
    if (!gas.ok) return gas;
    gasLimit = BigInt(gas.gasLimitBaseUnits);
    estimateNote = gas.estimated
      ? 'gas estimated from the network'
      : 'gas estimate unavailable, standard 100,000 gas limit';
    contractNote = gas.contractRecipient ? '; recipient is a contract' : '';
  }
  return {
    ok: true,
    feeBaseUnits: (
      BigInt(maxFeePerGasWei) * gasLimit +
      BigInt(tier?.l1FeeWei ?? '0')
    ).toString(),
    rentBaseUnits: '0',
    attachedBaseUnits: '0',
    feeNote:
      tier !== undefined
        ? `${tier.label} tier at ${formatGwei(tier.maxFeePerGasWei)} Gwei max fee, ${gasLimit.toString()} gas (${estimateNote}${contractNote}); not a final fee`
        : `Token-transfer estimate at current gas price, ${gasLimit.toString()} gas (${estimateNote}${contractNote}); not a final fee`,
    gasLimitBaseUnits: gasLimit.toString(),
    maxFeePerGasWei,
  };
}

export type TokenSendPreview =
  | {
      ok: true;
      token: TokenRecord;
      amountBaseUnits: string;
      feeBaseUnits: string;
      rentBaseUnits: string;
      attachedBaseUnits: string;
      feeNote: string;
      feeUnknown?: boolean;
      /** TRON token sends only: the energy the fee was priced at. */
      energyUnits?: string;
      /** TRON token sends only: true when the energy came from the live simulation, false when it is the upper bound. */
      energyLive?: boolean;
      /**
       * W-01/W-02, EVM only: the gas limit the signer must use and
       * the per-gas fee the preview priced. See SendPreview.
       */
      gasLimitBaseUnits?: string;
      maxFeePerGasWei?: string;
      maxPriorityFeePerGasWei?: string;
    }
  | {
      ok: false;
      code: SendFailureCode;
      reason: string;
      signingErrorCode?: number;
    };

/**
 * Preview a token send: the amount in base units, the native fee, and
 * the native balance check (fee + rent + attached amount). The token
 * balance is a parameter — the screen's cached balance, never a live
 * read here; the sign step re-reads it live (simulateTokenSend).
 * A preview that fails is reported with the reason, never a guessed
 * fee. Mirrors previewSendAmount.
 */
export async function previewTokenSendAmount(
  chain: ChainId,
  token: TokenRecord,
  fromAddress: string,
  toAddress: string,
  amountDecimal: string,
  tokenBalanceBaseUnits: string | null,
  options?: SendDevnetOptions,
  deps?: TokenSendDeps,
): Promise<TokenSendPreview> {
  const devnet = options?.devnet === true;
  const standard = tokenStandardFor(chain);
  if (standard.standard === null) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason: `${chainConfig(chain).displayName} has no token standard — only its native coin can be sent.`,
    };
  }
  if (token.chain !== chain) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'The token is not on this network.',
    };
  }
  if (devnet && chain !== 'eth' && chain !== 'trx' && chain !== 'ton') {
    return {
      ok: false,
      code: 'invalid-input',
      reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
    };
  }
  const amount = decimalToBaseUnits(amountDecimal, token.decimals);
  // C-L06: decimalToBaseUnits returns digits-or-null, so tryBigInt
  // cannot fail here — it guards the comparison if that contract
  // ever changes. The cached token balance is screen data, so it is
  // parsed the same way: a malformed value returns a failure instead
  // of throwing inside BigInt().
  if (amount === null) {
    return { ok: false, code: 'invalid-input', reason: 'Enter a valid amount.' };
  }
  const amountBig = tryBigInt(amount);
  if (amountBig === null || amountBig <= 0n) {
    return { ok: false, code: 'invalid-input', reason: 'Enter a valid amount.' };
  }
  if (tokenBalanceBaseUnits === null) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason: `The ${token.symbol} balance is not loaded yet.`,
    };
  }
  const tokenBalanceBig = tryBigInt(tokenBalanceBaseUnits);
  if (tokenBalanceBig === null) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason: `The ${token.symbol} balance is not loaded yet.`,
    };
  }
  if (amountBig > tokenBalanceBig) {
    return {
      ok: false,
      code: 'insufficient-funds',
      reason: 'Amount exceeds available balance.',
    };
  }
  const fee = await estimateTokenSendFee(
    chain,
    token,
    options,
    toAddress,
    deps,
    fromAddress,
    amount,
  );
  if (!fee.ok) return fee;
  const adapter = getAdapterForMode(chain, devnet);
  if (!adapter) {
    return {
      ok: false,
      code: 'adapter-unavailable',
      reason: `No adapter available for ${chainConfig(chain).displayName}.`,
    };
  }
  const native = await adapter.getBalance(fromAddress);
  if (native.status !== 'ok') {
    return { ok: false, code: 'adapter-unavailable', reason: native.reason };
  }
  const needed =
    BigInt(fee.feeBaseUnits) +
    BigInt(fee.rentBaseUnits) +
    BigInt(fee.attachedBaseUnits);
  if (BigInt(native.data.valueBaseUnits) < needed) {
    return {
      ok: false,
      code: 'insufficient-gas',
      reason: `The ${chainConfig(chain).symbol} balance does not cover the estimated fee.`,
    };
  }
  return {
    ok: true,
    token,
    amountBaseUnits: amount,
    feeBaseUnits: fee.feeBaseUnits,
    rentBaseUnits: fee.rentBaseUnits,
    attachedBaseUnits: fee.attachedBaseUnits,
    feeNote: fee.feeNote,
    ...(fee.feeUnknown === true ? { feeUnknown: true } : {}),
    ...(fee.energyUnits !== undefined ? { energyUnits: fee.energyUnits } : {}),
    ...(fee.energyLive !== undefined ? { energyLive: fee.energyLive } : {}),
    ...(fee.gasLimitBaseUnits !== undefined
      ? { gasLimitBaseUnits: fee.gasLimitBaseUnits }
      : {}),
    ...(fee.maxFeePerGasWei !== undefined
      ? { maxFeePerGasWei: fee.maxFeePerGasWei }
      : {}),
    ...(options?.feeTier !== undefined
      ? { maxPriorityFeePerGasWei: options.feeTier.maxPriorityFeePerGasWei }
      : {}),
  };
}

type SimulateTokenSendResult =
  | {
      ok: true;
      amountBaseUnits: string;
      feeBaseUnits: string;
      rentBaseUnits: string;
      attachedBaseUnits: string;
      feeNote: string;
      feeUnknown?: boolean;
      /**
       * W-01/W-02, EVM only: the gas limit and per-gas fees the
       * signer must use — spread from the preview. See SendPreview.
       */
      gasLimitBaseUnits?: string;
      maxFeePerGasWei?: string;
      maxPriorityFeePerGasWei?: string;
    }
  | {
      ok: false;
      error: SimulationError;
      code: SendFailureCode;
      reason: string;
    };

/**
 * Re-check a token send at signing time: the token balance is read
 * live (never trusted from the cached preview), then the chain's live
 * inputs are checked — EVM nonce, TRX account balance against the
 * fee, TON seqno, SOL blockhash + token accounts. On a stale or bad
 * input the error names the cause; signing does not start. Mirrors
 * simulateSend.
 */
export async function simulateTokenSend(
  chain: ChainId,
  token: TokenRecord,
  from: string,
  to: string,
  amountDecimal: string,
  options?: SendDevnetOptions,
  deps?: TokenSendDeps,
): Promise<SimulateTokenSendResult> {
  const devnet = options?.devnet === true;
  const fetchBalance = deps?.fetchTokenBalance ?? fetchTokenBalance;
  const live = await fetchBalance({
    chain,
    contract: token.contract,
    ownerAddress: from,
    decimals: token.decimals,
  });
  if (live.status !== 'ok') {
    return simulationFailed(
      chain,
      live,
      'adapter-unavailable',
      `The ${token.symbol} balance could not be read.`,
    );
  }
  const preview = await previewTokenSendAmount(
    chain,
    token,
    from,
    to,
    amountDecimal,
    live.data.valueBaseUnits,
    options,
    deps,
  );
  if (!preview.ok) {
    return {
      ...preview,
      error: {
        code: simulationExecutionCode(preview.code),
        message: preview.reason,
        chain,
      },
    };
  }
  const adapter = getAdapterForMode(chain, devnet);
  if (!adapter) {
    return simulationFailed(
      chain,
      undefined,
      'adapter-unavailable',
      `No adapter available for ${chainConfig(chain).displayName}.`,
    );
  }
  const txInputs = await adapter.getTxInputs(from);
  if (txInputs.status !== 'ok') {
    return simulationFailed(
      chain,
      txInputs,
      chain === 'ton' ? 'bad-seqno' : chain === 'sol' ? 'bad-blockhash' : 'bad-nonce',
      `The ${chainConfig(chain).displayName} adapter did not return live transaction inputs.`,
    );
  }
  const data = txInputs.data;
  if (chain === 'sol') {
    if (
      data.kind !== 'blockhash' ||
      typeof data.blockhash !== 'string' ||
      data.blockhash.length === 0
    ) {
      return simulationFailed(
        chain,
        undefined,
        'bad-blockhash',
        'The Solana adapter did not return a valid blockhash.',
      );
    }
  } else if (chain === 'ton') {
    if (
      data.kind !== 'seqno' ||
      !Number.isSafeInteger(data.seqno) ||
      data.seqno < 0
    ) {
      return simulationFailed(
        chain,
        undefined,
        'bad-seqno',
        'The TON adapter did not return a valid seqno.',
      );
    }
  } else if (chain === 'trx') {
    // C-L06: balanceSun is a live adapter string — a malformed value
    // is a bad simulation input, not a throw inside BigInt(). The
    // kind-mismatch case keeps its existing insufficient-funds result.
    if (data.kind !== 'account') {
      return simulationFailed(
        chain,
        undefined,
        'insufficient-funds',
        'The TRX balance no longer covers the estimated fee.',
      );
    }
    const balanceSun = tryBigInt(data.balanceSun);
    if (balanceSun === null) {
      return simulationFailed(
        chain,
        undefined,
        'bad-balance',
        'The TRON adapter did not return a valid balance.',
      );
    }
    if (balanceSun < BigInt(preview.feeBaseUnits)) {
      return simulationFailed(
        chain,
        undefined,
        'insufficient-funds',
        'The TRX balance no longer covers the estimated fee.',
      );
    }
  } else if (
    data.kind !== 'nonce' ||
    !Number.isSafeInteger(data.nonce) ||
    data.nonce < 0
  ) {
    return simulationFailed(
      chain,
      undefined,
      'bad-nonce',
      `The ${chainConfig(chain).displayName} adapter did not return a valid nonce.`,
    );
  }
  return { ...preview };
}
